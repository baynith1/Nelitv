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
 * Strictly confines a target file path inside baseDir to prevent path traversal.
 */
function resolveSafeChildPath(baseDir, fileName) {
  const resolvedBase = path.resolve(baseDir);
  const safeName = path.basename(String(fileName || ""));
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
          statusNote: "File moved or deleted on disk",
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
      return { allowed: false, reason: "Live TV broadcasts cannot be downloaded." };
    }
    if (media.downloadEnabled === false) {
      return {
        allowed: false,
        reason: "Downloading is not permitted for this title.",
      };
    }
    const url = String(media.streamUrl || "").trim();
    if (!/^https?:\/\//i.test(url)) {
      return { allowed: false, reason: "No downloadable stream URL available for this title." };
    }
    if (/\.mpd(\?|$)/i.test(url) || media.clearKeys) {
      return {
        allowed: false,
        reason: "DRM-protected DASH streams cannot be downloaded offline.",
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
          error: "This title is already downloaded in your Library.",
          item: existing,
        };
      }
      // Resume or retry existing entry
      return resumeDownload(downloadId);
    }

    const folder = getDownloadFolder();
    const isHls = isHlsStreamUrl(media.streamUrl);
    const ext = isHls ? ".ts" : ".mp4";
    const safeTitle = sanitizeFileName(
      media.episodeLabel ? `${media.title} - ${media.episodeLabel}` : media.title
    );
    const fileName = `${safeTitle} [${sanitizeFileName(downloadId).slice(0, 16)}]${ext}`;
    const targetPath = resolveSafeChildPath(folder, fileName);

    const record = {
      id: downloadId,
      mediaId: String(media.id || downloadId),
      title: String(media.title || "Untitled"),
      subtitle: String(media.episodeLabel || media.genre || "Movie"),
      posterUrl: String(media.posterUrl || ""),
      type: String(media.type || "movie"),
      streamUrl: String(media.streamUrl),
      isHls,
      fileName,
      filePath: targetPath,
      folderPath: folder,
      status: "queued",
      statusNote: "Queued for download",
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

  async function executeDownload(id) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return;

    const controller = new AbortController();
    activeControllers.set(id, controller);

    try {
      fs.mkdirSync(path.dirname(item.filePath), { recursive: true });
      updateItem(id, { status: "downloading", statusNote: "Connecting...", speedBps: 0 });

      if (item.isHls) {
        await downloadHlsStream(id, controller.signal);
      } else {
        await downloadDirectHttpFile(id, controller.signal);
      }

      const finalItem = downloads.find((d) => d.id === id);
      if (finalItem && finalItem.status === "downloading") {
        const finalSize = fs.existsSync(finalItem.filePath)
          ? fs.statSync(finalItem.filePath).size
          : finalItem.bytesDownloaded;
        const completed = updateItem(id, {
          status: "completed",
          statusNote: "Ready for offline playback",
          bytesDownloaded: finalSize,
          totalBytes: Math.max(finalSize, finalItem.totalBytes || 0),
          percent: 100,
          speedBps: 0,
        });
        onNotify({
          kind: "download_completed",
          title: "Download Complete",
          body: `${completed.title} is ready to watch offline.`,
        });
      }
    } catch (err) {
      const current = downloads.find((d) => d.id === id);
      if (!current) return;
      if (err?.name === "AbortError" || current.status === "paused" || current.status === "cancelled") {
        // Intentional pause or cancel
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
    const headers = { "User-Agent": "NeliPlay-Desktop/5.7.0" };
    if (existingBytes > 0) {
      headers.Range = `bytes=${existingBytes}-`;
    }

    const res = await fetchImpl(item.streamUrl, { headers, signal });
    // Handle HTTP 416 Range Not Satisfiable (stale partial file) cleanly by restarting once from byte 0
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
        statusNote: "Finalizing download...",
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

  async function resolveHlsSegments(playlistUrl, signal) {
    const res = await fetchImpl(playlistUrl, {
      headers: { "User-Agent": "NeliPlay-Desktop/5.7.0" },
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
        return resolveHlsSegments(bestUrl, signal);
      }
    }

    const segments = [];
    for (const line of lines) {
      if (!line.startsWith("#")) {
        segments.push(resolveUrl(playlistUrl, line));
      }
    }
    if (segments.length === 0) {
      throw new Error("HLS playlist contains no playable media segments.");
    }
    return segments;
  }

  async function downloadHlsStream(id, signal) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return;

    const segments = await resolveHlsSegments(item.streamUrl, signal);
    let startIdx = Math.max(0, Number(item.hlsNextSegmentIndex || 0));
    if (startIdx > 0 && !fs.existsSync(item.filePath)) {
      startIdx = 0;
    }

    const out = fs.createWriteStream(item.filePath, {
      flags: startIdx > 0 ? "a" : "w",
    });

    let bytesWritten = startIdx > 0 && fs.existsSync(item.filePath) ? fs.statSync(item.filePath).size : 0;
    try {
      for (let i = startIdx; i < segments.length; i += 1) {
        if (signal.aborted) {
          const abortErr = new Error("Aborted");
          abortErr.name = "AbortError";
          throw abortErr;
        }
        const t0 = Date.now();
        const segRes = await fetchImpl(segments[i], {
          headers: { "User-Agent": "NeliPlay-Desktop/5.7.0" },
          signal,
        });
        if (!segRes.ok) {
          throw new Error(`Segment ${i + 1}/${segments.length} failed (HTTP ${segRes.status})`);
        }
        const buf = Buffer.from(await segRes.arrayBuffer());
        await new Promise((resolve, reject) => {
          out.write(buf, (err) => (err ? reject(err) : resolve()));
        });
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
    } finally {
      await new Promise((resolve) => out.end(resolve));
    }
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
    // Clean partial file safely within its download folder
    try {
      if (item.filePath && item.folderPath) {
        const safePath = resolveSafeChildPath(item.folderPath, path.basename(item.filePath));
        if (fs.existsSync(safePath)) fs.unlinkSync(safePath);
      }
    } catch {
      // ignore cleanup error
    }
    downloads = downloads.filter((d) => d.id !== id);
    persistAndEmit();
    return { ok: true };
  }

  function removeDownload(id, deleteFile = true) {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false, error: "Download not found." };
    const controller = activeControllers.get(id);
    if (controller) controller.abort();
    if (deleteFile && item.filePath && item.folderPath) {
      try {
        const safePath = resolveSafeChildPath(item.folderPath, path.basename(item.filePath));
        if (fs.existsSync(safePath)) fs.unlinkSync(safePath);
      } catch {
        // ignore
      }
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
  isHlsStreamUrl,
  createDownloadManager,
};
