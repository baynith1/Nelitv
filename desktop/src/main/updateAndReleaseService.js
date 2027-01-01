const crypto = require("crypto");
const fs = require("fs");
const path = require("path");
const { APP_IDENTITY } = require("./platformConfig");

/**
 * Extracts a normalized semantic version string (e.g. "5.7.0") from tags like "v5.7.0" or "NeliPlay 5.8.0".
 */
function extractSemver(raw) {
  const match = String(raw || "").match(/(?:^|[^0-9])v?(\d+\.\d+(?:\.\d+)?)(?:[^0-9]|$)/i);
  return match ? match[1] : null;
}

function isVersionNewer(currentVersion, remoteVersion) {
  const c = extractSemver(currentVersion);
  const r = extractSemver(remoteVersion);
  if (!c || !r) return false;
  const cParts = c.split(".").map((n) => Number(n) || 0);
  const rParts = r.split(".").map((n) => Number(n) || 0);
  const len = Math.max(cParts.length, rParts.length);
  for (let i = 0; i < len; i += 1) {
    const cv = cParts[i] || 0;
    const rv = rParts[i] || 0;
    if (rv > cv) return true;
    if (rv < cv) return false;
  }
  return false;
}

function isWindowsReleaseTag(tagName) {
  const tag = String(tagName || "").trim().toLowerCase();
  const prefixes = APP_IDENTITY.windowsReleaseTagPrefixes || ["win-v", "desktop-v", "pc-v"];
  return prefixes.some((p) => tag.startsWith(p));
}

/**
 * Strictly selects ONLY verified Android .apk assets from GitHub Releases.
 * Exclusively for the PC Header "Install Mobile App" QR popup.
 * NEVER selects Windows-only releases or .exe/.msi/.yml installers.
 */
function findLatestAndroidApkRelease(releasesArray) {
  const list = Array.isArray(releasesArray)
    ? releasesArray
    : releasesArray && typeof releasesArray === "object"
    ? [releasesArray]
    : [];

  for (const rel of list) {
    if (!rel || rel.draft) continue;
    if (isWindowsReleaseTag(rel.tag_name)) continue;
    const assets = Array.isArray(rel.assets) ? rel.assets : [];
    const apkAsset = assets.find((a) => {
      const name = String(a?.name || "").toLowerCase();
      const url = String(a?.browser_download_url || "").toLowerCase();
      return (
        (name.endsWith(".apk") || url.endsWith(".apk")) &&
        !name.endsWith(".exe") &&
        !name.endsWith(".msi") &&
        url.startsWith("https://")
      );
    });
    if (apkAsset) {
      return {
        verified: true,
        tagName: String(rel.tag_name || ""),
        releaseName: String(rel.name || `NeliPlay ${rel.tag_name || ""}`).trim(),
        releasePageUrl: String(rel.html_url || ""),
        apkDownloadUrl: String(apkAsset.browser_download_url),
        apkFileName: String(apkAsset.name || "NeliPlay.apk"),
        apkSizeBytes: Number(apkAsset.size || 0),
        apkSha256: String(apkAsset.digest || "").replace(/^sha256:/i, ""),
        publishedAt: String(rel.published_at || ""),
      };
    }
  }
  return null;
}

/**
 * Strictly selects ONLY independent Windows PC releases (`win-v*` / `desktop-v*` / `pc-v*`
 * or dedicated Windows-only releases containing `windows-latest.yml` / `.exe` without Android `.apk`).
 * Publishing Android Mobile or Android TV APK releases (e.g. `v6.3.0`, `v6.4.1`) MUST NEVER trigger PC updates!
 */
function findLatestWindowsRelease(releasesArray, targetArch = "x64") {
  const list = Array.isArray(releasesArray)
    ? releasesArray
    : releasesArray && typeof releasesArray === "object"
    ? [releasesArray]
    : [];

  for (const rel of list) {
    if (!rel || rel.draft) continue;
    const assets = Array.isArray(rel.assets) ? rel.assets : [];
    const tagStr = String(rel.tag_name || "").trim();
    const hasApkAsset = assets.some((a) =>
      String(a?.name || "").toLowerCase().endsWith(".apk")
    );
    const ymlAsset = assets.find((a) => {
      const n = String(a?.name || "").toLowerCase();
      return n === "windows-latest.yml" || n === "windows.yml" || n === "latest.yml";
    });
    const isExplicitWinTag = isWindowsReleaseTag(tagStr);
    const hasDedicatedWinYml = assets.some((a) => {
      const n = String(a?.name || "").toLowerCase();
      return n === "windows-latest.yml" || n === "windows.yml";
    });

    // Strict separation: ignore mixed or Android-versioned `v6.*` releases that carry an APK
    // unless the release uses an explicit Windows tag (`win-v*` / `desktop-v*`) or dedicated `windows-latest.yml`.
    if (!isExplicitWinTag && !hasDedicatedWinYml) {
      if (hasApkAsset) continue;
      const semver = extractSemver(tagStr);
      const major = semver ? Number(semver.split(".")[0]) : 0;
      const relTitleLower = String(rel.name || "").toLowerCase();
      const mentionsWindows =
        relTitleLower.includes("windows") || relTitleLower.includes("desktop") || relTitleLower.includes("pc");
      // Reject legacy/Android 5.x/6.x tags that do not explicitly target Windows Desktop
      if (major >= 5 && !mentionsWindows) continue;
    }

    const exeAssets = assets.filter((a) => {
      const name = String(a?.name || "").toLowerCase();
      const url = String(a?.browser_download_url || "").toLowerCase();
      return (
        (name.endsWith(".exe") || url.endsWith(".exe")) &&
        !name.endsWith(".apk") &&
        !name.includes("portable") &&
        url.startsWith("https://")
      );
    });
    if (exeAssets.length === 0) continue;

    // Prefer NSIS Setup installer (NeliPlay-Setup.exe / arch-matched x64) and reject arm64-only builds on x64
    const archLower = String(targetArch || "x64").toLowerCase();
    const compatibleExeAssets = exeAssets.filter((a) => {
      const n = String(a.name || "").toLowerCase();
      if (archLower === "x64" && n.includes("arm64")) return false;
      if (archLower === "arm64" && (n.includes("x64") || n.includes("ia32"))) return false;
      return true;
    });
    const matchedExe =
      compatibleExeAssets.find((a) => String(a.name || "").toLowerCase() === "neliplay-setup.exe") ||
      compatibleExeAssets.find(
        (a) =>
          String(a.name || "").toLowerCase().includes("setup") &&
          String(a.name || "").toLowerCase().includes(archLower)
      ) ||
      compatibleExeAssets.find((a) => String(a.name || "").toLowerCase().includes("setup")) ||
      compatibleExeAssets.find((a) => String(a.name || "").toLowerCase().includes(archLower)) ||
      compatibleExeAssets[0] ||
      null;

    if (!matchedExe) continue;

    return {
      verified: true,
      channel: "windows",
      tagName: tagStr,
      version: extractSemver(tagStr) || extractSemver(rel.name) || tagStr,
      releaseName: String(rel.name || `NeliPlay Desktop ${tagStr}`).trim(),
      releaseNotes: String(rel.body || "Stability, security, and playback improvements."),
      releasePageUrl: String(rel.html_url || ""),
      installerUrl: String(matchedExe.browser_download_url),
      installerName: String(matchedExe.name || "NeliPlay-Setup.exe"),
      installerSizeBytes: Number(matchedExe.size || 0),
      installerSha256: String(matchedExe.digest || "").replace(/^sha256:/i, ""),
      hasLatestYml: Boolean(ymlAsset),
      compatibleArch: archLower,
      publishedAt: String(rel.published_at || ""),
    };
  }
  return null;
}

async function generateQrDataUrl(targetUrl) {
  if (!targetUrl || !/^https:\/\//i.test(targetUrl)) return "";
  try {
    const QRCode = require("qrcode");
    return await QRCode.toDataURL(targetUrl, {
      width: 240,
      margin: 2,
      errorCorrectionLevel: "M",
      color: {
        dark: "#040712",
        light: "#FFFFFF",
      },
    });
  } catch {
    return "";
  }
}

async function computeFileSha256(filePath) {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash("sha256");
    const stream = fs.createReadStream(filePath);
    stream.on("data", (chunk) => hash.update(chunk));
    stream.on("end", () => resolve(hash.digest("hex")));
    stream.on("error", reject);
  });
}

function createUpdateAndReleaseService({
  fetchImpl = global.fetch,
  currentVersion = APP_IDENTITY.version,
  arch = process.arch || "x64",
  isPackaged = false,
  tempDir = "",
  onNotify = () => {},
  onUpdateStateChanged = () => {},
} = {}) {
  let cachedAndroidQr = null;
  let cachedWindowsUpdate = null;
  let electronAutoUpdater = null;
  let activeDownloadAbort = null;

  let updaterState = {
    stage: "idle", // idle | checking | available | downloading | downloaded | installing | up_to_date | error
    currentVersion,
    latestVersion: currentVersion,
    releaseNotes: "",
    percent: 0,
    bytesPerSecond: 0,
    transferred: 0,
    total: 0,
    error: "",
    statusMessage: `NeliPlay Desktop v${currentVersion}`,
    usingElectronUpdater: false,
  };

  function emitUpdaterState(patch) {
    updaterState = { ...updaterState, ...patch };
    onUpdateStateChanged(updaterState);
    return updaterState;
  }

  /**
   * Configures genuine `electron-updater` when running as an installed packaged Windows application.
   * - Strictly user-approved (`autoDownload = false`, `autoInstallOnAppQuit = false`).
   * - Never forces an update popup on PC.
   */
  function initNativeElectronUpdater() {
    if (!isPackaged || process.platform !== "win32") return false;
    try {
      const { autoUpdater } = require("electron-updater");
      autoUpdater.autoDownload = false;
      autoUpdater.autoInstallOnAppQuit = false;
      autoUpdater.allowDowngrade = false;
      autoUpdater.setFeedURL({
        provider: "github",
        owner: APP_IDENTITY.githubOwner,
        repo: APP_IDENTITY.githubRepo,
      });

      autoUpdater.on("checking-for-update", () => {
        emitUpdaterState({ stage: "checking", error: "", statusMessage: "Checking GitHub Releases for Windows updates..." });
      });

      autoUpdater.on("update-available", (info) => {
        const notes = Array.isArray(info?.releaseNotes)
          ? info.releaseNotes.map((n) => n.note || "").join("\n")
          : String(info?.releaseNotes || "New Windows desktop update available.");
        emitUpdaterState({
          stage: "available",
          latestVersion: String(info?.version || ""),
          releaseNotes: notes,
          usingElectronUpdater: true,
          statusMessage: `NeliPlay Desktop v${info?.version} is ready to download.`,
        });
        onNotify({
          kind: "app_update",
          dedupeKey: `win_update_${info?.version}`,
          title: "NeliPlay Windows Update Available",
          body: `Version ${info?.version} is ready. Open NeliPlay to review release notes and install.`,
          action: "open_windows_update",
        });
      });

      autoUpdater.on("update-not-available", () => {
        emitUpdaterState({
          stage: "up_to_date",
          latestVersion: currentVersion,
          statusMessage: `You are up to date (NeliPlay Desktop v${currentVersion}).`,
        });
      });

      autoUpdater.on("download-progress", (p) => {
        emitUpdaterState({
          stage: "downloading",
          percent: Math.round(Number(p?.percent || 0)),
          bytesPerSecond: Number(p?.bytesPerSecond || 0),
          transferred: Number(p?.transferred || 0),
          total: Number(p?.total || 0),
          statusMessage: `Downloading update: ${Math.round(Number(p?.percent || 0))}%`,
        });
      });

      autoUpdater.on("update-downloaded", (info) => {
        emitUpdaterState({
          stage: "downloaded",
          percent: 100,
          latestVersion: String(info?.version || updaterState.latestVersion),
          statusMessage: `Update v${info?.version || updaterState.latestVersion} verified and ready to install.`,
        });
      });

      autoUpdater.on("error", (err) => {
        emitUpdaterState({
          stage: "error",
          error: err?.message || "Windows update check encountered an error.",
          statusMessage: "Update failed — you can safely retry anytime.",
        });
      });

      electronAutoUpdater = autoUpdater;
      return true;
    } catch {
      return false;
    }
  }

  async function fetchGitHubReleases() {
    const headers = {
      Accept: "application/vnd.github+json",
      "User-Agent": `NeliPlay-Desktop/${currentVersion}`,
    };
    try {
      const res = await fetchImpl(APP_IDENTITY.githubReleasesApiUrl, { headers });
      if (res.ok) {
        const list = await res.json();
        if (Array.isArray(list) && list.length > 0) return list;
      }
    } catch {
      // Fallback to /releases/latest
    }
    try {
      const latestRes = await fetchImpl(APP_IDENTITY.githubLatestReleaseApiUrl, { headers });
      if (latestRes.ok) {
        const one = await latestRes.json();
        if (one && typeof one === "object") return [one];
      }
    } catch {
      // Offline or rate-limited
    }
    return null;
  }

  /**
   * Exclusively for the PC Header "Install Mobile App" QR popup.
   * Strictly verifies Android .apk release assets and NEVER uses Windows updates.
   */
  async function getAndroidMobileQrInfo({ force = false } = {}) {
    if (!force && cachedAndroidQr && Date.now() - cachedAndroidQr.fetchedAtMs < 15 * 60 * 1000) {
      return cachedAndroidQr;
    }

    const releases = await fetchGitHubReleases();
    const androidRelease = releases ? findLatestAndroidApkRelease(releases) : null;

    if (androidRelease && androidRelease.apkDownloadUrl) {
      const qrDataUrl = await generateQrDataUrl(androidRelease.apkDownloadUrl);
      cachedAndroidQr = {
        verified: true,
        title: "Install NeliPlay Mobile App",
        qrLabel: "Scan to Download NeliPlay Mobile App",
        versionTag: androidRelease.tagName,
        releaseName: androidRelease.releaseName,
        apkDownloadUrl: androidRelease.apkDownloadUrl,
        apkFileName: androidRelease.apkFileName,
        apkSizeBytes: androidRelease.apkSizeBytes,
        releasePageUrl: androidRelease.releasePageUrl,
        qrDataUrl,
        compatibility: "Android 7.0 (API 24) and newer • Phones & Tablets",
        instructions: [
          "Open your Android phone camera or QR scanner and scan the code.",
          "Tap the verified NeliPlay APK download link to download the Android installer.",
          "Open the downloaded APK and allow installation from your browser if prompted.",
        ],
        fetchedAtMs: Date.now(),
      };
      return cachedAndroidQr;
    }

    return {
      verified: false,
      title: "Install NeliPlay Mobile App",
      qrLabel: "Scan to Download NeliPlay Mobile App",
      versionTag: "",
      apkDownloadUrl: "",
      releasePageUrl: `https://github.com/${APP_IDENTITY.githubOwner}/${APP_IDENTITY.githubRepo}/releases`,
      qrDataUrl: "",
      compatibility: "Android 7.0 (API 24) and newer • Phones & Tablets",
      error: releases
        ? `No verified Android .apk release asset was found in GitHub Releases (${APP_IDENTITY.githubOwner}/${APP_IDENTITY.githubRepo}).`
        : `Could not reach GitHub Releases (${APP_IDENTITY.githubOwner}/${APP_IDENTITY.githubRepo}) to verify the latest Android APK URL. Check your internet connection and click Retry.`,
      instructions: [
        "Connect to the internet and click Retry Verification to load the official Android APK QR code.",
        "Or open the official GitHub Releases page directly to download the Android APK.",
      ],
      fetchedAtMs: Date.now(),
    };
  }

  /**
   * Independent Windows PC Update Check (NEVER forces a blocking modal; NEVER uses .apk files).
   */
  async function checkForWindowsUpdate({ notifyIfAvailable = false } = {}) {
    emitUpdaterState({ stage: "checking", error: "" });

    // 1. Check live GitHub Releases API for compatible Windows x64 .exe + latest.yml
    const releases = await fetchGitHubReleases();
    if (!releases) {
      const offlineMsg = "Unable to check GitHub Releases right now. Check your internet connection.";
      emitUpdaterState({ stage: "error", error: offlineMsg, statusMessage: offlineMsg });
      return {
        checked: false,
        currentVersion,
        updateAvailable: false,
        statusMessage: offlineMsg,
      };
    }

    const winRelease = findLatestWindowsRelease(releases, arch);
    if (!winRelease) {
      const msg = `You are running NeliPlay Desktop v${currentVersion}. No compatible Windows ${arch} update release is published yet.`;
      emitUpdaterState({ stage: "up_to_date", latestVersion: currentVersion, statusMessage: msg });
      return {
        checked: true,
        currentVersion,
        updateAvailable: false,
        hasWindowsReleasePublished: false,
        statusMessage: msg,
      };
    }

    // If packaged on Windows AND latest.yml exists, also sync electron-updater state
    if (electronAutoUpdater && winRelease.hasLatestYml) {
      try {
        await electronAutoUpdater.checkForUpdates();
      } catch {
        // Fall back gracefully to verified direct installer check below
      }
    }

    const isNewer = isVersionNewer(currentVersion, winRelease.version || winRelease.tagName);
    cachedWindowsUpdate = {
      checked: true,
      currentVersion,
      updateAvailable: isNewer,
      hasWindowsReleasePublished: true,
      hasLatestYml: winRelease.hasLatestYml,
      latestVersion: winRelease.version || winRelease.tagName,
      tagName: winRelease.tagName,
      releaseName: winRelease.releaseName,
      releaseNotes: winRelease.releaseNotes,
      releasePageUrl: winRelease.releasePageUrl,
      installerUrl: winRelease.installerUrl,
      installerName: winRelease.installerName,
      installerSizeBytes: winRelease.installerSizeBytes,
      installerSha256: winRelease.installerSha256,
      publishedAt: winRelease.publishedAt,
      statusMessage: isNewer
        ? `NeliPlay Desktop v${winRelease.version || winRelease.tagName} is available.`
        : `You are up to date (NeliPlay Desktop v${currentVersion}).`,
    };

    emitUpdaterState({
      stage: isNewer ? "available" : "up_to_date",
      latestVersion: cachedWindowsUpdate.latestVersion,
      releaseNotes: cachedWindowsUpdate.releaseNotes,
      statusMessage: cachedWindowsUpdate.statusMessage,
    });

    if (isNewer && notifyIfAvailable) {
      onNotify({
        kind: "app_update",
        dedupeKey: `win_update_${cachedWindowsUpdate.latestVersion}`,
        title: "NeliPlay Windows Update Available",
        body: `Version ${cachedWindowsUpdate.latestVersion} is ready to download. Click to review release notes.`,
        action: "open_windows_update",
      });
    }

    return cachedWindowsUpdate;
  }

  /**
   * Downloads the verified Windows update ONLY after explicit user approval.
   * Uses `electron-updater` when packaged with `latest.yml`, or falls back to direct SHA-256 verified `.exe` download.
   */
  async function downloadApprovedWindowsUpdate(onProgress = () => {}) {
    const info = cachedWindowsUpdate || (await checkForWindowsUpdate());
    if (!info || !info.updateAvailable || !info.installerUrl) {
      return { ok: false, error: "No compatible Windows update is available." };
    }
    if (!info.installerUrl.toLowerCase().endsWith(".exe")) {
      return { ok: false, error: "Safety check failed: remote asset is not a Windows .exe installer." };
    }

    // Path 1: Genuine electron-updater download (uses latest.yml SHA-512 blockmap verification)
    if (electronAutoUpdater && info.hasLatestYml) {
      try {
        emitUpdaterState({ stage: "downloading", percent: 0, error: "" });
        await electronAutoUpdater.downloadUpdate();
        emitUpdaterState({
          stage: "downloaded",
          percent: 100,
          statusMessage: `Update v${info.latestVersion} downloaded and verified. Click Restart & Install to finish.`,
        });
        return { ok: true, mode: "electron_updater", readyToQuitAndInstall: true, version: info.latestVersion };
      } catch (err) {
        // Fall through to verified direct NSIS download if blockmap fails
        emitUpdaterState({ error: err?.message || "" });
      }
    }

    // Path 2: Direct HTTPS Windows .exe download with abort & SHA-256 integrity verification
    const outDir = tempDir || path.join(require("os").tmpdir(), "neliplay-updates");
    fs.mkdirSync(outDir, { recursive: true });
    const safeFileName = path.basename(info.installerName || "NeliPlay-Setup.exe");
    const destPath = path.join(outDir, safeFileName);
    const partPath = `${destPath}.part`;

    activeDownloadAbort = new AbortController();
    emitUpdaterState({ stage: "downloading", percent: 0, error: "" });

    try {
      const res = await fetchImpl(info.installerUrl, {
        headers: { "User-Agent": `NeliPlay-Desktop/${currentVersion}` },
        signal: activeDownloadAbort.signal,
      });
      if (!res.ok) {
        throw new Error(`Failed to download Windows installer (HTTP ${res.status}).`);
      }

      const total = Number(res.headers.get("content-length") || info.installerSizeBytes || 0);
      let received = 0;
      const out = fs.createWriteStream(partPath);
      const reader = res.body.getReader();

      try {
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          const buf = Buffer.from(value);
          out.write(buf);
          received += buf.length;
          const percent = total > 0 ? Math.min(100, Math.round((received / total) * 100)) : 0;
          emitUpdaterState({ stage: "downloading", percent, transferred: received, total });
          onProgress({ received, total, percent });
        }
      } finally {
        await new Promise((resolve) => out.end(resolve));
      }

      // Integrity verification against GitHub Release SHA-256 digest when provided
      if (info.installerSha256) {
        const actualHash = await computeFileSha256(partPath);
        if (actualHash.toLowerCase() !== info.installerSha256.toLowerCase()) {
          fs.unlinkSync(partPath);
          throw new Error("Integrity verification failed (SHA-256 mismatch). Update aborted for safety.");
        }
      }

      fs.renameSync(partPath, destPath);
      emitUpdaterState({
        stage: "downloaded",
        percent: 100,
        statusMessage: `Update v${info.latestVersion} verified and ready to install.`,
      });
      return { ok: true, mode: "nsis_installer", installerPath: destPath, version: info.latestVersion };
    } catch (err) {
      try {
        if (fs.existsSync(partPath)) fs.unlinkSync(partPath);
      } catch {
        // ignore
      }
      const cancelled = err?.name === "AbortError";
      const msg = cancelled
        ? "Update download was cancelled."
        : err?.message || "Update download interrupted. Please retry.";
      emitUpdaterState({ stage: "error", error: msg, statusMessage: msg });
      return { ok: false, cancelled, error: msg };
    } finally {
      activeDownloadAbort = null;
    }
  }

  function cancelWindowsUpdateDownload() {
    if (activeDownloadAbort) {
      activeDownloadAbort.abort();
      activeDownloadAbort = null;
    }
    return { ok: true };
  }

  function quitAndInstallElectronUpdate() {
    if (electronAutoUpdater && updaterState.stage === "downloaded") {
      emitUpdaterState({ stage: "installing", statusMessage: "Installing update and restarting NeliPlay..." });
      electronAutoUpdater.quitAndInstall(false, true);
      return { ok: true };
    }
    return { ok: false, error: "No downloaded electron-updater package is ready." };
  }

  return {
    initNativeElectronUpdater,
    getUpdaterState: () => ({ ...updaterState }),
    getAndroidMobileQrInfo,
    checkForWindowsUpdate,
    downloadApprovedWindowsUpdate,
    cancelWindowsUpdateDownload,
    quitAndInstallElectronUpdate,
  };
}

module.exports = {
  extractSemver,
  isVersionNewer,
  isWindowsReleaseTag,
  findLatestAndroidApkRelease,
  findLatestWindowsRelease,
  generateQrDataUrl,
  createUpdateAndReleaseService,
};
