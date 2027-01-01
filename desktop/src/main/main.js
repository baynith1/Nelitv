const fs = require("fs");
const path = require("path");
const { pathToFileURL } = require("url");
const { spawn } = require("child_process");
const {
  app,
  BrowserWindow,
  Menu,
  Tray,
  Notification,
  dialog,
  ipcMain,
  net,
  safeStorage,
  shell,
  nativeImage,
  screen,
} = require("electron");

const { APP_IDENTITY, loadTmdbConfig, resolveResourceFile } = require("./platformConfig");
const { createSecureStore } = require("./secureStore");
const { createAuthService } = require("./authService");
const { createLocationService } = require("./locationService");
const { createNotificationService } = require("./notificationService");
const { createPaymentService } = require("./paymentService");
const { createCatalogService } = require("./catalogService");
const { createFootballService } = require("./footballService");
const {
  createDownloadManager,
  resolveSafeChildPath,
  resolveSafeNestedPath,
} = require("./downloadManager");
const { createUpdateAndReleaseService } = require("./updateAndReleaseService");
const { createCelebrationService } = require("./celebrationService");

// Ensure single instance on Windows
const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
}

app.setAppUserModelId(APP_IDENTITY.appUserModelId || "com.nelitv.neliplay.desktop");

let mainWindow = null;
let tray = null;
let isQuitting = false;
let store = null;
let authService = null;
let locationService = null;
let notificationService = null;
let paymentService = null;
let catalogService = null;
let footballService = null;
let downloadManager = null;
let releaseService = null;
let celebrationService = null;

function resolveBrandIconPath() {
  const candidates = [
    path.join(__dirname, "..", "..", "build", "icon.ico"),
    path.join(__dirname, "..", "..", "assets", "neli_logo.png"),
    resolveResourceFile(
      path.join("app", "src", "main", "res", "drawable", "neli_logo.png"),
      path.join("assets", "neli_logo.png")
    ),
    resolveResourceFile(
      path.join("app", "src", "main", "res", "mipmap-xxxhdpi", "ic_launcher.png"),
      path.join("assets", "ic_launcher.png")
    ),
  ].filter(Boolean);
  return candidates.find((p) => fs.existsSync(p)) || undefined;
}

function resolveWordmarkPath() {
  const candidates = [
    path.join(__dirname, "..", "..", "assets", "neliplay_wordmark_logo.png"),
    resolveResourceFile(
      path.join("app", "src", "main", "res", "drawable-nodpi", "neliplay_wordmark_logo.png"),
      path.join("assets", "neliplay_wordmark_logo.png")
    ),
  ].filter(Boolean);
  return candidates.find((p) => fs.existsSync(p)) || "";
}

function resolveOfficialBrandLogoPath() {
  const candidates = [
    path.join(__dirname, "..", "..", "assets", "neliplay-logo.jpg"),
    resolveResourceFile(
      path.join("app", "src", "main", "res", "drawable", "neli_brand_logo_official.jpg"),
      path.join("assets", "neliplay-logo.jpg")
    ),
  ].filter(Boolean);
  return candidates.find((p) => fs.existsSync(p)) || "";
}

function isSafeHttpsUrl(rawUrl) {
  try {
    const parsed = new URL(String(rawUrl || ""));
    return parsed.protocol === "https:";
  } catch {
    return false;
  }
}

async function openExternalSafe(rawUrl) {
  if (!isSafeHttpsUrl(rawUrl)) {
    throw new Error("Only verified HTTPS links can be opened externally.");
  }
  await shell.openExternal(rawUrl);
  return { ok: true };
}

function restoreMainWindow() {
  if (!mainWindow || mainWindow.isDestroyed()) {
    createMainWindow();
    return;
  }
  if (!mainWindow.isVisible()) mainWindow.show();
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.focus();
}

function syncSystemTray(enabled) {
  if (!enabled) {
    if (tray) {
      tray.destroy();
      tray = null;
    }
    return;
  }
  if (tray) return;

  const iconPath = resolveBrandIconPath();
  const iconImg = iconPath ? nativeImage.createFromPath(iconPath) : nativeImage.createEmpty();
  tray = new Tray(iconImg);
  tray.setToolTip("NeliPlay — Your Home of Entertainment.");

  const contextMenu = Menu.buildFromTemplate([
    {
      label: "Restore NeliPlay",
      click: () => restoreMainWindow(),
    },
    { type: "separator" },
    {
      label: "Exit NeliPlay",
      click: () => {
        performCleanExit();
      },
    },
  ]);
  tray.setContextMenu(contextMenu);
  tray.on("double-click", () => restoreMainWindow());
}

function performCleanExit() {
  isQuitting = true;
  if (store) {
    store.markCleanExit();
  }
  if (downloadManager) {
    downloadManager.pauseAllActive();
  }
  if (tray) {
    tray.destroy();
    tray = null;
  }
  app.quit();
}

function getSafeRestoredBounds(savedBounds) {
  const fallback = { width: 1360, height: 840, x: undefined, y: undefined };
  if (!savedBounds || typeof savedBounds !== "object") return fallback;

  const width = Math.max(1024, Math.min(3840, Number(savedBounds.width || 1360)));
  const height = Math.max(660, Math.min(2160, Number(savedBounds.height || 840)));
  const x = typeof savedBounds.x === "number" ? savedBounds.x : undefined;
  const y = typeof savedBounds.y === "number" ? savedBounds.y : undefined;

  if (x === undefined || y === undefined) {
    return { width, height, x: undefined, y: undefined };
  }

  // Ensure restored window is actually visible on a connected display
  const visibleOnAnyDisplay = screen.getAllDisplays().some((d) => {
    const wa = d.workArea;
    return x >= wa.x - 100 && x < wa.x + wa.width - 80 && y >= wa.y - 40 && y < wa.y + wa.height - 80;
  });

  return visibleOnAnyDisplay ? { width, height, x, y } : { width, height, x: undefined, y: undefined };
}

function createMainWindow() {
  const settings = store.getSettings();
  const bounds = getSafeRestoredBounds(settings.windowBounds);
  const iconPath = resolveBrandIconPath();
  const windowIcon = iconPath ? nativeImage.createFromPath(iconPath) : undefined;

  mainWindow = new BrowserWindow({
    title: "NeliPlay",
    width: bounds.width,
    height: bounds.height,
    x: bounds.x,
    y: bounds.y,
    minWidth: 1024,
    minHeight: 640,
    backgroundColor: "#06080f",
    icon: windowIcon && !windowIcon.isEmpty() ? windowIcon : iconPath,
    show: false,
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
      allowRunningInsecureContent: false,
    },
  });

  Menu.setApplicationMenu(null);

  if (settings.windowBounds?.isMaximized) {
    mainWindow.maximize();
  }

  mainWindow.once("ready-to-show", () => {
    mainWindow.show();
  });

  // Persist window bounds on resize/move/maximize/unmaximize
  let boundsTimer = null;
  const scheduleBoundsSave = () => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    clearTimeout(boundsTimer);
    boundsTimer = setTimeout(() => {
      if (!mainWindow || mainWindow.isDestroyed()) return;
      const isMaximized = mainWindow.isMaximized();
      const normal = isMaximized ? mainWindow.getNormalBounds() : mainWindow.getBounds();
      store.updateSettings({
        windowBounds: {
          width: normal.width,
          height: normal.height,
          x: normal.x,
          y: normal.y,
          isMaximized,
        },
      });
    }, 300);
  };
  mainWindow.on("resize", scheduleBoundsSave);
  mainWindow.on("move", scheduleBoundsSave);
  mainWindow.on("maximize", scheduleBoundsSave);
  mainWindow.on("unmaximize", scheduleBoundsSave);

  // Intercept window Close (X) to present the required "What would you like to do?" dialog
  mainWindow.on("close", (event) => {
    if (isQuitting) return;
    event.preventDefault();
    const activeDownloads = downloadManager ? downloadManager.getActiveCount() : 0;
    if (mainWindow && !mainWindow.isDestroyed()) {
      mainWindow.webContents.send("window:close-requested", {
        activeDownloads,
        systemTrayEnabled: Boolean(store.getSettings().systemTrayEnabled),
      });
    }
  });

  // Block untrusted navigations and route external links safely
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (isSafeHttpsUrl(url)) {
      shell.openExternal(url).catch(() => {});
    }
    return { action: "deny" };
  });

  mainWindow.webContents.on("will-navigate", (event, targetUrl) => {
    const rendererRootHref = pathToFileURL(path.resolve(__dirname, "..", "renderer")).href;
    const allowedPrefix = rendererRootHref.endsWith("/") ? rendererRootHref : `${rendererRootHref}/`;
    const isAllowed =
      process.platform === "win32"
        ? String(targetUrl || "").toLowerCase().startsWith(allowedPrefix.toLowerCase())
        : String(targetUrl || "").startsWith(allowedPrefix);
    if (!isAllowed) {
      event.preventDefault();
      if (isSafeHttpsUrl(targetUrl)) {
        shell.openExternal(targetUrl).catch(() => {});
      }
    }
  });

  mainWindow.loadFile(path.join(__dirname, "..", "renderer", "index.html"));
}

function registerIpcHandlers() {
  ipcMain.handle("app:get-info", () => {
    const wordmarkPath = resolveWordmarkPath();
    let wordmarkDataUrl = "";
    if (wordmarkPath && fs.existsSync(wordmarkPath)) {
      try {
        wordmarkDataUrl = `data:image/png;base64,${fs.readFileSync(wordmarkPath).toString("base64")}`;
      } catch {
        wordmarkDataUrl = "";
      }
    }
    const brandLogoPath = resolveOfficialBrandLogoPath();
    let brandLogoDataUrl = "";
    if (brandLogoPath && fs.existsSync(brandLogoPath)) {
      try {
        brandLogoDataUrl = `data:image/jpeg;base64,${fs.readFileSync(brandLogoPath).toString("base64")}`;
      } catch {
        brandLogoDataUrl = "";
      }
    }
    const tmdbInfo = loadTmdbConfig();
    return {
      ...APP_IDENTITY,
      osPlatform: process.platform,
      arch: process.arch,
      electronVersion: process.versions.electron,
      isPackaged: app.isPackaged,
      tmdbConfigured: Boolean(tmdbInfo.isConfigured),
      tmdbMode: tmdbInfo.mode,
      notificationsSupported: notificationService ? notificationService.isSupported() : false,
      wordmarkDataUrl,
      brandLogoDataUrl,
    };
  });

  ipcMain.handle("app:network-status", async () => {
    const basicOnline = typeof net?.isOnline === "function" ? net.isOnline() : true;
    if (!basicOnline) {
      return { online: false, checkedAt: Date.now() };
    }
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 3500);
    try {
      const res = await fetch(APP_IDENTITY.cdnCatalogUrl, {
        method: "HEAD",
        signal: controller.signal,
      });
      return { online: res.ok || res.status < 500, checkedAt: Date.now() };
    } catch {
      return { online: false, checkedAt: Date.now() };
    } finally {
      clearTimeout(timer);
    }
  });

  ipcMain.handle("app:open-external", (_e, url) => openExternalSafe(url));

  // Session & Crash Recovery (restores user to active playback/route after an unexpected shutdown)
  ipcMain.handle("recovery:get-snapshot", () => store.getCrashRecoverySnapshot());
  ipcMain.handle("recovery:save-snapshot", (_e, snapshot) =>
    store.saveCrashRecoverySnapshot(snapshot)
  );
  ipcMain.handle("recovery:clear-snapshot", () => {
    store.clearCrashRecoverySnapshot();
    return { ok: true };
  });

  ipcMain.handle("window:action", (_e, action) => {
    if (!mainWindow || mainWindow.isDestroyed()) return { ok: false };
    if (action === "minimize") {
      if (store.getSettings().systemTrayEnabled) {
        syncSystemTray(true);
        mainWindow.hide();
      } else {
        mainWindow.minimize();
      }
    } else if (action === "maximize") {
      if (mainWindow.isMaximized()) mainWindow.unmaximize();
      else mainWindow.maximize();
    } else if (action === "fullscreen") {
      mainWindow.setFullScreen(!mainWindow.isFullScreen());
    } else if (action === "exit-fullscreen") {
      if (mainWindow.isFullScreen()) mainWindow.setFullScreen(false);
    }
    return { ok: true, isFullScreen: mainWindow.isFullScreen() };
  });

  ipcMain.handle("window:close-choice", (_e, choice) => {
    if (choice === "minimize") {
      if (store.getSettings().systemTrayEnabled) {
        syncSystemTray(true);
        if (mainWindow && !mainWindow.isDestroyed()) mainWindow.hide();
      } else if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.minimize();
      }
      return { ok: true };
    }
    if (choice === "exit") {
      performCleanExit();
      return { ok: true };
    }
    return { ok: true };
  });

  // Catalog & Search (region-aware + instant startup cache)
  ipcMain.handle("catalog:instant-cache", () => {
    const snap = catalogService.getInstantCachedSnapshot();
    const shelves = catalogService.buildHomeShelves(snap.catalog, snap.channels);
    return {
      catalog: snap.catalog,
      channels: snap.channels,
      region: snap.region,
      shelves,
      fromCache: true,
    };
  });

  ipcMain.handle("catalog:sync", async (_e, { force } = {}) => {
    const result = await catalogService.syncAll({ force: Boolean(force) });
    const shelves = catalogService.buildHomeShelves(result.catalog, result.channels);
    return {
      catalog: result.catalog,
      channels: result.channels,
      region: result.region,
      shelves,
      syncedRemote: result.syncedRemote,
    };
  });

  ipcMain.handle("catalog:home-shelves", async () => {
    const snap = catalogService.getInstantCachedSnapshot();
    return catalogService.buildHomeShelves(snap.catalog, snap.channels);
  });

  ipcMain.handle("catalog:search", (_e, params) => catalogService.searchCatalog(params || {}));
  ipcMain.handle("catalog:details", (_e, item) => catalogService.fetchMediaDetails(item));

  // Live Football Scores, Standings, Match Analytics & Search (Real ESPN API)
  ipcMain.handle("football:scoreboard", (_e, params) => footballService.getScoreboard(params || {}));
  ipcMain.handle("football:standings", (_e, params) => footballService.getLeagueStandings(params || {}));
  ipcMain.handle("football:analytics", (_e, params) => footballService.getMatchAnalytics(params || {}));
  ipcMain.handle("football:search", (_e, params) => footballService.searchFootball(params || {}));

  // Library (Midnight strictly excluded from Continue Watching ONLY; Watch History preserved)
  ipcMain.handle("library:get", () => store.getLibrary());
  ipcMain.handle("library:record-progress", (_e, payload) => store.recordWatchProgress(payload));
  ipcMain.handle("library:remove-continue", (_e, id) => store.removeContinueWatching(id));
  ipcMain.handle("library:clear-history", () => store.clearWatchHistory());
  ipcMain.handle("library:toggle-favorite", (_e, media) => store.toggleFavorite(media));
  ipcMain.handle("library:remove-favorite", (_e, id) => store.removeFavorite(id));
  ipcMain.handle("library:toggle-saved", (_e, media) => store.toggleSaved(media));
  ipcMain.handle("library:remove-saved", (_e, id) => store.removeSaved(id));
  ipcMain.handle("library:add-search-history", (_e, query) => store.addSearchHistory(query));
  ipcMain.handle("library:clear-search-history", () => store.clearSearchHistory());

  // Downloads & Private Offline Storage
  ipcMain.handle("downloads:list", () => downloadManager.listDownloads());
  ipcMain.handle("downloads:start", (_e, media) => downloadManager.startDownload(media));
  ipcMain.handle("downloads:start-batch", (_e, mediaList) => downloadManager.startBatchDownload(mediaList));
  ipcMain.handle("downloads:pause", (_e, id) => downloadManager.pauseDownload(id));
  ipcMain.handle("downloads:resume", (_e, id) => downloadManager.resumeDownload(id));
  ipcMain.handle("downloads:retry", (_e, id) => downloadManager.retryDownload(id));
  ipcMain.handle("downloads:cancel", (_e, id) => downloadManager.cancelDownload(id));
  ipcMain.handle("downloads:pause-all", () => downloadManager.pauseAllActive());
  ipcMain.handle("downloads:resume-all", () => downloadManager.resumeAllPaused());
  ipcMain.handle("downloads:retry-all", () => downloadManager.retryAllFailed());
  ipcMain.handle("downloads:clear-completed", () => downloadManager.clearCompleted());
  ipcMain.handle("downloads:remove", (_e, { id, deleteFile } = {}) =>
    downloadManager.removeDownload(id, deleteFile !== false)
  );
  ipcMain.handle("downloads:open-file", async (_e, id) => {
    const item = downloadManager.listDownloads().find((d) => d.id === id);
    if (!item || !item.filePath || !item.folderPath) {
      return { ok: false, error: "Downloaded file not found." };
    }
    const safePath = item.bundleDir
      ? resolveSafeNestedPath(item.folderPath, item.filePath)
      : resolveSafeChildPath(item.folderPath, path.basename(item.filePath));
    if (!fs.existsSync(safePath)) {
      return { ok: false, error: "The file no longer exists on disk." };
    }
    const err = await shell.openPath(safePath);
    return err ? { ok: false, error: err } : { ok: true };
  });
  ipcMain.handle("downloads:show-in-folder", (_e, id) => {
    const item = downloadManager.listDownloads().find((d) => d.id === id);
    if (!item || !item.filePath || !item.folderPath) {
      return { ok: false, error: "Downloaded file not found." };
    }
    const safePath = item.bundleDir
      ? resolveSafeNestedPath(item.folderPath, item.filePath)
      : resolveSafeChildPath(item.folderPath, path.basename(item.filePath));
    if (fs.existsSync(safePath)) {
      shell.showItemInFolder(safePath);
      return { ok: true };
    }
    return { ok: false, error: "The file no longer exists on disk." };
  });
  ipcMain.handle("downloads:playable-url", (_e, id) => {
    const item = downloadManager.listDownloads().find((d) => d.id === id);
    if (!item || !item.filePath || !item.folderPath) {
      return { ok: false, error: "Downloaded file not found." };
    }
    try {
      const safePath = item.bundleDir
        ? resolveSafeNestedPath(item.folderPath, item.filePath)
        : resolveSafeChildPath(item.folderPath, path.basename(item.filePath));
      if (!fs.existsSync(safePath)) {
        return { ok: false, error: "The downloaded file no longer exists in private storage." };
      }
      return {
        ok: true,
        fileUrl: pathToFileURL(safePath).href,
        streamFormat: item.isHls ? "hls" : "mp4",
      };
    } catch (err) {
      return { ok: false, error: err?.message || "Invalid downloaded file path." };
    }
  });

  ipcMain.handle("settings:choose-download-folder", async () => {
    const current = store.getSettings().downloadFolder;
    const res = await dialog.showOpenDialog(mainWindow, {
      title: "Select NeliPlay Download Folder",
      defaultPath: current,
      properties: ["openDirectory", "createDirectory"],
    });
    if (res.canceled || !res.filePaths || res.filePaths.length === 0) {
      return { cancelled: true, downloadFolder: current };
    }
    const selected = res.filePaths[0];
    fs.mkdirSync(selected, { recursive: true });
    const next = store.updateSettings({ downloadFolder: selected });
    return { cancelled: false, downloadFolder: next.downloadFolder, settings: next };
  });

  // Full Authentication for Windows PC (Google OAuth PKCE + Email Login + Email Registration + Password Reset)
  ipcMain.handle("auth:get-session", () => authService.getRestoredSession());
  ipcMain.handle("auth:config-status", () => authService.getAuthConfigurationStatus());
  ipcMain.handle("auth:register-email", async (_e, payload) => {
    const res = await authService.registerWithEmail(payload || {});
    if (res.ok && res.user) {
      notificationService.notify({
        kind: "account",
        dedupeKey: `account_register_${res.user.uid}`,
        title: "Welcome to NeliPlay",
        body: `Account created for ${res.user.displayName}. Your NeliPlay profile is ready.`,
        targetRoute: "me",
      });
      paymentService.syncSubscriptionFromBackend({ user: res.user }).catch(() => {});
    }
    return res;
  });
  ipcMain.handle("auth:login-email", async (_e, payload) => {
    const res = await authService.loginWithEmail(payload || {});
    if (res.ok && res.user) {
      notificationService.notify({
        kind: "account",
        dedupeKey: `account_login_${res.user.uid}`,
        title: "Signed In to NeliPlay",
        body: `Welcome back, ${res.user.displayName}. Your account is synced on this PC.`,
        targetRoute: "me",
      });
      paymentService.syncSubscriptionFromBackend({ user: res.user }).catch(() => {});
    }
    return res;
  });
  ipcMain.handle("auth:password-reset", (_e, payload) =>
    authService.sendPasswordReset(payload || {})
  );
  ipcMain.handle("auth:google-signin", async () => {
    const res = await authService.signInWithGoogle();
    if (res.ok && res.user) {
      notificationService.notify({
        kind: "account",
        dedupeKey: `account_signin_${res.user.uid}`,
        title: "Signed In with Google",
        body: `Welcome back, ${res.user.displayName}. Your NeliPlay account is synced.`,
        targetRoute: "me",
      });
      // Sync verified subscription status in background after sign-in
      paymentService.syncSubscriptionFromBackend({ user: res.user }).catch(() => {});
    }
    return res;
  });
  ipcMain.handle("auth:google-cancel", () => {
    authService.cancelGoogleSignIn();
    return { ok: true };
  });
  ipcMain.handle("auth:logout", async () => {
    const res = await authService.logout();
    notificationService.notify({
      kind: "account",
      dedupeKey: `account_signout_${Date.now()}`,
      title: "Signed Out",
      body: "You have signed out of your NeliPlay account on this PC.",
      targetRoute: "me",
    });
    return res;
  });

  // Location & Regional Content Distribution
  ipcMain.handle("location:get-region", () => locationService.resolveRegion({ forceRefresh: false }));
  ipcMain.handle("location:detect-windows", async () => {
    // User explicitly requested Windows Location Services on demand
    store.updateSettings({ locationMode: "auto", manualCountryCode: "", windowsLocationConsent: true });
    const region = await locationService.resolveRegion({
      forceRefresh: true,
      requestWindowsLocation: true,
    });
    if (region.permissionDenied) {
      store.updateSettings({ windowsLocationConsent: false });
    }
    return region;
  });
  ipcMain.handle("location:set-manual", (_e, countryCode) =>
    locationService.setManualCountry(countryCode)
  );
  ipcMain.handle("location:supported-countries", () => locationService.SUPPORTED_COUNTRIES);

  // Payments & Subscriptions (reuses existing NeliPlay backend)
  ipcMain.handle("payment:options", () => paymentService.getAvailablePaymentOptions());
  ipcMain.handle("payment:get-subscription", () => paymentService.getCurrentSubscription());
  ipcMain.handle("payment:initiate-tz", (_e, payload) =>
    paymentService.initiateTanzaniaMobilePayment(payload || {})
  );
  ipcMain.handle("payment:verify-order", async (_e, { orderId } = {}) => {
    const user = await authService.getRestoredSession().catch(() => null);
    return paymentService.verifyOrderPaymentStatus({ orderId, user });
  });
  ipcMain.handle("payment:cancel-pending", () => paymentService.cancelPendingOrder());
  ipcMain.handle("payment:sync-subscription", async (_e, { phoneNumber } = {}) => {
    const user = await authService.getRestoredSession().catch(() => null);
    return paymentService.syncSubscriptionFromBackend({ user, phoneNumber });
  });

  // Settings & Notifications
  ipcMain.handle("settings:get", () => store.getSettings());
  ipcMain.handle("settings:update", (_e, patch) => {
    const updated = store.updateSettings(patch || {});
    syncSystemTray(Boolean(updated.systemTrayEnabled));
    return updated;
  });
  ipcMain.handle("notifications:categories", () => notificationService.NOTIFICATION_CATEGORIES);
  ipcMain.handle("notifications:history", () => notificationService.getHistory());
  ipcMain.handle("notifications:test", () =>
    notificationService.notify({
      kind: "account",
      dedupeKey: `test_${Date.now()}`,
      title: "Windows Notifications Active",
      body: "Click this notification anytime to restore NeliPlay and open Me & Settings.",
      targetRoute: "me",
    })
  );

  // Header QR Code (Android Mobile App Install ONLY) & Independent Windows Auto-Updates
  ipcMain.handle("release:android-qr", (_e, { force } = {}) =>
    releaseService.getAndroidMobileQrInfo({ force: Boolean(force) })
  );
  ipcMain.handle("update:get-state", () => releaseService.getUpdaterState());
  ipcMain.handle("update:check-windows", () =>
    releaseService.checkForWindowsUpdate({ notifyIfAvailable: false })
  );
  ipcMain.handle("update:download-windows", async () => {
    const res = await releaseService.downloadApprovedWindowsUpdate((progress) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send("update:windows-progress", progress);
      }
    });
    if (!res.ok) return res;

    // If direct NSIS installer fallback was downloaded on Windows, launch installer cleanly on user approval
    if (res.mode === "nsis_installer" && process.platform === "win32" && res.installerPath) {
      try {
        const child = spawn(res.installerPath, [], {
          detached: true,
          stdio: "ignore",
        });
        child.unref();
        setTimeout(() => performCleanExit(), 400);
        return { ok: true, mode: "nsis_installer", launchingInstaller: true, version: res.version };
      } catch (err) {
        return { ok: false, error: `Downloaded update but failed to launch installer: ${err.message}` };
      }
    }
    return res;
  });
  ipcMain.handle("update:cancel-windows", () => releaseService.cancelWindowsUpdateDownload());
  ipcMain.handle("update:quit-and-install", () => {
    isQuitting = true;
    return releaseService.quitAndInstallElectronUpdate();
  });

  // Global Celebration Engine, Seasonal Branding, Free Celebration Access & Admin Simulator
  ipcMain.handle("celebration:get-state", async () => {
    const user = await authService.getRestoredSession().catch(() => null);
    celebrationService.setUser(user);
    return celebrationService.getState();
  });
  ipcMain.handle("celebration:update-prefs", (_e, patch) =>
    celebrationService.updatePreferences(patch || {})
  );
  ipcMain.handle("celebration:set-country", (_e, { countryCode, regionCode } = {}) =>
    celebrationService.setManualCountry(countryCode, regionCode)
  );
  ipcMain.handle("celebration:reset-country", () => celebrationService.resetManualCountry());
  ipcMain.handle("celebration:set-preview-theme", (_e, { themeId } = {}) =>
    celebrationService.setPreviewTheme(themeId)
  );
  ipcMain.handle("celebration:restore-original", () =>
    celebrationService.restoreOriginalBrandAndTheme()
  );
  ipcMain.handle("celebration:dismiss-welcome", () => celebrationService.dismissWelcomePopup());
  ipcMain.handle("celebration:dismiss-super-thanks", (_e, { milestoneId } = {}) =>
    celebrationService.dismissSuperThanks(milestoneId)
  );
  ipcMain.handle("celebration:send-test-notification", () =>
    celebrationService.sendTestCelebrationNotification()
  );
  ipcMain.handle("celebration:admin-get-studio", async () => {
    const user = await authService.getRestoredSession().catch(() => null);
    celebrationService.setUser(user);
    return celebrationService.getAdminStudioData();
  });
  ipcMain.handle("celebration:admin-toggle-event", (_e, { eventId, enabled } = {}) =>
    celebrationService.adminToggleEvent(eventId, enabled)
  );
  ipcMain.handle("celebration:admin-add-holiday", (_e, payload) =>
    celebrationService.adminAddCustomHoliday(payload || {})
  );
  ipcMain.handle("celebration:admin-upsert-promo", (_e, payload) =>
    celebrationService.adminUpsertPromotion(payload || {})
  );
  ipcMain.handle("celebration:admin-terminate-promo", (_e, { promoId } = {}) =>
    celebrationService.adminTerminatePromotion(promoId)
  );
  ipcMain.handle("celebration:admin-simulate", (_e, payload) =>
    celebrationService.adminStartSimulation(payload || {})
  );
  ipcMain.handle("celebration:admin-stop-simulation", () =>
    celebrationService.adminStopSimulation()
  );
}

app.on("second-instance", () => {
  restoreMainWindow();
});

app.whenReady().then(() => {
  // Explicitly guarantee NeliPlay does NOT auto-start on Windows boot
  if (process.platform === "win32") {
    try {
      app.setLoginItemSettings({ openAtLogin: false });
    } catch {
      // ignore
    }
  }

  store = createSecureStore({
    userDataDir: app.getPath("userData"),
    safeStorage,
  });

  notificationService = createNotificationService({
    store,
    NotificationCtor: Notification,
    resolveIcon: () => {
      const iconPath = resolveBrandIconPath();
      return iconPath ? nativeImage.createFromPath(iconPath) : undefined;
    },
    onRendererPush: (record) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send("notifications:added", record);
      }
    },
    onNotificationClick: ({ route, tab, action, record }) => {
      restoreMainWindow();
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send("notifications:navigate", {
          route,
          tab,
          action,
          record,
        });
      }
    },
  });

  locationService = createLocationService({ store });

  authService = createAuthService({
    store,
    openExternalUrl: openExternalSafe,
  });

  paymentService = createPaymentService({
    store,
    locationService,
    onNotify: (payload) => notificationService.notify(payload),
  });

  footballService = createFootballService();

  catalogService = createCatalogService({
    store,
    locationService,
    onAnnouncement: ({ id, message }) => {
      notificationService.notify({
        kind: "new_content",
        dedupeKey: `announcement_${id}`,
        title: "New on NeliPlay",
        body: message,
        targetRoute: "home",
      });
    },
  });

  // Hydrate instant disk cache before opening window so Home renders populated immediately
  catalogService.getInstantCachedSnapshot();

  downloadManager = createDownloadManager({
    store,
    onProgressUpdate: (items) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send("downloads:updated", items);
      }
    },
    onNotify: (payload) =>
      notificationService.notify({
        ...payload,
        targetRoute: "library",
        targetTab: "downloads",
      }),
  });
  downloadManager.loadPersisted();

  releaseService = createUpdateAndReleaseService({
    isPackaged: app.isPackaged,
    arch: process.arch || "x64",
    tempDir: path.join(app.getPath("temp"), "neliplay-updates"),
    onNotify: (payload) => notificationService.notify(payload),
    onUpdateStateChanged: (nextState) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send("update:state-changed", nextState);
      }
    },
  });
  releaseService.initNativeElectronUpdater();

  celebrationService = createCelebrationService({
    userDataDir: app.getPath("userData"),
    locationService,
    catalogService,
    notificationService,
    onStateChanged: (nextCelebrationState) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send("celebration:state-changed", nextCelebrationState);
      }
    },
  });

  registerIpcHandlers();
  createMainWindow();
  syncSystemTray(Boolean(store.getSettings().systemTrayEnabled));

  // Startup Preloading & Background Sync: begins immediately during app initialization without blocking UI
  catalogService
    .syncAll({ force: false })
    .then((result) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        const shelves = catalogService.buildHomeShelves(result.catalog, result.channels);
        mainWindow.webContents.send("catalog:updated", {
          catalog: result.catalog,
          channels: result.channels,
          region: result.region,
          shelves,
          syncedRemote: result.syncedRemote,
        });
      }
    })
    .catch(() => {});

  // Non-blocking startup tasks: resolve region, sync celebration server time, subscription & Windows updates
  locationService
    .resolveRegion({ forceRefresh: false })
    .then(() => celebrationService.evaluateNow({ notifyIfDue: false }))
    .catch(() => {});

  celebrationService
    .syncTrustedServerTime()
    .then(() => celebrationService.recordLaunchSession())
    .catch(() => celebrationService.recordLaunchSession());

  // Re-evaluate holiday start/end & promotion expiration every 60s for automatic live restoration
  setInterval(() => {
    try {
      celebrationService.evaluateNow({ notifyIfDue: true });
    } catch {
      // ignore
    }
  }, 60_000);

  setTimeout(async () => {
    try {
      const user = await authService.getRestoredSession().catch(() => null);
      celebrationService.setUser(user);
      if (user) {
        await paymentService.syncSubscriptionFromBackend({ user }).catch(() => {});
      }
      paymentService.checkSubscriptionExpiryReminder();
    } catch {
      // ignore
    }
  }, 5000);

  setTimeout(() => {
    releaseService.checkForWindowsUpdate({ notifyIfAvailable: true }).catch(() => {});
  }, 8000);
});

app.on("before-quit", () => {
  if (store && isQuitting) {
    store.markCleanExit();
  }
});

app.on("window-all-closed", () => {
  if (!store?.getSettings()?.systemTrayEnabled || isQuitting) {
    app.quit();
  }
});

app.on("activate", () => {
  if (BrowserWindow.getAllWindows().length === 0) {
    createMainWindow();
  }
});
