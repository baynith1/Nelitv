const fs = require("fs");
const path = require("path");
const { pipeline } = require("stream/promises");
const { Readable } = require("stream");

function sanitizeFileName(rawName) {
  const cleaned = String(rawName || "neliplay_video")
    .replace(/[<>:"/\\|?*\u0000-\u001F]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 96);
  return cleaned || "neliplay_video";
}

/**
 * Strictly confines a target file or directory path inside baseDir to prevent path traversal.
 */
function resolveSafeChildPath(baseDir, childName) {
  const resolvedBase = path.resolve(baseDir);
  const safeName = path.basename(String(childName || ""));
  if (!safeName || safeName === "." || safeName === "..") {
    throw new Error("Invalid download file name.");
  }
  const target = path.resolve(resolvedBase, safeName);
  const prefix = resolvedBase.endsWith(path.sep) ? resolvedBase : `${resolvedBase}${path.sep}`;
  if (!target.startsWith(prefix)) {
    throw new Error("Path traversal blocked: download path escapes configured folder.");
  }
  return target;
}

/**
 * Confines a nested path (e.g. `<bundleDir>/playlist.m3u8`) strictly inside baseDir.
 */
function resolveSafeNestedPath(baseDir, targetPath) {
  const resolvedBase = path.resolve(baseDir);
  const resolvedTarget = path.resolve(targetPath);
  const prefix = resolvedBase.endsWith(path.sep) ? resolvedBase : `${resolvedBase}${path.sep}`;
  if (!resolvedTarget.startsWith(prefix)) {
    throw new Error("Path traversal blocked: target escapes private offline storage.");
  }
  return resolvedTarget;
}

function resolveUrl(baseUrl, relative) {
  try {
    return new URL(relative, baseUrl).toString();
  } catch {
    return relative;
  }
}

function isHlsStreamUrl(url) {
  return /\.m3u8(\?|$)/i.test(String(url || ""));
}

/**
 * Validates that a downloaded MP4 file is non-empty and not an HTML error page.
 */
function validateDownloadedMp4(filePath) {
  if (!filePath || !fs.existsSync(filePath)) {
    return { valid: false, reason: "Downloaded media file is missing on disk." };
  }
  const stat = fs.statSync(filePath);
  if (stat.size < 16) {
    return { valid: false, reason: "Downloaded file is empty or incomplete." };
  }
  try {
    const fd = fs.openSync(filePath, "r");
    const head = Buffer.alloc(Math.min(256, stat.size));
    fs.readSync(fd, head, 0, head.length, 0);
    fs.closeSync(fd);
    const snippet = head.toString("utf8").trimStart().toLowerCase();
    if (snippet.startsWith("<!doctype html") || snippet.startsWith("<html") || snippet.startsWith("<?xml")) {
      return { valid: false, reason: "Server returned an error webpage instead of a playable video file." };
    }
  } catch {
    return { valid: false, reason: "Could not read downloaded file to verify playback compatibility." };
  }
  return { valid: true };
}

function createDownloadManager({
  store,
  onProgressUpdate = () => {},
  onNotify = () => {},
  fetchImpl = global.fetch,
}) {
  const activeControllers = new Map();
  let downloads = [];

  function loadPersisted() {
    const lib = store.getLibrary();
    downloads = Array.isArray(lib.downloads) ? [...lib.downloads] : [];

    // Recover any interrupted downloads from previous abrupt close/crash
    let mutated = false;
    downloads = downloads.map((item) => {
      if (item.status === "downloading" || item.status === "queued") {
        mutated = true;
        return {
          ...item,
          status: "paused",
          speedBps: 0,
          statusNote: "Interrupted previously — click Resume to continue",
          updatedAtMs: Date.now(),
        };
      }
      if (item.status === "completed" && item.filePath && !fs.existsSync(item.filePath)) {
        mutated = true;
        return {
          ...item,
          status: "missing",
          statusNote: "Offline media file was moved or removed from storage",
        };
      }
      return item;
    });
    if (mutated) persistAndEmit();
    return downloads;
  }

  function persistAndEmit() {
    store.saveDownloadsList(downloads);
    onProgressUpdate([...downloads]);
  }

  function getDownloadFolder() {
    const folder = store.getSettings().downloadFolder;
    fs.mkdirSync(folder, { recursive: true });
    return folder;
  }

  function listDownloads() {
    return [...downloads];
  }

  function getActiveCount() {
    return downloads.filter((d) => d.status === "downloading" || d.status === "queued").length;
  }

  function updateItem(id, patch) {
    downloads = downloads.map((d) =>
      d.id === id ? { ...d, ...patch, updatedAtMs: Date.now() } : d
    );
    persistAndEmit();
    return downloads.find((d) => d.id === id) || null;
  }

  function isDownloadAllowed(media) {
    if (!media || typeof media !== "object") return { allowed: false, reason: "Invalid media item." };
    if (media.isLive || media.type === "live_tv") {
      return { allowed: false, reason: "Live TV broadcasts cannot be downloaded for offline playback." };
    }
    if (media.isAdult) {
      return { allowed: false, reason: "Midnight 18+ titles are stream-only and cannot be downloaded." };
    }
    if (media.downloadEnabled === false) {
      return {
        allowed: false,
        reason: "Offline downloading is not permitted for this title.",
      };
    }
    const url = String(media.streamUrl || "").trim();
    if (!/^https?:\/\//i.test(url)) {
      return { allowed: false, reason: "No downloadable stream URL available for this title." };
    }
    if (/\.mpd(\?|$)/i.test(url) || media.clearKeys) {
      return {
        allowed: false,
        reason: "DRM-protected DASH streams cannot be downloaded for offline playback.",
      };
    }
    return { allowed: true };
  }

  async function startDownload(media) {
    const perm = isDownloadAllowed(media);
    if (!perm.allowed) {
      return { ok: false, error: perm.reason };
    }

    const downloadId = String(media.downloadId || media.episodeId || media.id);
    const existing = downloads.find((d) => d.id === downloadId);

    // Duplicate prevention
    if (existing) {
      if (existing.status === "downloading" || existing.status === "queued") {
        return { ok: false, duplicate: true, error: "This item is already downloading.", item: existing };
      }
      if (existing.status === "completed" && existing.filePath && fs.existsSync(existing.filePath)) {
        return {
          ok: false,
          duplicate: true,
          error: "This title is already saved for offline playback in your Library.",
          item: existing,
        };
      }
      return resumeDownload(downloadId);
    }

    const folder = getDownloadFolder();
    const isHls = isHlsStreamUrl(media.streamUrl);
    const safeTitle = sanitizeFileName(
      media.episodeLabel ? `${media.title} - ${media.episodeLabel}` : media.title
    );
    const idSuffix = sanitizeFileName(downloadId).slice(0, 16);

    let fileName = "";
    let targetPath = "";
    let bundleDir = "";

    if (isHls) {
      // Self-contained private HLS offline bundle playable directly in NeliPlay's in-app hls.js engine (zero VLC!)
      const bundleName = `${safeTitle} [${idSuffix}]_hls`;
      bundleDir = resolveSafeChildPath(folder, bundleName);
      fileName = "playlist.m3u8";
      targetPath = path.join(bundleDir, fileName);
    } else {
      fileName = `${safeTitle} [${idSuffix}].mp4`;
      targetPath = resolveSafeChildPath(folder, fileName);
    }

    const record = {
      id: downloadId,
      mediaId: String(media.id || downloadId),
      title: String(media.title || "Untitled"),
      subtitle: String(media.episodeLabel || media.genre || "Movie"),
      posterUrl: String(media.posterUrl || ""),
      type: String(media.type || "movie"),
      streamUrl: String(media.streamUrl),
      isHls,
      streamFormat: isHls ? "hls" : "mp4",
      fileName,
      filePath: targetPath,
      bundleDir,
      folderPath: folder,
      status: "queued",
      statusNote: "Queued for offline download",
      bytesDownloaded: 0,
      totalBytes: 0,
      percent: 0,
      speedBps: 0,
      hlsNextSegmentIndex: 0,
      hlsTotalSegments: 0,
      createdAtMs: Date.now(),
      updatedAtMs: Date.now(),
    };

    downloads = [record, ...downloads];
    persistAndEmit();
    processQueue();
    return { ok: true, item: record };
  }

  function processQueue() {
    const MAX_CONCURRENT = 2;
    const running = downloads.filter((d) => d.status === "downloading").length;
    if (running >= MAX_CONCURRENT) return;

    const queued = downloads.filter((d) => d.status === "queued");
    const slots = MAX_CONCURRENT - running;
    for (const item of queued.slice(0, slots)) {
      executeDownload(item.id).catch(() => {});
    }
  }

  function cleanupItemFiles(item) {
    if (!item || !item.folderPath) return;
    try {
      if (item.bundleDir) {
        const safeDir = resolveSafeNestedPath(item.folderPath, item.bundleDir);
        if (fs.existsSync(safeDir)) {
          fs.rmSync(safeDir, { recursive: true, force: true });
        }
      } else if (item.filePath) {
        const safePath = resolveSafeChildPath(item.folderPath, path.basename(item.filePath));
        if (fs.existsSync(safePath)) fs.unlinkSync(safePath);
      }
    } catch {
      // ignore cleanup error
    }
  }

  async function executeDownload(id) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return;

    const controller = new AbortController();
    activeControllers.set(id, controller);

    try {
      fs.mkdirSync(path.dirname(item.filePath), { recursive: true });
      updateItem(id, { status: "downloading", statusNote: "Connecting...", speedBps: 0 });

      if (item.isHls) {
        await downloadHlsBundle(id, controller.signal);
      } else {
        await downloadDirectHttpFile(id, controller.signal);
        const validation = validateDownloadedMp4(item.filePath);
        if (!validation.valid) {
          cleanupItemFiles(item);
          throw new Error(validation.reason);
        }
      }

      const finalItem = downloads.find((d) => d.id === id);
      if (finalItem && finalItem.status === "downloading") {
        let finalSize = finalItem.bytesDownloaded;
        if (!finalItem.isHls && fs.existsSync(finalItem.filePath)) {
          finalSize = fs.statSync(finalItem.filePath).size;
        }
        const completed = updateItem(id, {
          status: "completed",
          statusNote: "Ready for in-app offline playback",
          bytesDownloaded: finalSize,
          totalBytes: Math.max(finalSize, finalItem.totalBytes || 0),
          percent: 100,
          speedBps: 0,
        });
        onNotify({
          kind: "download_completed",
          title: "Download Complete",
          body: `${completed.title} is ready to watch offline inside NeliPlay.`,
        });
      }
    } catch (err) {
      const current = downloads.find((d) => d.id === id);
      if (!current) return;
      if (err?.name === "AbortError" || current.status === "paused" || current.status === "cancelled") {
        return;
      }
      const failed = updateItem(id, {
        status: "failed",
        statusNote: err?.message || "Download failed due to network error",
        speedBps: 0,
      });
      onNotify({
        kind: "download_failed",
        title: "Download Failed",
        body: `${failed.title}: ${failed.statusNote}`,
      });
    } finally {
      activeControllers.delete(id);
      processQueue();
    }
  }

  async function downloadDirectHttpFile(id, signal, forceRestart = false) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return;

    const existingBytes =
      !forceRestart && fs.existsSync(item.filePath) ? fs.statSync(item.filePath).size : 0;
    const headers = { "User-Agent": "NeliPlay-Desktop/1.0.0" };
    if (existingBytes > 0) {
      headers.Range = `bytes=${existingBytes}-`;
    }

    const res = await fetchImpl(item.streamUrl, { headers, signal });
    if (res.status === 416 && existingBytes > 0 && !forceRestart) {
      try {
        if (fs.existsSync(item.filePath)) fs.unlinkSync(item.filePath);
      } catch {
        // ignore
      }
      return downloadDirectHttpFile(id, signal, true);
    }

    if (!res.ok && res.status !== 206) {
      throw new Error(`Server returned HTTP ${res.status}`);
    }

    const contentType = String(res.headers?.get?.("content-type") || "").toLowerCase();
    if (contentType.includes("text/html")) {
      throw new Error("Stream link returned a webpage instead of a downloadable video file.");
    }

    const isResumed = res.status === 206 && existingBytes > 0;
    const startOffset = isResumed ? existingBytes : 0;
    const contentLength = Number(res.headers?.get?.("content-length") || 0);
    const totalBytes = contentLength > 0 ? startOffset + contentLength : 0;

    let bytesWritten = startOffset;
    let lastEmitMs = 0;
    let windowStartMs = Date.now();
    let windowBytes = 0;

    const writeStream = fs.createWriteStream(item.filePath, {
      flags: isResumed ? "a" : "w",
    });

    if (!res.body) {
      const buf = Buffer.from(await res.arrayBuffer());
      await new Promise((resolve, reject) => {
        writeStream.end(buf, (err) => (err ? reject(err) : resolve()));
      });
      bytesWritten += buf.length;
      updateItem(id, {
        bytesDownloaded: bytesWritten,
        totalBytes: Math.max(bytesWritten, totalBytes),
        percent: 99,
        speedBps: 0,
        statusNote: "Verifying video file...",
      });
      return;
    }

    const bodyStream =
      typeof res.body.getReader === "function" ? Readable.fromWeb(res.body) : Readable.from(res.body);
    bodyStream.on("data", (chunk) => {
      bytesWritten += chunk.length;
      windowBytes += chunk.length;
      const now = Date.now();
      if (now - lastEmitMs >= 350) {
        const elapsedSec = Math.max(0.2, (now - windowStartMs) / 1000);
        const speedBps = Math.round(windowBytes / elapsedSec);
        windowStartMs = now;
        windowBytes = 0;
        lastEmitMs = now;
        const pct = totalBytes > 0 ? Math.min(99, Math.round((bytesWritten / totalBytes) * 100)) : 0;
        updateItem(id, {
          bytesDownloaded: bytesWritten,
          totalBytes,
          percent: pct,
          speedBps,
          statusNote: totalBytes > 0 ? `${pct}% downloaded` : "Downloading...",
        });
      }
    });

    await pipeline(bodyStream, writeStream, { signal });
  }

  async function resolveHlsPlaylist(playlistUrl, signal) {
    const res = await fetchImpl(playlistUrl, {
      headers: { "User-Agent": "NeliPlay-Desktop/1.0.0" },
      signal,
    });
    if (!res.ok) throw new Error(`Failed to fetch HLS playlist (HTTP ${res.status})`);
    const text = await res.text();
    const lines = text
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter(Boolean);

    // Master playlist -> pick highest bandwidth variant
    if (text.includes("#EXT-X-STREAM-INF")) {
      let bestUrl = "";
      let bestBw = -1;
      for (let i = 0; i < lines.length; i += 1) {
        if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
          const bwMatch = lines[i].match(/BANDWIDTH=(\d+)/i);
          const bw = bwMatch ? Number(bwMatch[1]) : 0;
          const nextLine = lines[i + 1];
          if (nextLine && !nextLine.startsWith("#") && bw >= bestBw) {
            bestBw = bw;
            bestUrl = resolveUrl(playlistUrl, nextLine);
          }
        }
      }
      if (bestUrl) {
        return resolveHlsPlaylist(bestUrl, signal);
      }
    }

    // Strict DRM / encryption validation: reject encrypted HLS streams clearly instead of saving broken media!
    const hasEncryptionKey = lines.some(
      (l) => l.startsWith("#EXT-X-KEY:") && !/METHOD=NONE/i.test(l)
    );
    if (hasEncryptionKey) {
      throw new Error("This stream is DRM/encrypted and cannot be saved for offline playback.");
    }

    const segments = [];
    let pendingInf = "#EXTINF:6.0,";
    let targetDuration = 10;
    for (const line of lines) {
      if (line.startsWith("#EXT-X-TARGETDURATION:")) {
        const parsed = Number(line.split(":")[1]);
        if (Number.isFinite(parsed) && parsed > 0) targetDuration = Math.ceil(parsed);
      } else if (line.startsWith("#EXTINF:")) {
        pendingInf = line;
      } else if (!line.startsWith("#")) {
        const url = resolveUrl(playlistUrl, line);
        const extMatch = url.split("?")[0].match(/\.(ts|m4s|mp4|aac)$/i);
        const ext = extMatch ? `.${extMatch[1].toLowerCase()}` : ".ts";
        segments.push({ url, inf: pendingInf, ext });
        pendingInf = "#EXTINF:6.0,";
      }
    }
    if (segments.length === 0) {
      throw new Error("HLS playlist contains no playable media segments.");
    }
    return { segments, targetDuration };
  }

  /**
   * Downloads an unencrypted HLS stream into a self-contained private local bundle:
   *   <offline_media>/<title>_hls/playlist.m3u8
   *   <offline_media>/<title>_hls/seg_00001.ts ...
   * Playable natively inside NeliPlay's in-app hls.js player (NO VLC needed!).
   */
  async function downloadHlsBundle(id, signal) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return;

    const { segments, targetDuration } = await resolveHlsPlaylist(item.streamUrl, signal);
    const bundleDir = item.bundleDir || path.dirname(item.filePath);
    fs.mkdirSync(bundleDir, { recursive: true });

    let startIdx = Math.max(0, Number(item.hlsNextSegmentIndex || 0));
    let bytesWritten = Number(item.bytesDownloaded || 0);
    if (startIdx > 0) {
      const prevSegName = `seg_${String(startIdx).padStart(5, "0")}${segments[startIdx - 1]?.ext || ".ts"}`;
      if (!fs.existsSync(path.join(bundleDir, prevSegName))) {
        startIdx = 0;
        bytesWritten = 0;
      }
    }

    const localNames = segments.map(
      (s, idx) => `seg_${String(idx + 1).padStart(5, "0")}${s.ext}`
    );

    for (let i = startIdx; i < segments.length; i += 1) {
      if (signal.aborted) {
        const abortErr = new Error("Aborted");
        abortErr.name = "AbortError";
        throw abortErr;
      }
      const t0 = Date.now();
      const segRes = await fetchImpl(segments[i].url, {
        headers: { "User-Agent": "NeliPlay-Desktop/1.0.0" },
        signal,
      });
      if (!segRes.ok) {
        throw new Error(`Segment ${i + 1}/${segments.length} failed (HTTP ${segRes.status})`);
      }
      const buf = Buffer.from(await segRes.arrayBuffer());
      if (buf.length === 0) {
        throw new Error(`Segment ${i + 1}/${segments.length} returned empty data.`);
      }
      const segPath = path.join(bundleDir, localNames[i]);
      fs.writeFileSync(segPath, buf);
      bytesWritten += buf.length;

      const dt = Math.max(0.05, (Date.now() - t0) / 1000);
      const speedBps = Math.round(buf.length / dt);
      const pct = Math.min(99, Math.round(((i + 1) / segments.length) * 100));
      updateItem(id, {
        bytesDownloaded: bytesWritten,
        totalBytes: Math.round((bytesWritten / (i + 1)) * segments.length),
        percent: pct,
        speedBps,
        hlsNextSegmentIndex: i + 1,
        hlsTotalSegments: segments.length,
        statusNote: `Downloading segment ${i + 1} / ${segments.length}`,
      });
    }

    // Write self-contained local HLS manifest pointing to local relative segments
    const manifestLines = [
      "#EXTM3U",
      "#EXT-X-VERSION:3",
      `#EXT-X-TARGETDURATION:${targetDuration}`,
      "#EXT-X-MEDIA-SEQUENCE:0",
      "#EXT-X-PLAYLIST-TYPE:VOD",
    ];
    for (let i = 0; i < segments.length; i += 1) {
      manifestLines.push(segments[i].inf || `#EXTINF:${targetDuration}.0,`);
      manifestLines.push(localNames[i]);
    }
    manifestLines.push("#EXT-X-ENDLIST");
    fs.writeFileSync(item.filePath, `${manifestLines.join("\n")}\n`, "utf8");
  }

  function pauseDownload(id) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false, error: "Download not found." };
    updateItem(id, { status: "paused", statusNote: "Paused by user", speedBps: 0 });
    const controller = activeControllers.get(id);
    if (controller) controller.abort();
    return { ok: true };
  }

  function resumeDownload(id) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false, error: "Download not found." };
    updateItem(id, { status: "queued", statusNote: "Resuming...", speedBps: 0 });
    processQueue();
    return { ok: true };
  }

  function retryDownload(id) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false, error: "Download not found." };
    if (!item.filePath || !fs.existsSync(item.filePath)) {
      updateItem(id, {
        bytesDownloaded: 0,
        percent: 0,
        hlsNextSegmentIndex: 0,
      });
    }
    return resumeDownload(id);
  }

  function cancelDownload(id) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false, error: "Download not found." };
    updateItem(id, { status: "cancelled", statusNote: "Cancelled", speedBps: 0 });
    const controller = activeControllers.get(id);
    if (controller) controller.abort();
    cleanupItemFiles(item);
    downloads = downloads.filter((d) => d.id !== id);
    persistAndEmit();
    return { ok: true };
  }

  function removeDownload(id, deleteFile = true) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false, error: "Download not found." };
    const controller = activeControllers.get(id);
    if (controller) controller.abort();
    if (deleteFile) {
      cleanupItemFiles(item);
    }
    downloads = downloads.filter((d) => d.id !== id);
    persistAndEmit();
    return { ok: true };
  }

  async function startBatchDownload(mediaList = []) {
    const items = Array.isArray(mediaList) ? mediaList : [];
    let startedCount = 0;
    let skippedCount = 0;
    let failedCount = 0;
    for (const media of items) {
      if (!media || !media.streamUrl || media.isAdult || media.isLive) {
        skippedCount += 1;
        continue;
      }
      const res = await startDownload(media);
      if (res && res.ok) startedCount += 1;
      else if (res && res.duplicate) skippedCount += 1;
      else failedCount += 1;
    }
    return { ok: true, startedCount, skippedCount, failedCount };
  }

  function pauseAllActive() {
    let pausedCount = 0;
    for (const d of downloads) {
      if (d.status === "downloading" || d.status === "queued") {
        pauseDownload(d.id);
        pausedCount += 1;
      }
    }
    return { ok: true, pausedCount };
  }

  function resumeAllPaused() {
    let resumedCount = 0;
    for (const d of downloads) {
      if (d.status === "paused") {
        resumeDownload(d.id);
        resumedCount += 1;
      }
    }
    return { ok: true, resumedCount };
  }

  function retryAllFailed() {
    let retriedCount = 0;
    for (const d of downloads) {
      if (d.status === "failed" || d.status === "cancelled" || d.status === "missing") {
        retryDownload(d.id);
        retriedCount += 1;
      }
    }
    return { ok: true, retriedCount };
  }

  function clearCompleted() {
    const before = downloads.length;
    downloads = downloads.filter((d) => d.status !== "completed" && d.status !== "cancelled");
    const clearedCount = before - downloads.length;
    if (clearedCount > 0) {
      persistAndEmit();
    }
    return { ok: true, clearedCount };
  }

  return {
    loadPersisted,
    listDownloads,
    getActiveCount,
    isDownloadAllowed,
    startDownload,
    startBatchDownload,
    pauseDownload,
    resumeDownload,
    retryDownload,
    cancelDownload,
    removeDownload,
    pauseAllActive,
    resumeAllPaused,
    retryAllFailed,
    clearCompleted,
  };
}

module.exports = {
  sanitizeFileName,
  resolveSafeChildPath,
  resolveSafeNestedPath,
  isHlsStreamUrl,
  validateDownloadedMp4,
  createDownloadManager,
};
