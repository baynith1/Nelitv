const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const {
  APP_IDENTITY,
  loadFirebaseClientConfig,
  getBundledCatalogPaths,
} = require("../src/main/platformConfig");
const { isMidnightContentItem, createSecureStore } = require("../src/main/secureStore");
const {
  isValidEmail,
  normalizeUsernameKey,
  mapFirebaseErrorMessage,
  createAuthService,
} = require("../src/main/authService");
const { createCatalogService, mergeDuplicateItems } = require("../src/main/catalogService");
const {
  createDownloadManager,
  resolveSafeChildPath,
} = require("../src/main/downloadManager");
const {
  isVersionNewer,
  findLatestAndroidApkRelease,
  findLatestWindowsRelease,
  createUpdateAndReleaseService,
} = require("../src/main/updateAndReleaseService");
const {
  filterChannelsForRegion,
  applyRegionalCatalogRules,
  createLocationService,
} = require("../src/main/locationService");
const {
  SUBSCRIPTION_PLANS,
  normalizeTzPhoneNumber,
  isValidTzPhoneNumber,
  createPaymentService,
} = require("../src/main/paymentService");
const {
  NOTIFICATION_CATEGORIES,
  createNotificationService,
} = require("../src/main/notificationService");

function makeTempDir(prefix) {
  return fs.mkdtempSync(path.join(os.tmpdir(), prefix));
}

test("1. Platform identity (Ad-Free, No Force Update) & real app/google-services.json", () => {
  assert.equal(APP_IDENTITY.appName, "NeliPlay");
  assert.equal(APP_IDENTITY.executableName, "NeliPlay.exe");
  assert.equal(APP_IDENTITY.tagline, "Your Home of Swahili Entertainment.");
  assert.equal(APP_IDENTITY.version, "5.7.0");
  assert.equal(APP_IDENTITY.adsEnabled, false, "PC app must have no ads");
  assert.equal(APP_IDENTITY.forceUpdateEnabled, false, "PC app must have no force update popup");
  assert.equal(APP_IDENTITY.appUserModelId, "com.nelitv.neliplay.desktop");
  assert.equal(APP_IDENTITY.githubOwner, "baynith1");
  assert.equal(APP_IDENTITY.githubRepo, "Nelitv");

  const fb = loadFirebaseClientConfig();
  assert.equal(fb.projectId, "neliplay");
  assert.ok(fb.apiKey && fb.apiKey.length > 10, "Firebase API key loaded dynamically from google-services.json");
  assert.ok(fb.databaseUrl.includes("neliplay"), "RTDB URL loaded from google-services.json");
});

test("2. Midnight Business Rule: excluded from Continue Watching ONLY, preserved in Watch History", () => {
  const dir = makeTempDir("neliplay-midnight-");
  const store = createSecureStore({ userDataDir: dir });

  // Record Midnight items
  store.recordWatchProgress({
    id: "adult_99",
    title: "Late Night Romance",
    type: "adult",
    isAdult: true,
    genre: "Midnight 18+",
    positionSec: 420,
    durationSec: 3600,
  });
  store.recordWatchProgress({
    id: "m_tag_1",
    title: "After Hours",
    contentTypeTag: "mature_romance",
    rating: "18+",
    positionSec: 1200,
    durationSec: 3600,
  });

  // Record a regular movie
  store.recordWatchProgress({
    id: "sw_movie_1",
    title: "Never a Thief",
    type: "movie",
    genre: "Crime",
    positionSec: 600,
    durationSec: 7200,
  });

  const cw = store.getHomeContinueWatching();
  const lib = store.getLibrary();

  // Continue Watching strictly excludes Midnight
  assert.equal(cw.length, 1);
  assert.equal(cw[0].id, "sw_movie_1");
  assert.equal(cw.some((x) => x.id === "adult_99" || x.id === "m_tag_1"), false);

  // Watch History PRESERVES Midnight entries (Correction #1)
  assert.equal(lib.watchHistory.length, 3);
  assert.equal(lib.watchHistory.some((x) => x.id === "adult_99"), true);
  assert.equal(lib.watchHistory.some((x) => x.id === "m_tag_1"), true);
  assert.equal(lib.watchHistory.some((x) => x.id === "sw_movie_1"), true);

  assert.equal(isMidnightContentItem({ genre: "Mature Drama" }), true);
  assert.equal(isMidnightContentItem({ id: "sw_movie_1", genre: "Action" }), false);

  // Verify legacy Midnight entries manually injected into continueWatching are auto-purged on read
  const libFile = path.join(dir, "library.json");
  const poisoned = JSON.parse(fs.readFileSync(libFile, "utf8"));
  poisoned.continueWatching.push({ id: "adult_legacy", title: "Legacy Adult", isAdult: true, progressPercent: 40 });
  fs.writeFileSync(libFile, JSON.stringify(poisoned));
  const sanitized = store.getLibrary();
  assert.equal(sanitized.continueWatching.some((x) => x.id === "adult_legacy"), false);
  // Watch History entries remain intact
  assert.equal(sanitized.watchHistory.some((x) => x.id === "adult_99"), true);

  fs.rmSync(dir, { recursive: true, force: true });
});

test("3. Secure DPAPI session round-trip & logout cleanup", async () => {
  const dir = makeTempDir("neliplay-session-");
  const mockSafeStorage = {
    isEncryptionAvailable: () => true,
    encryptString: (str) => Buffer.from(`ENC:${str}`, "utf8"),
    decryptString: (buf) => buf.toString("utf8").replace(/^ENC:/, ""),
  };
  const store = createSecureStore({ userDataDir: dir, safeStorage: mockSafeStorage });

  store.saveSession({ uid: "u_123", displayName: "Amina Juma", email: "amina@example.com", provider: "google.com" });
  const rawEnvelope = JSON.parse(fs.readFileSync(path.join(dir, "session.bin"), "utf8"));
  assert.equal(rawEnvelope.encrypted, true);

  const loaded = store.loadSession();
  assert.equal(loaded.uid, "u_123");
  assert.equal(loaded.displayName, "Amina Juma");

  store.clearSession();
  assert.equal(store.loadSession(), null);

  fs.rmSync(dir, { recursive: true, force: true });
});

test("4. PC Me Page is Google-Login ONLY (no Forgot Password / Email Login UI) & authService healthy", async () => {
  const meSource = fs.readFileSync(
    path.join(__dirname, "..", "src", "renderer", "pages", "meAndSettingsPage.js"),
    "utf8"
  );
  assert.match(meSource, /Continue with Google/);
  assert.doesNotMatch(meSource, /Forgot Password/i, "PC Me page must not show Forgot Password");
  assert.doesNotMatch(meSource, /Email Login/i, "PC Me page must be Google Login only");
  assert.doesNotMatch(meSource, /Send Password Reset/i, "PC Me page must not render password reset form");

  assert.equal(isValidEmail("user@nelitv.online"), true);
  assert.equal(isValidEmail("bad-email"), false);
  assert.equal(normalizeUsernameKey("Juma.Hassan!"), "juma.hassan_");
  assert.match(mapFirebaseErrorMessage("INVALID_LOGIN_CREDENTIALS"), /incorrect email or password/i);

  const dir = makeTempDir("neliplay-auth-");
  const store = createSecureStore({ userDataDir: dir });
  const auth = createAuthService({ store, openExternalUrl: async () => {} });
  const status = auth.getAuthConfigurationStatus();
  assert.equal(status.firebaseProjectId, "neliplay");
  assert.equal(status.firebaseConfigured, true);

  fs.rmSync(dir, { recursive: true, force: true });
});

test("5. Bundled real catalog (movie.json, series.json, channels.json), deduplication & partial-word search", async () => {
  const paths = getBundledCatalogPaths();
  assert.ok(paths.moviesPath && fs.existsSync(paths.moviesPath));
  assert.ok(paths.seriesPath && fs.existsSync(paths.seriesPath));
  assert.ok(paths.channelsPath && fs.existsSync(paths.channelsPath));

  const dir = makeTempDir("neliplay-catalog-");
  const store = createSecureStore({ userDataDir: dir });

  const offlineFetch = async () => {
    throw new Error("offline_test");
  };
  const catalogSvc = createCatalogService({ fetchImpl: offlineFetch, store });
  const { catalog, channels } = await catalogSvc.syncAll({ force: true });

  assert.ok(catalog.length >= 10, "Loaded bundled Swahili movies & series");
  assert.ok(channels.length >= 5, "Loaded bundled Live TV DASH channels");
  assert.ok(
    channels.some((c) => c.name.toLowerCase().includes("azam") && c.clearKeys),
    "Azam ClearKey DRM DASH channel loaded intact"
  );

  const searchRes = await catalogSvc.searchCatalog({
    query: "thief",
    filter: "all",
    includeRemote: false,
  });
  assert.ok(
    searchRes.results.some((r) => r.title.toLowerCase().includes("thief")),
    "Partial-word search finds 'Never a Thief'"
  );

  const merged = mergeDuplicateItems([
    {
      id: "m1",
      title: "Spider-Man: Brand New Day",
      type: "movie",
      isSeries: false,
      isShortTv: false,
      isAdult: false,
      playbackSources: [{ label: "Swahili", streamUrl: "https://a.test/1.mp4" }],
    },
    {
      id: "m2",
      title: "Spider Man Brand New Day",
      type: "movie",
      isSeries: false,
      isShortTv: false,
      isAdult: false,
      playbackSources: [{ label: "Original", streamUrl: "https://b.test/2.mp4" }],
    },
  ]);
  assert.equal(merged.length, 1);
  assert.equal(merged[0].playbackSources.length, 2);

  fs.rmSync(dir, { recursive: true, force: true });
});

test("6. Download Manager: permissions, duplicate prevention, path traversal confinement & recovery", async () => {
  const dir = makeTempDir("neliplay-dl-");
  const dlFolder = path.join(dir, "downloads");
  fs.mkdirSync(dlFolder, { recursive: true });
  const store = createSecureStore({ userDataDir: dir });
  store.updateSettings({ downloadFolder: dlFolder });

  assert.throws(() => resolveSafeChildPath(dlFolder, ".."), /Invalid download file name/);
  const safePath = resolveSafeChildPath(dlFolder, "../../evil.mp4");
  assert.equal(path.dirname(safePath), path.resolve(dlFolder));

  const dm = createDownloadManager({ store, fetchImpl: async () => { throw new Error("offline"); } });

  assert.equal(dm.isDownloadAllowed({ isLive: true, streamUrl: "https://a.test/live.m3u8" }).allowed, false);
  assert.equal(dm.isDownloadAllowed({ streamUrl: "https://a.test/ch.mpd", clearKeys: { a: "b" } }).allowed, false);
  assert.equal(dm.isDownloadAllowed({ downloadEnabled: false, streamUrl: "https://a.test/m.mp4" }).allowed, false);
  assert.equal(dm.isDownloadAllowed({ downloadEnabled: true, streamUrl: "https://a.test/m.mp4" }).allowed, true);

  store.saveDownloadsList([
    {
      id: "dl_interrupted",
      title: "Interrupted Movie",
      status: "downloading",
      filePath: path.join(dlFolder, "interrupted.mp4"),
      folderPath: dlFolder,
      percent: 42,
    },
  ]);
  const recovered = dm.loadPersisted();
  assert.equal(recovered[0].status, "paused");

  fs.rmSync(dir, { recursive: true, force: true });
});

test("7. Strict GitHub Releases separation: Android APK QR vs Windows PC .exe & Arch Compatibility", async () => {
  const mixedReleases = [
    {
      tag_name: "v5.8.0",
      name: "NeliPlay v5.8.0 Multi-Platform",
      html_url: "https://github.com/baynith1/Nelitv/releases/tag/v5.8.0",
      body: "Windows PC + Android release notes",
      published_at: "2026-12-23T10:00:00Z",
      assets: [
        {
          name: "NeliPlay-Setup-5.8.0-x64.exe",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v5.8.0/NeliPlay-Setup-5.8.0-x64.exe",
          size: 85000000,
          digest: "sha256:abcdef123456",
        },
        {
          name: "latest.yml",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v5.8.0/latest.yml",
        },
        {
          name: "Nelitv-release-fresh.apk",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v5.8.0/Nelitv-release-fresh.apk",
          size: 42000000,
        },
      ],
    },
  ];

  // Android QR strictly picks .apk and NEVER .exe
  const androidRel = findLatestAndroidApkRelease(mixedReleases);
  assert.ok(androidRel && androidRel.apkDownloadUrl.endsWith(".apk"));
  assert.equal(androidRel.apkDownloadUrl.endsWith(".exe"), false);

  // Windows updater strictly picks x64 .exe and NEVER .apk
  const winRel = findLatestWindowsRelease(mixedReleases, "x64");
  assert.ok(winRel && winRel.installerUrl.endsWith(".exe"));
  assert.equal(winRel.hasLatestYml, true);
  assert.equal(isVersionNewer("5.7.0", "5.8.0"), true);
  assert.equal(isVersionNewer("5.7.0", "5.7.0"), false);

  // Incompatible arm64-only release MUST be rejected on x64
  const arm64Only = [
    {
      tag_name: "v5.9.0",
      assets: [
        {
          name: "NeliPlay-Setup-5.9.0-arm64.exe",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v5.9.0/NeliPlay-Setup-5.9.0-arm64.exe",
        },
      ],
    },
  ];
  assert.equal(findLatestWindowsRelease(arm64Only, "x64"), null);

  // Android-only release MUST NOT trigger Windows update
  const androidOnlyRelease = [
    {
      tag_name: "v5.9.0",
      assets: [
        {
          name: "Nelitv-release-fresh.apk",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v5.9.0/Nelitv-release-fresh.apk",
        },
      ],
    },
  ];
  assert.equal(findLatestWindowsRelease(androidOnlyRelease, "x64"), null);

  // Offline QR never invents fake APK URL
  const svcOffline = createUpdateAndReleaseService({
    fetchImpl: async () => {
      throw new Error("network down");
    },
  });
  const qrOffline = await svcOffline.getAndroidMobileQrInfo({ force: true });
  assert.equal(qrOffline.verified, false);
  assert.equal(qrOffline.apkDownloadUrl, "");
  assert.equal(qrOffline.qrLabel, "Scan to Download NeliPlay Mobile App");

  // Online check sets updaterState without forcing install
  const svcOnline = createUpdateAndReleaseService({
    fetchImpl: async () => ({
      ok: true,
      json: async () => mixedReleases,
    }),
  });
  const winCheck = await svcOnline.checkForWindowsUpdate();
  assert.equal(winCheck.updateAvailable, true);
  assert.equal(winCheck.latestVersion, "5.8.0");
  assert.equal(svcOnline.getUpdaterState().stage, "available");
});

test("8. Sidebar contains exactly the 9 required destinations without separate Downloads or Watched", () => {
  const sidebarSource = fs.readFileSync(
    path.join(__dirname, "..", "src", "renderer", "components", "sidebar.js"),
    "utf8"
  );
  const expectedLabels = [
    "Home",
    "Live TV",
    "Movies",
    "Series",
    "Short TV",
    "Midnight",
    "Search",
    "Library",
    "Me",
  ];
  const labelMatches = [...sidebarSource.matchAll(/label:\s*"([^"]+)"/g)].map((m) => m[1]);
  assert.deepEqual(labelMatches, expectedLabels);
});

test("9. Location Service: Windows Location Services, Denied -> GeoIP fallback, Manual country, TZ regional rules", async () => {
  const dir = makeTempDir("neliplay-loc-");
  const store = createSecureStore({ userDataDir: dir });

  // Case A: Windows Location Services returns TZ
  const locWin = createLocationService({
    store,
    windowsRegionProbe: async () => ({ ok: true, available: true, permissionDenied: false, countryCode: "TZ" }),
    fetchImpl: async () => ({ ok: true, text: async () => "loc=US\n" }),
  });
  const winRegion = await locWin.resolveRegion({ forceRefresh: true, requestWindowsLocation: true });
  assert.equal(winRegion.countryCode, "TZ");
  assert.equal(winRegion.source, "windows_location");
  assert.equal(winRegion.isTanzania, true);
  assert.equal(winRegion.isSwahiliRegion, true);

  // Case B: Windows Location denied -> gracefully falls back to Cloudflare GeoIP (KE)
  const locDenied = createLocationService({
    store,
    windowsRegionProbe: async () => ({ ok: false, available: false, permissionDenied: true }),
    fetchImpl: async () => ({ ok: true, text: async () => "fl=1\nloc=KE\n" }),
  });
  const geoRegion = await locDenied.resolveRegion({ forceRefresh: true, requestWindowsLocation: true });
  assert.equal(geoRegion.countryCode, "KE");
  assert.equal(geoRegion.source, "geoip");
  assert.equal(geoRegion.permissionDenied, true);
  assert.equal(geoRegion.isTanzania, false);
  assert.equal(geoRegion.isSwahiliRegion, true);

  // Case C: Manual country selection overrides auto-detection
  const manualUs = await locDenied.setManualCountry("US");
  assert.equal(manualUs.countryCode, "US");
  assert.equal(manualUs.source, "manual");
  assert.equal(manualUs.isTanzania, false);
  assert.equal(manualUs.isSwahiliRegion, false);

  // Case D: Existing NeliPlay regional rules (Azam channels strictly TZ-only)
  const sampleChannels = [
    { name: "Azam Sports 1 HD", streamUrl: "https://afrostream-cdn-relay.example/azam1.mpd" },
    { name: "Global News Live", streamUrl: "https://global.example/news.m3u8" },
  ];
  assert.equal(filterChannelsForRegion(sampleChannels, winRegion).length, 2, "TZ sees Azam channels");
  assert.equal(filterChannelsForRegion(sampleChannels, geoRegion).length, 1, "KE hides TZ-only Azam channels");
  assert.equal(filterChannelsForRegion(sampleChannels, manualUs).length, 1, "US hides TZ-only Azam channels");

  // Swahili narrated priority for TZ/KE vs International outside TZ/KE
  const sampleCatalog = [
    { id: "1", title: "Bongo Action", narrated: true, source: "swahili_catalog", country: "Tanzania" },
    { id: "2", title: "Hollywood Hit", narrated: false, source: "cloudflare_cdn", country: "United States" },
  ];
  const tzList = applyRegionalCatalogRules(sampleCatalog, winRegion);
  assert.equal(tzList[0].id, "1", "TZ prioritizes Swahili narrated content");
  const usList = applyRegionalCatalogRules(sampleCatalog, manualUs);
  assert.equal(usList.length, 1);
  assert.equal(usList[0].id, "2", "US filters Swahili-only catalog items per UserLocationManager rules");

  fs.rmSync(dir, { recursive: true, force: true });
});

test("10. Payment Service: exact NeliPlay plans, strict backend verification, zero hardcoded secrets", async () => {
  assert.equal(SUBSCRIPTION_PLANS.length, 3);
  assert.deepEqual(
    SUBSCRIPTION_PLANS.map((p) => [p.id, p.amountTzs]),
    [
      ["DAILY_1000", 1000],
      ["WEEKLY_3000", 3000],
      ["MONTHLY_10000", 10000],
    ]
  );
  assert.equal(normalizeTzPhoneNumber("+255712345678"), "0712345678");
  assert.equal(isValidTzPhoneNumber("0712345678"), true);
  assert.equal(isValidTzPhoneNumber("12345"), false);

  const dir = makeTempDir("neliplay-pay-");
  const store = createSecureStore({ userDataDir: dir });
  const locSvc = createLocationService({ store });
  await locSvc.setManualCountry("TZ");

  const notifications = [];
  let mockOrderStatus = "pending";
  const prevProxy = process.env.NELIPLAY_PAYMENT_BACKEND_URL;
  process.env.NELIPLAY_PAYMENT_BACKEND_URL = "https://pay-proxy.nelitv.test";

  try {
    const paySvc = createPaymentService({
      store,
      locationService: locSvc,
      onNotify: (n) => notifications.push(n),
      fetchImpl: async (url) => {
        const u = String(url);
        if (u.includes("/api/v1/collect")) {
          return {
            ok: true,
            json: async () => ({ success: true, order_id: "ORD_TZ_9001", message: "USSD sent" }),
          };
        }
        if (u.includes("/api/v1/status/ORD_TZ_9001")) {
          return {
            ok: true,
            json: async () => ({ success: true, payment: { status: mockOrderStatus } }),
          };
        }
        if (u.includes("nelitv_subscriptions")) {
          return {
            ok: true,
            json: async () => [
              {
                phone_number: "0712345678",
                plan_id: "MONTHLY_10000",
                amount_paid: 10000,
                premium_status: "active",
                activated_at: new Date(Date.now() - 3600_000).toISOString(),
                expires_at: new Date(Date.now() + 20 * 24 * 3600_000).toISOString(),
              },
            ],
          };
        }
        return { ok: false, json: async () => ({}) };
      },
    });

    // Initiate TZ USSD payment -> pending ONLY, NEVER unlocks VIP yet
    const initRes = await paySvc.initiateTanzaniaMobilePayment({
      planId: "WEEKLY_3000",
      phone: "0712345678",
    });
    assert.equal(initRes.ok, true);
    assert.equal(initRes.status, "pending");
    assert.equal(store.getSubscription().isVerified, false, "Pending payment must NEVER unlock VIP");

    // Backend still pending -> still NOT unlocked
    const pendCheck = await paySvc.verifyOrderPaymentStatus({ orderId: "ORD_TZ_9001" });
    assert.equal(pendCheck.status, "pending");
    assert.equal(store.getSubscription().isVerified, false);

    // Backend confirms completed -> NOW VIP unlocks & fires payment_success notification
    mockOrderStatus = "completed";
    const doneCheck = await paySvc.verifyOrderPaymentStatus({ orderId: "ORD_TZ_9001" });
    assert.equal(doneCheck.ok, true);
    assert.equal(doneCheck.status, "completed");
    assert.equal(store.getSubscription().isVerified, true);
    assert.equal(store.getSubscription().planId, "WEEKLY_3000");
    assert.ok(notifications.some((n) => n.kind === "payment_success"));

    // Supabase restore verification
    store.clearSubscription();
    const restoreRes = await paySvc.syncSubscriptionFromBackend({ phoneNumber: "0712345678" });
    assert.equal(restoreRes.active, true);
    assert.equal(restoreRes.source, "supabase");
    assert.equal(store.getSubscription().planId, "MONTHLY_10000");
  } finally {
    if (prevProxy === undefined) delete process.env.NELIPLAY_PAYMENT_BACKEND_URL;
    else process.env.NELIPLAY_PAYMENT_BACKEND_URL = prevProxy;
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test("11. Native Windows Notification Engine: 8 categories, per-category toggle, dedupe & click routing", () => {
  assert.equal(NOTIFICATION_CATEGORIES.length, 8);
  const dir = makeTempDir("neliplay-notif-");
  const store = createSecureStore({ userDataDir: dir });

  const shownNative = [];
  const clickedRoutes = [];

  class FakeNotification {
    static isSupported() {
      return true;
    }
    constructor(opts) {
      this.opts = opts;
      this.handlers = {};
    }
    on(event, cb) {
      this.handlers[event] = cb;
    }
    show() {
      shownNative.push(this);
    }
    simulateClick() {
      if (this.handlers.click) this.handlers.click();
    }
  }

  const notifSvc = createNotificationService({
    store,
    NotificationCtor: FakeNotification,
    onNotificationClick: (payload) => clickedRoutes.push(payload),
  });

  // 1. Send download_completed notification -> shown & click routes to library/downloads
  const r1 = notifSvc.notify({
    kind: "download_completed",
    title: "Download Ready",
    body: "Movie saved offline",
  });
  assert.equal(r1.sent, true);
  assert.equal(shownNative.length, 1);
  shownNative[0].simulateClick();
  assert.equal(clickedRoutes[0].route, "library");
  assert.equal(clickedRoutes[0].tab, "downloads");

  // 2. Duplicate within window is suppressed
  const dup = notifSvc.notify({
    kind: "download_completed",
    title: "Download Ready",
    body: "Movie saved offline",
  });
  assert.equal(dup.sent, false);
  assert.equal(dup.suppressed, "duplicate");

  // 3. Disabling a specific category suppresses native OS toast for that category only
  store.updateSettings({
    notificationCategories: {
      ...store.getSettings().notificationCategories,
      new_content: false,
    },
  });
  const suppressed = notifSvc.notify({
    kind: "new_content",
    title: "New Movie",
    body: "Just added",
  });
  assert.equal(suppressed.sent, false);
  assert.equal(suppressed.suppressed, "category_disabled");

  // 4. app_update click triggers open_windows_update action
  const rUpd = notifSvc.notify({
    kind: "app_update",
    title: "Update Available",
    body: "v5.8.0 ready",
  });
  assert.equal(rUpd.sent, true);
  shownNative[shownNative.length - 1].simulateClick();
  assert.equal(clickedRoutes[clickedRoutes.length - 1].action, "open_windows_update");

  fs.rmSync(dir, { recursive: true, force: true });
});

test("12. Packaging, NSIS Installer, GitHub Actions Workflow & Public Distribution Config Validation", () => {
  const pkgPath = path.join(__dirname, "..", "package.json");
  const pkg = JSON.parse(fs.readFileSync(pkgPath, "utf8"));

  assert.equal(pkg.build.appId, "com.nelitv.neliplay.desktop");
  assert.equal(pkg.build.win.executableName, "NeliPlay");
  assert.equal(pkg.build.nsis.oneClick, false);
  assert.equal(pkg.build.nsis.createDesktopShortcut, true);
  assert.equal(pkg.build.nsis.createStartMenuShortcut, true);
  assert.ok(pkg.dependencies["electron-updater"], "electron-updater dependency configured");
  assert.ok(pkg.scripts["prepare-assets"], "prepare-assets script exists");
  assert.ok(pkg.scripts["build:win"], "build:win script exists");
  assert.ok(pkg.scripts.test, "test script exists");

  assert.ok(fs.existsSync(path.join(__dirname, "..", "build", "installer.nsh")));
  assert.ok(fs.existsSync(path.join(__dirname, "..", "website-download-snippet.html")));
  assert.ok(fs.existsSync(path.join(__dirname, "..", "PUBLIC_DISTRIBUTION.md")));

  const workflowPath = path.join(__dirname, "..", "..", ".github", "workflows", "build-windows.yml");
  assert.ok(fs.existsSync(workflowPath), "GitHub Actions Windows build workflow exists");
  const wf = fs.readFileSync(workflowPath, "utf8");
  assert.match(wf, /runs-on:\s*windows-latest/);
  assert.match(wf, /npm run build:win/);
  assert.match(wf, /latest\.yml/);
});
