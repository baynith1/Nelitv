const fs = require("fs");
const os = require("os");
const path = require("path");

const HOME_CONTINUE_WATCHING_TTL_MS = 24 * 60 * 60 * 1000;
const MAX_CONTINUE_ITEMS = 40;
const MAX_WATCHED_ITEMS = 120;
const MAX_SEARCH_HISTORY = 12;

/**
 * Strict NeliPlay Midnight Business Rule (identical across Mobile, TV, and PC):
 * Midnight / 18+ content must NEVER appear in Continue Watching, create resume cards,
 * or enter Watch History / normal resume recommendations.
 */
function isMidnightContentItem(item) {
  if (!item || typeof item !== "object") return false;
  if (item.isAdult === true || item.isMidnight === true) return true;
  const type = String(item.type || "").toLowerCase();
  const tag = String(item.contentTypeTag || "").toLowerCase();
  const rating = String(item.rating || "").toLowerCase();
  const genre = String(item.genre || "").toLowerCase();
  const id = String(item.id || "").toLowerCase();
  const seriesId = String(item.seriesId || "").toLowerCase();

  if (
    type === "adult" ||
    tag === "mature_romance" ||
    tag === "midnight" ||
    rating === "18+" ||
    id.startsWith("adult_") ||
    seriesId.startsWith("adult_")
  ) {
    return true;
  }
  const adultMarkers = ["midnight", "18+", "erotic", "mature drama", "adult", "伦理", "成人", "情色"];
  return adultMarkers.some((m) => genre.includes(m));
}

const DEFAULT_NOTIFICATION_PREFS = Object.freeze({
  download_completed: true,
  download_failed: true,
  new_content: true,
  payment_success: true,
  payment_issue: true,
  subscription_reminder: true,
  app_update: true,
  account: true,
});

function createSecureStore({ userDataDir, safeStorage } = {}) {
  const baseDir = userDataDir || path.join(os.homedir(), ".neliplay-desktop");
  fs.mkdirSync(baseDir, { recursive: true });

  const settingsFile = path.join(baseDir, "settings.json");
  const libraryFile = path.join(baseDir, "library.json");
  const sessionFile = path.join(baseDir, "session.bin");
  const subscriptionFile = path.join(baseDir, "subscription.json");
  const recoveryFile = path.join(baseDir, "recovery.json");

  // Private application storage for in-app offline playback (no external VLC folder required)
  const defaultDownloadDir = path.join(baseDir, "offline_media");

  const defaultSettings = {
    downloadFolder: defaultDownloadDir,
    notificationsEnabled: true,
    notificationCategories: { ...DEFAULT_NOTIFICATION_PREFS },
    systemTrayEnabled: false,
    autoPlayNextEpisode: true,
    preferredAudio: "AUTO",
    preferredQuality: "AUTO",
    // Privacy-respecting location settings
    locationMode: "auto", // "auto" | "manual"
    manualCountryCode: "",
    windowsLocationConsent: false,
    cachedRegion: null,
    windowBounds: {
      width: 1360,
      height: 840,
      x: null,
      y: null,
      isMaximized: false,
    },
  };

  const defaultLibrary = {
    continueWatching: [],
    watchHistory: [],
    watched: [],
    favorites: [],
    saved: [],
    episodeProgress: {},
    searchHistory: [],
    downloads: [],
  };

  const defaultSubscription = {
    isVerified: false,
    planId: "",
    planTitle: "",
    amountTzs: 0,
    currency: "TZS",
    phoneNumber: "",
    orderId: "",
    activatedAtMs: 0,
    expiresAtMs: 0,
    linkedUserEmail: "",
    linkedUserUid: "",
    provider: "",
    pendingOrder: null,
  };

  function readJson(filePath, fallback) {
    try {
      if (!fs.existsSync(filePath)) return structuredClone(fallback);
      const raw = fs.readFileSync(filePath, "utf8");
      const parsed = JSON.parse(raw);
      return { ...structuredClone(fallback), ...parsed };
    } catch {
      return structuredClone(fallback);
    }
  }

  function atomicWriteJson(filePath, data) {
    const tmpPath = `${filePath}.tmp`;
    fs.writeFileSync(tmpPath, JSON.stringify(data, null, 2), "utf8");
    fs.renameSync(tmpPath, filePath);
  }

  function getSettings() {
    const current = readJson(settingsFile, defaultSettings);
    if (!current.downloadFolder || typeof current.downloadFolder !== "string") {
      current.downloadFolder = defaultDownloadDir;
    }
    current.notificationCategories = {
      ...DEFAULT_NOTIFICATION_PREFS,
      ...(current.notificationCategories || {}),
    };
    return current;
  }

  function updateSettings(patch) {
    const current = getSettings();
    const next = {
      ...current,
      ...patch,
      notificationCategories: {
        ...current.notificationCategories,
        ...(patch?.notificationCategories || {}),
      },
      windowBounds: {
        ...current.windowBounds,
        ...(patch?.windowBounds || {}),
      },
    };
    atomicWriteJson(settingsFile, next);
    return next;
  }

  function getSubscription() {
    return readJson(subscriptionFile, defaultSubscription);
  }

  function saveSubscription(sub) {
    const next = { ...structuredClone(defaultSubscription), ...(sub || {}) };
    atomicWriteJson(subscriptionFile, next);
    return next;
  }

  function clearSubscription() {
    return saveSubscription(defaultSubscription);
  }

  function sanitizeLibrary(lib) {
    let changed = false;
    // Strict Midnight Rule: Exclude Midnight content from Continue Watching ONLY.
    // Watch History preserves existing viewing history behavior without auto-stripping Midnight.
    const cleanContinue = (lib.continueWatching || []).filter((e) => !isMidnightContentItem(e));
    if (cleanContinue.length !== (lib.continueWatching || []).length) changed = true;

    return {
      changed,
      library: {
        ...lib,
        continueWatching: cleanContinue,
        watchHistory: Array.isArray(lib.watchHistory) ? lib.watchHistory : [],
        watched: Array.isArray(lib.watched) ? lib.watched : [],
        favorites: Array.isArray(lib.favorites) ? lib.favorites : [],
        saved: Array.isArray(lib.saved) ? lib.saved : [],
        episodeProgress: lib.episodeProgress && typeof lib.episodeProgress === "object" ? lib.episodeProgress : {},
      },
    };
  }

  function getLibrary() {
    const raw = readJson(libraryFile, defaultLibrary);
    const { changed, library } = sanitizeLibrary(raw);
    if (changed) {
      atomicWriteJson(libraryFile, library);
    }
    return library;
  }

  function saveLibrary(lib) {
    const { library } = sanitizeLibrary(lib);
    atomicWriteJson(libraryFile, library);
    return library;
  }

  function recordWatchProgress(payload) {
    if (!payload || !payload.id || !payload.title) return getLibrary();
    const isMidnight = isMidnightContentItem(payload);
    const lib = getLibrary();
    const pos = Math.max(0, Number(payload.positionSec || 0));
    const dur = Math.max(0, Number(payload.durationSec || 0));
    const pct = payload.isLive
      ? 100
      : dur > 2
      ? Math.min(100, Math.max(1, Math.round((pos / dur) * 100)))
      : pos > 0
      ? 5
      : 1;

    const entry = {
      id: String(payload.id),
      seriesId: String(payload.seriesId || ""),
      episodeId: String(payload.episodeId || ""),
      seasonNumber: Number(payload.seasonNumber || 0),
      episodeNumber: Number(payload.episodeNumber || 0),
      title: String(payload.title),
      subtitle: String(payload.subtitle || ""),
      posterUrl: String(payload.posterUrl || ""),
      backdropUrl: String(payload.backdropUrl || ""),
      genre: String(payload.genre || (payload.isLive ? "Live TV" : "Movie")),
      type: String(payload.type || (payload.isSeries ? "series" : "movie")),
      isSeries: Boolean(payload.isSeries),
      isLive: Boolean(payload.isLive),
      isAdult: isMidnight,
      streamUrl: String(payload.streamUrl || ""),
      positionSec: pos,
      durationSec: dur,
      progressPercent: pct,
      updatedAtMs: Date.now(),
    };

    if (!entry.isLive) {
      if (pct >= 92) {
        lib.continueWatching = lib.continueWatching.filter((x) => x.id !== entry.id);
        lib.watched = [entry, ...lib.watched.filter((x) => x.id !== entry.id)].slice(
          0,
          MAX_WATCHED_ITEMS
        );
      } else if (!isMidnight) {
        // CRITICAL MIDNIGHT RULE: NEVER add Midnight content to Continue Watching
        lib.continueWatching = [
          entry,
          ...lib.continueWatching.filter((x) => x.id !== entry.id),
        ].slice(0, MAX_CONTINUE_ITEMS);
      }

      if (entry.episodeId && !isMidnight) {
        lib.episodeProgress[entry.episodeId] = {
          episodeId: entry.episodeId,
          seriesId: entry.seriesId || entry.id,
          seasonNumber: entry.seasonNumber || 1,
          episodeNumber: entry.episodeNumber || 1,
          positionSec: pos,
          durationSec: dur,
          progressPercent: pct,
          completed: pct >= 92,
          updatedAtMs: entry.updatedAtMs,
        };
      }
    }

    // Watch History preserves standard viewing history behavior
    lib.watchHistory = [entry, ...lib.watchHistory.filter((x) => x.id !== entry.id)].slice(
      0,
      MAX_WATCHED_ITEMS
    );

    return saveLibrary(lib);
  }

  function getHomeContinueWatching(nowMs = Date.now()) {
    const lib = getLibrary();
    return lib.continueWatching.filter(
      (entry) =>
        !entry.isLive &&
        !isMidnightContentItem(entry) &&
        entry.progressPercent < 95 &&
        nowMs - (entry.updatedAtMs || 0) <= HOME_CONTINUE_WATCHING_TTL_MS * 14
    );
  }

  function removeContinueWatching(id) {
    const lib = getLibrary();
    lib.continueWatching = lib.continueWatching.filter((x) => x.id !== id);
    return saveLibrary(lib);
  }

  function clearWatchHistory() {
    const lib = getLibrary();
    lib.continueWatching = [];
    lib.watchHistory = [];
    lib.watched = [];
    lib.episodeProgress = {};
    return saveLibrary(lib);
  }

  function normalizeLibraryEntry(media) {
    return {
      id: String(media.id),
      title: String(media.title || ""),
      posterUrl: String(media.posterUrl || ""),
      backdropUrl: String(media.backdropUrl || ""),
      type: String(media.type || "movie"),
      genre: String(media.genre || ""),
      releaseYear: String(media.releaseYear || ""),
      rating: String(media.rating || ""),
      streamUrl: String(media.streamUrl || ""),
      synopsis: String(media.synopsis || ""),
      isSeries: Boolean(media.isSeries || media.type === "series"),
      isAdult: isMidnightContentItem(media),
      savedAtMs: Date.now(),
    };
  }

  function toggleFavorite(media) {
    if (!media || !media.id) return getLibrary();
    const lib = getLibrary();
    const targetId = String(media.id);
    const exists = lib.favorites.some((f) => String(f.id) === targetId);
    if (exists) {
      lib.favorites = lib.favorites.filter((f) => String(f.id) !== targetId);
    } else {
      lib.favorites = [normalizeLibraryEntry(media), ...lib.favorites].slice(0, 200);
    }
    return saveLibrary(lib);
  }

  function removeFavorite(id) {
    if (!id) return getLibrary();
    const targetId = String(id);
    const lib = getLibrary();
    lib.favorites = lib.favorites.filter((f) => String(f.id) !== targetId);
    return saveLibrary(lib);
  }

  function toggleSaved(media) {
    if (!media || !media.id) return getLibrary();
    const lib = getLibrary();
    const targetId = String(media.id);
    const exists = lib.saved.some((s) => String(s.id) === targetId);
    if (exists) {
      lib.saved = lib.saved.filter((s) => String(s.id) !== targetId);
    } else {
      lib.saved = [normalizeLibraryEntry(media), ...lib.saved].slice(0, 200);
    }
    return saveLibrary(lib);
  }

  function removeSaved(id) {
    if (!id) return getLibrary();
    const targetId = String(id);
    const lib = getLibrary();
    lib.saved = lib.saved.filter((s) => String(s.id) !== targetId);
    return saveLibrary(lib);
  }

  function addSearchHistory(query) {
    const clean = String(query || "").trim();
    if (clean.length < 2) return getLibrary().searchHistory;
    const lib = getLibrary();
    lib.searchHistory = [
      clean,
      ...lib.searchHistory.filter((q) => q.toLowerCase() !== clean.toLowerCase()),
    ].slice(0, MAX_SEARCH_HISTORY);
    saveLibrary(lib);
    return lib.searchHistory;
  }

  function clearSearchHistory() {
    const lib = getLibrary();
    lib.searchHistory = [];
    saveLibrary(lib);
    return [];
  }

  function saveDownloadsList(downloads) {
    const lib = getLibrary();
    lib.downloads = Array.isArray(downloads) ? downloads : [];
    return saveLibrary(lib).downloads;
  }

  function saveSession(sessionObj) {
    if (!sessionObj) {
      clearSession();
      return;
    }
    const serialized = JSON.stringify(sessionObj);
    const canEncrypt =
      safeStorage &&
      typeof safeStorage.isEncryptionAvailable === "function" &&
      safeStorage.isEncryptionAvailable();
    const envelope = canEncrypt
      ? JSON.stringify({
          encrypted: true,
          data: safeStorage.encryptString(serialized).toString("base64"),
        })
      : JSON.stringify({
          encrypted: false,
          data: Buffer.from(serialized, "utf8").toString("base64"),
        });
    const tmp = `${sessionFile}.tmp`;
    fs.writeFileSync(tmp, envelope, { encoding: "utf8", mode: 0o600 });
    fs.renameSync(tmp, sessionFile);
  }

  function loadSession() {
    try {
      if (!fs.existsSync(sessionFile)) return null;
      const raw = JSON.parse(fs.readFileSync(sessionFile, "utf8"));
      if (!raw || !raw.data) return null;
      let jsonStr = "";
      if (raw.encrypted) {
        if (!safeStorage || !safeStorage.isEncryptionAvailable()) return null;
        jsonStr = safeStorage.decryptString(Buffer.from(raw.data, "base64"));
      } else {
        jsonStr = Buffer.from(raw.data, "base64").toString("utf8");
      }
      return JSON.parse(jsonStr);
    } catch {
      return null;
    }
  }

  function clearSession() {
    try {
      if (fs.existsSync(sessionFile)) fs.unlinkSync(sessionFile);
    } catch {
      // ignore
    }
  }

  function getCrashRecoverySnapshot() {
    const snap = readJson(recoveryFile, null);
    if (!snap || typeof snap !== "object" || !snap.updatedAtMs) return null;
    // Ignore stale snapshots older than 24 hours
    if (Date.now() - Number(snap.updatedAtMs || 0) > 24 * 60 * 60 * 1000) {
      clearCrashRecoverySnapshot();
      return null;
    }
    return snap;
  }

  function saveCrashRecoverySnapshot(snapshot) {
    if (!snapshot || typeof snapshot !== "object") return null;
    const isMidnightPlayback = snapshot.playback?.item && isMidnightContentItem(snapshot.playback.item);
    const sanitized = {
      cleanExit: Boolean(snapshot.cleanExit),
      route: String(snapshot.route || "home"),
      libraryTab: String(snapshot.libraryTab || "downloads"),
      liveTvSubTab: String(snapshot.liveTvSubTab || "channels"),
      playback:
        snapshot.playback && snapshot.playback.item && !isMidnightPlayback
          ? {
              item: {
                id: String(snapshot.playback.item.id || ""),
                title: String(snapshot.playback.item.title || snapshot.playback.item.name || ""),
                name: String(snapshot.playback.item.name || snapshot.playback.item.title || ""),
                type: String(snapshot.playback.item.type || "movie"),
                genre: String(snapshot.playback.item.genre || ""),
                posterUrl: String(snapshot.playback.item.posterUrl || ""),
                backdropUrl: String(snapshot.playback.item.backdropUrl || ""),
                logoUrl: String(snapshot.playback.item.logoUrl || ""),
                streamUrl: String(snapshot.playback.item.streamUrl || ""),
                backupStreamUrl: String(snapshot.playback.item.backupStreamUrl || ""),
                streamFormat: String(snapshot.playback.item.streamFormat || ""),
                isSeries: Boolean(snapshot.playback.item.isSeries),
                isLive: Boolean(snapshot.playback.isLive || snapshot.playback.item.isLive),
                isOffline: Boolean(snapshot.playback.isOffline || snapshot.playback.item.isOffline),
                clearKeys: snapshot.playback.item.clearKeys || null,
                playbackSources: Array.isArray(snapshot.playback.item.playbackSources)
                  ? snapshot.playback.item.playbackSources.slice(0, 6)
                  : [],
              },
              episode: snapshot.playback.episode
                ? {
                    id: String(snapshot.playback.episode.id || ""),
                    title: String(snapshot.playback.episode.title || ""),
                    seasonNumber: Number(snapshot.playback.episode.seasonNumber || 1),
                    episodeNumber: Number(snapshot.playback.episode.episodeNumber || 1),
                    streamUrl: String(snapshot.playback.episode.streamUrl || ""),
                  }
                : null,
              positionSec: Math.max(0, Math.floor(Number(snapshot.playback.positionSec || 0))),
              durationSec: Math.max(0, Math.floor(Number(snapshot.playback.durationSec || 0))),
              isLive: Boolean(snapshot.playback.isLive),
              isOffline: Boolean(snapshot.playback.isOffline),
            }
          : null,
      updatedAtMs: Date.now(),
    };
    atomicWriteJson(recoveryFile, sanitized);
    return sanitized;
  }

  function markCleanExit() {
    try {
      const current = readJson(recoveryFile, null);
      if (current && typeof current === "object") {
        atomicWriteJson(recoveryFile, {
          ...current,
          cleanExit: true,
          updatedAtMs: Date.now(),
        });
      }
    } catch {
      // ignore
    }
  }

  function clearCrashRecoverySnapshot() {
    try {
      if (fs.existsSync(recoveryFile)) fs.unlinkSync(recoveryFile);
    } catch {
      // ignore
    }
  }

  return {
    baseDir,
    defaultDownloadDir,
    getSettings,
    updateSettings,
    getSubscription,
    saveSubscription,
    clearSubscription,
    getLibrary,
    saveLibrary,
    recordWatchProgress,
    getHomeContinueWatching,
    removeContinueWatching,
    clearWatchHistory,
    toggleFavorite,
    removeFavorite,
    toggleSaved,
    removeSaved,
    addSearchHistory,
    clearSearchHistory,
    saveDownloadsList,
    saveSession,
    loadSession,
    clearSession,
    getCrashRecoverySnapshot,
    saveCrashRecoverySnapshot,
    markCleanExit,
    clearCrashRecoverySnapshot,
  };
}

module.exports = {
  DEFAULT_NOTIFICATION_PREFS,
  isMidnightContentItem,
  createSecureStore,
};
