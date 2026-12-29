const { contextBridge, ipcRenderer } = require("electron");

function subscribe(channel, callback) {
  if (typeof callback !== "function") return () => {};
  const listener = (_event, payload) => callback(payload);
  ipcRenderer.on(channel, listener);
  return () => ipcRenderer.removeListener(channel, listener);
}

contextBridge.exposeInMainWorld("neliDesktop", {
  // Identity & platform (adsEnabled: false, forceUpdateEnabled: false)
  getAppInfo: () => ipcRenderer.invoke("app:get-info"),
  openExternalUrl: (url) => ipcRenderer.invoke("app:open-external", url),

  // Native window & close dialog choices
  windowAction: (action) => ipcRenderer.invoke("window:action", action),
  resolveCloseAction: (choice) => ipcRenderer.invoke("window:close-choice", choice),
  onCloseRequested: (cb) => subscribe("window:close-requested", cb),

  // Catalog, Home, Content & Search (region-aware)
  syncCatalog: (force = false) => ipcRenderer.invoke("catalog:sync", { force }),
  getHomeShelves: () => ipcRenderer.invoke("catalog:home-shelves"),
  searchCatalog: (params) => ipcRenderer.invoke("catalog:search", params),
  getMediaDetails: (item) => ipcRenderer.invoke("catalog:details", item),

  // Library, Watch Progress (Midnight excluded from Continue Watching only), Favorites, Search History
  getLibrary: () => ipcRenderer.invoke("library:get"),
  recordWatchProgress: (payload) => ipcRenderer.invoke("library:record-progress", payload),
  removeContinueWatching: (id) => ipcRenderer.invoke("library:remove-continue", id),
  clearWatchHistory: () => ipcRenderer.invoke("library:clear-history"),
  toggleFavorite: (media) => ipcRenderer.invoke("library:toggle-favorite", media),
  addSearchHistory: (query) => ipcRenderer.invoke("library:add-search-history", query),
  clearSearchHistory: () => ipcRenderer.invoke("library:clear-search-history"),

  // Download Manager & Windows Folder Picker
  listDownloads: () => ipcRenderer.invoke("downloads:list"),
  startDownload: (media) => ipcRenderer.invoke("downloads:start", media),
  startBatchDownload: (mediaList) => ipcRenderer.invoke("downloads:start-batch", mediaList),
  pauseDownload: (id) => ipcRenderer.invoke("downloads:pause", id),
  resumeDownload: (id) => ipcRenderer.invoke("downloads:resume", id),
  retryDownload: (id) => ipcRenderer.invoke("downloads:retry", id),
  cancelDownload: (id) => ipcRenderer.invoke("downloads:cancel", id),
  pauseAllDownloads: () => ipcRenderer.invoke("downloads:pause-all"),
  resumeAllDownloads: () => ipcRenderer.invoke("downloads:resume-all"),
  retryAllDownloads: () => ipcRenderer.invoke("downloads:retry-all"),
  clearCompletedDownloads: () => ipcRenderer.invoke("downloads:clear-completed"),
  removeDownload: (id, deleteFile = true) =>
    ipcRenderer.invoke("downloads:remove", { id, deleteFile }),
  openDownloadedFile: (id) => ipcRenderer.invoke("downloads:open-file", id),
  showDownloadInFolder: (id) => ipcRenderer.invoke("downloads:show-in-folder", id),
  getDownloadPlayableUrl: (id) => ipcRenderer.invoke("downloads:playable-url", id),
  chooseDownloadFolder: () => ipcRenderer.invoke("settings:choose-download-folder"),
  onDownloadsUpdated: (cb) => subscribe("downloads:updated", cb),

  // Full Authentication for Windows PC: Google OAuth (PKCE) + Email Login + Email Registration + Password Reset
  getAuthSession: () => ipcRenderer.invoke("auth:get-session"),
  getAuthConfigStatus: () => ipcRenderer.invoke("auth:config-status"),
  registerWithEmail: (payload) => ipcRenderer.invoke("auth:register-email", payload),
  loginWithEmail: (payload) => ipcRenderer.invoke("auth:login-email", payload),
  sendPasswordReset: (payload) => ipcRenderer.invoke("auth:password-reset", payload),
  signInWithGoogle: () => ipcRenderer.invoke("auth:google-signin"),
  cancelGoogleSignIn: () => ipcRenderer.invoke("auth:google-cancel"),
  logout: () => ipcRenderer.invoke("auth:logout"),

  // Location & Regional Content Distribution (Windows Location Services + GeoIP + Manual)
  getRegion: () => ipcRenderer.invoke("location:get-region"),
  detectWindowsLocation: () => ipcRenderer.invoke("location:detect-windows"),
  setManualCountry: (countryCode) => ipcRenderer.invoke("location:set-manual", countryCode),
  getSupportedCountries: () => ipcRenderer.invoke("location:supported-countries"),

  // Payments & Subscriptions (reuses existing NeliPlay backend — strictly server-verified)
  getPaymentOptions: () => ipcRenderer.invoke("payment:options"),
  getSubscription: () => ipcRenderer.invoke("payment:get-subscription"),
  initiateTzPayment: (payload) => ipcRenderer.invoke("payment:initiate-tz", payload),
  verifyPaymentOrder: (orderId) => ipcRenderer.invoke("payment:verify-order", { orderId }),
  cancelPendingPayment: () => ipcRenderer.invoke("payment:cancel-pending"),
  syncSubscription: (phoneNumber = "") => ipcRenderer.invoke("payment:sync-subscription", { phoneNumber }),

  // Settings & Native Windows Notifications (all 8 categories + click routing)
  getSettings: () => ipcRenderer.invoke("settings:get"),
  updateSettings: (patch) => ipcRenderer.invoke("settings:update", patch),
  getNotificationCategories: () => ipcRenderer.invoke("notifications:categories"),
  getNotificationHistory: () => ipcRenderer.invoke("notifications:history"),
  sendTestNotification: () => ipcRenderer.invoke("notifications:test"),
  onNotificationAdded: (cb) => subscribe("notifications:added", cb),
  onNotificationNavigate: (cb) => subscribe("notifications:navigate", cb),

  // Header QR Code (Android Mobile App Install ONLY) & Independent Windows PC Auto-Updates
  getAndroidMobileQrInfo: (force = false) => ipcRenderer.invoke("release:android-qr", { force }),
  getUpdaterState: () => ipcRenderer.invoke("update:get-state"),
  checkWindowsUpdate: () => ipcRenderer.invoke("update:check-windows"),
  downloadWindowsUpdate: () => ipcRenderer.invoke("update:download-windows"),
  cancelWindowsUpdate: () => ipcRenderer.invoke("update:cancel-windows"),
  quitAndInstallWindowsUpdate: () => ipcRenderer.invoke("update:quit-and-install"),
  onWindowsUpdateProgress: (cb) => subscribe("update:windows-progress", cb),
  onUpdaterStateChanged: (cb) => subscribe("update:state-changed", cb),

  // Global Celebration Engine, Seasonal Branding, Super Thanks & Authorized Admin Studio
  getCelebrationState: () => ipcRenderer.invoke("celebration:get-state"),
  updateCelebrationPrefs: (patch) => ipcRenderer.invoke("celebration:update-prefs", patch),
  setCelebrationCountry: (countryCode, regionCode = "") =>
    ipcRenderer.invoke("celebration:set-country", { countryCode, regionCode }),
  resetCelebrationCountry: () => ipcRenderer.invoke("celebration:reset-country"),
  setCelebrationPreviewTheme: (themeId) =>
    ipcRenderer.invoke("celebration:set-preview-theme", { themeId }),
  restoreOriginalCelebration: () => ipcRenderer.invoke("celebration:restore-original"),
  dismissCelebrationWelcome: () => ipcRenderer.invoke("celebration:dismiss-welcome"),
  dismissSuperThanks: (milestoneId) =>
    ipcRenderer.invoke("celebration:dismiss-super-thanks", { milestoneId }),
  sendTestCelebrationNotification: () => ipcRenderer.invoke("celebration:send-test-notification"),
  getAdminCelebrationStudio: () => ipcRenderer.invoke("celebration:admin-get-studio"),
  adminToggleCelebrationEvent: (eventId, enabled) =>
    ipcRenderer.invoke("celebration:admin-toggle-event", { eventId, enabled }),
  adminAddCelebrationHoliday: (payload) =>
    ipcRenderer.invoke("celebration:admin-add-holiday", payload),
  adminUpsertCelebrationPromo: (payload) =>
    ipcRenderer.invoke("celebration:admin-upsert-promo", payload),
  adminTerminateCelebrationPromo: (promoId) =>
    ipcRenderer.invoke("celebration:admin-terminate-promo", { promoId }),
  adminSimulateCelebration: (payload) => ipcRenderer.invoke("celebration:admin-simulate", payload),
  adminStopCelebrationSimulation: () => ipcRenderer.invoke("celebration:admin-stop-simulation"),
  onCelebrationStateChanged: (cb) => subscribe("celebration:state-changed", cb),

  // GLOBAL LINK AI DRIVER Gateway & Neli AI Desktop (tokens stay strictly in main process)
  getGlobalLinkStatus: () => ipcRenderer.invoke("globallink:status"),
  getGlobalLinkHealth: () => ipcRenderer.invoke("globallink:health"),
  getGlobalLinkAuthMe: () => ipcRenderer.invoke("globallink:auth-me"),
  discoverGlobalLinkCapabilities: (forceRefresh = false) =>
    ipcRenderer.invoke("globallink:discover", { forceRefresh }),
  sendNeliAiCommand: (payload) => ipcRenderer.invoke("globallink:ai-command", payload),
  listNeliAiConversations: () => ipcRenderer.invoke("globallink:conversations-list"),
  createNeliAiConversation: (payload) => ipcRenderer.invoke("globallink:conversations-create", payload),
  getNeliAiConversation: (conversationId) =>
    ipcRenderer.invoke("globallink:conversations-get", conversationId),
  registerDesktopWithGlobalLink: () => ipcRenderer.invoke("globallink:device-register"),
  issueGlobalLinkPairingQr: () => ipcRenderer.invoke("globallink:device-pair-qr"),
  confirmGlobalLinkPairing: (payload) => ipcRenderer.invoke("globallink:device-pair-confirm", payload),
  unpairGlobalLinkDevice: (deviceId) => ipcRenderer.invoke("globallink:device-unpair", deviceId),
  searchMoviesViaGlobalLinkGateway: (payload) => ipcRenderer.invoke("globallink:search-movies", payload),
});
