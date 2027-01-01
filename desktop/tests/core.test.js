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

function safeRmDir(dir) {
  try {
    fs.rmSync(dir, { recursive: true, force: true, maxRetries: 5, retryDelay: 80 });
  } catch {
    // Ignore transient Windows file handle release delays in temp dir cleanup
  }
}

test("1. Platform identity (Ad-Free, No Force Update) & real app/google-services.json", () => {
  assert.equal(APP_IDENTITY.appName, "NeliPlay");
  assert.equal(APP_IDENTITY.executableName, "NeliPlay.exe");
  assert.equal(APP_IDENTITY.tagline, "Your Home of Entertainment.");
  assert.equal(APP_IDENTITY.version, "1.0.0");
  assert.equal(APP_IDENTITY.releaseChannel, "windows");
  assert.equal(APP_IDENTITY.pcExcludeSwahiliMovies, true);
  assert.equal(APP_IDENTITY.adsEnabled, false, "PC app must have no ads");
  assert.equal(APP_IDENTITY.forceUpdateEnabled, false, "PC app must have no force update popup");
  assert.equal(APP_IDENTITY.appUserModelId, "com.nelitv.neliplay.desktop");
  assert.equal(APP_IDENTITY.githubOwner, "baynith1");
  assert.equal(APP_IDENTITY.githubRepo, "Nelitv");

  const fb = loadFirebaseClientConfig();
  assert.equal(fb.projectId, "neliplay");
  assert.ok(fb.databaseUrl.includes("neliplay"), "RTDB URL loaded from google-services.json");

  const gsFilePath = path.join(__dirname, "..", "..", "app", "google-services.json");
  const hasRealGsKey =
    fs.existsSync(gsFilePath) &&
    Boolean(
      (() => {
        try {
          const parsed = JSON.parse(fs.readFileSync(gsFilePath, "utf8"));
          return parsed?.client?.[0]?.api_key?.[0]?.current_key;
        } catch {
          return "";
        }
      })()
    );
  if (hasRealGsKey || process.env.FIREBASE_API_KEY) {
    assert.ok(fb.apiKey && fb.apiKey.length > 10, "Firebase API key loaded dynamically from google-services.json");
  } else {
    // On clean CI checkouts where app/google-services.json is excluded, verify dynamic env key loading
    const prevKey = process.env.FIREBASE_API_KEY;
    process.env.FIREBASE_API_KEY = "ci_dynamic_test_firebase_key_12345";
    try {
      const fbFromEnv = loadFirebaseClientConfig();
      assert.equal(fbFromEnv.apiKey, "ci_dynamic_test_firebase_key_12345");
    } finally {
      if (prevKey === undefined) delete process.env.FIREBASE_API_KEY;
      else process.env.FIREBASE_API_KEY = prevKey;
    }
  }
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

  safeRmDir(dir);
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

  safeRmDir(dir);
});

test("4. Full Desktop Auth (Google OAuth PKCE + Email Login/Register/Reset + Password Toggle + DPAPI persistence)", async () => {
  const meSource = fs.readFileSync(
    path.join(__dirname, "..", "src", "renderer", "pages", "meAndSettingsPage.js"),
    "utf8"
  );
  assert.match(meSource, /Continue with Google/);
  assert.match(meSource, /Email Login/);
  assert.match(meSource, /Create Account/);
  assert.match(meSource, /Reset Password/);
  assert.match(meSource, /password-toggle-btn/, "Password visibility toggle button must exist");
  assert.match(meSource, /Show password/);
  assert.match(meSource, /Hide password/);

  // Ensure no hardcoded fallback password literal remains in authService.js
  const authSource = fs.readFileSync(
    path.join(__dirname, "..", "src", "main", "authService.js"),
    "utf8"
  );
  assert.doesNotMatch(authSource, /Free123/, "Hardcoded fallback password must not exist");

  assert.equal(isValidEmail("user@nelitv.online"), true);
  assert.equal(isValidEmail("bad-email"), false);
  assert.equal(normalizeUsernameKey("Juma.Hassan!"), "juma.hassan_");
  assert.match(mapFirebaseErrorMessage("INVALID_LOGIN_CREDENTIALS"), /incorrect email or password/i);

  const dir = makeTempDir("neliplay-auth-");
  const mockSafeStorage = {
    isEncryptionAvailable: () => true,
    encryptString: (str) => Buffer.from(`DPAPI:${str}`, "utf8"),
    decryptString: (buf) => buf.toString("utf8").replace(/^DPAPI:/, ""),
  };
  const store = createSecureStore({ userDataDir: dir, safeStorage: mockSafeStorage });

  const prevFirebaseKey = process.env.FIREBASE_API_KEY;
  if (!loadFirebaseClientConfig().apiKey) {
    process.env.FIREBASE_API_KEY = "ci_mock_firebase_api_key_for_auth_test";
  }

  let openedBrowserUrl = "";
  const auth = createAuthService({
    store,
    openExternalUrl: async (url) => {
      openedBrowserUrl = url;
    },
    fetchImpl: async (url, opts) => {
      const u = String(url);
      if (u.includes("accounts:signUp")) {
        return {
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              localId: "uid_reg_1",
              idToken: "id_tok_reg_1",
              refreshToken: "ref_tok_reg_1",
            }),
        };
      }
      if (u.includes("accounts:signInWithPassword")) {
        const body = JSON.parse(opts?.body || "{}");
        if (body.password === "wrongpass") {
          return {
            ok: false,
            status: 400,
            text: async () => JSON.stringify({ error: { message: "INVALID_LOGIN_CREDENTIALS" } }),
          };
        }
        return {
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              localId: "uid_email_1",
              displayName: "Neema Mwangi",
              emailVerified: true,
              idToken: "id_tok_email_1",
              refreshToken: "ref_tok_email_1",
            }),
        };
      }
      if (u.includes("accounts:sendOobCode")) {
        return { ok: true, status: 200, text: async () => JSON.stringify({ email: "neema@example.com" }) };
      }
      if (u.includes("oauth2.googleapis.com/token")) {
        return {
          ok: true,
          status: 200,
          json: async () => ({ id_token: "fake_google_id_token" }),
        };
      }
      if (u.includes("accounts:signInWithIdp")) {
        return {
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              localId: "uid_google_1",
              email: "googleuser@example.com",
              displayName: "Google Viewer",
              emailVerified: true,
              idToken: "id_tok_google_1",
              refreshToken: "ref_tok_google_1",
            }),
        };
      }
      if (u.includes("securetoken.googleapis.com/v1/token")) {
        return {
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              id_token: "refreshed_id_tok",
              refresh_token: "refreshed_ref_tok",
            }),
        };
      }
      return { ok: true, status: 200, text: async () => "{}", json: async () => ({}) };
    },
  });

  const status = auth.getAuthConfigurationStatus();
  assert.equal(status.firebaseProjectId, "neliplay");
  assert.equal(status.firebaseConfigured, true);

  // 1. Validation & Email Registration
  const badReg = await auth.registerWithEmail({
    fullName: "A",
    email: "bad",
    password: "123",
    confirmPassword: "456",
  });
  assert.equal(badReg.ok, false);

  const regRes = await auth.registerWithEmail({
    fullName: "Amina Juma",
    email: "amina@example.com",
    password: "Password123!",
    confirmPassword: "Password123!",
  });
  assert.equal(regRes.ok, true);
  assert.equal(regRes.user.uid, "uid_reg_1");
  assert.equal(regRes.user.idToken, undefined, "Session tokens must never leak to renderer user object");

  // 2. Email Login (wrong password + valid password)
  const wrongLogin = await auth.loginWithEmail({ email: "neema@example.com", password: "wrongpass" });
  assert.equal(wrongLogin.ok, false);
  assert.match(wrongLogin.error, /incorrect email or password/i);

  const goodLogin = await auth.loginWithEmail({ email: "neema@example.com", password: "CorrectPassword1" });
  assert.equal(goodLogin.ok, true);
  assert.equal(goodLogin.user.displayName, "Neema Mwangi");

  // 3. Password Reset
  const resetRes = await auth.sendPasswordReset({ email: "neema@example.com" });
  assert.equal(resetRes.ok, true);
  assert.match(resetRes.message, /Password reset email sent/i);

  // 4. Google OAuth PKCE end-to-end loopback callback + state verification + persistence + logout
  const prevClientId = process.env.NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID;
  process.env.NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID = "test-desktop-client.apps.googleusercontent.com";
  try {
    const authGoogle = createAuthService({
      store,
      openExternalUrl: async (url) => {
        openedBrowserUrl = url;
        const parsed = new URL(url);
        assert.equal(parsed.searchParams.get("code_challenge_method"), "S256");
        assert.ok(parsed.searchParams.get("code_challenge"));
        const redirectUri = parsed.searchParams.get("redirect_uri");
        const state = parsed.searchParams.get("state");
        // Simulate real browser redirect to loopback callback
        const cbUrl = `${redirectUri}?code=auth_code_123&state=${encodeURIComponent(state)}`;
        const http = require("node:http");
        http.get(cbUrl, () => {}).on("error", () => {});
      },
      fetchImpl: async (url) => {
        const u = String(url);
        if (u.includes("oauth2.googleapis.com/token")) {
          return { ok: true, status: 200, json: async () => ({ id_token: "mock_google_jwt" }) };
        }
        if (u.includes("accounts:signInWithIdp")) {
          return {
            ok: true,
            status: 200,
            text: async () =>
              JSON.stringify({
                localId: "uid_google_1",
                email: "googleuser@example.com",
                displayName: "Google Viewer",
                idToken: "id_tok_google_1",
                refreshToken: "ref_tok_google_1",
              }),
          };
        }
        if (u.includes("securetoken.googleapis.com/v1/token")) {
          return {
            ok: true,
            status: 200,
            text: async () => JSON.stringify({ id_token: "tok_2", refresh_token: "ref_2" }),
          };
        }
        return { ok: true, status: 200, text: async () => "{}", json: async () => ({}) };
      },
    });

    const gRes = await authGoogle.signInWithGoogle();
    assert.equal(gRes.ok, true);
    assert.equal(gRes.user.uid, "uid_google_1");
    assert.equal(gRes.user.provider, "google.com");
    assert.ok(openedBrowserUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth"));

    // Restore session across restart
    const restored = await authGoogle.getRestoredSession();
    assert.equal(restored.uid, "uid_google_1");
    assert.equal(restored.idToken, undefined);

    // Logout cleans up session
    await authGoogle.logout();
    assert.equal(await authGoogle.getRestoredSession(), null);
  } finally {
    if (prevClientId === undefined) delete process.env.NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID;
    else process.env.NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID = prevClientId;
    if (prevFirebaseKey === undefined) delete process.env.FIREBASE_API_KEY;
    else process.env.FIREBASE_API_KEY = prevFirebaseKey;
    safeRmDir(dir);
  }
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

  assert.ok(catalog.length >= 1, "Loaded non-Swahili PC catalog (series & short TV)");
  assert.ok(channels.length >= 5, "Loaded bundled Live TV DASH channels");
  assert.ok(
    channels.some((c) => c.name.toLowerCase().includes("azam") && c.clearKeys),
    "Azam ClearKey DRM DASH channel loaded intact"
  );

  // PC excludes Swahili Movies while root movie.json remains completely untouched for Mobile/TV
  const rootMovies = JSON.parse(fs.readFileSync(paths.moviesPath, "utf8"));
  const rootMovieList = Array.isArray(rootMovies) ? rootMovies : rootMovies?.movies;
  assert.ok(Array.isArray(rootMovieList) && rootMovieList.length >= 10, "Root movie.json remains untouched");
  assert.equal(
    catalog.some((item) => item.type === "movie" && (item.narrated || item.source === "swahili_catalog")),
    false,
    "PC catalog must exclude Swahili Movies"
  );

  const firstTitle = catalog[0]?.title || "";
  const queryWord = firstTitle.split(/\s+/).find((w) => w.length >= 4) || firstTitle.slice(0, 4);
  if (queryWord) {
    const searchRes = await catalogSvc.searchCatalog({
      query: queryWord,
      filter: "all",
      includeRemote: false,
    });
    assert.ok(searchRes.results.length >= 1, `Partial-word search finds '${firstTitle}'`);
  }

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

  safeRmDir(dir);
});

test("6. Download Manager: permissions, duplicate prevention, HTTP 416 recovery, path traversal confinement & restart recovery", async () => {
  const { pathToFileURL } = require("node:url");
  const dir = makeTempDir("neliplay-dl-");
  const dlFolder = path.join(dir, "downloads");
  fs.mkdirSync(dlFolder, { recursive: true });
  const store = createSecureStore({ userDataDir: dir });
  store.updateSettings({ downloadFolder: dlFolder });

  assert.throws(() => resolveSafeChildPath(dlFolder, ".."), /Invalid download file name/);
  const safePath = resolveSafeChildPath(dlFolder, "../../evil.mp4");
  assert.equal(path.dirname(safePath), path.resolve(dlFolder));

  // Verify special characters (#, spaces, brackets) encode safely into file:// URL
  const encodedUrl = pathToFileURL(path.join(dlFolder, "Movie #1 [id_1].mp4")).href;
  assert.ok(encodedUrl.includes("%231"), "Hash characters must be percent-encoded for Electron playback");

  let callCount = 0;
  const dm = createDownloadManager({
    store,
    fetchImpl: async (_url, opts) => {
      callCount += 1;
      // Simulate HTTP 416 when stale partial file exists, then succeed cleanly on automatic restart
      if (opts?.headers?.Range && callCount === 1) {
        return { ok: false, status: 416, headers: new Map() };
      }
      const payload = Buffer.from("NELIPLAY_TEST_MP4_DATA");
      return {
        ok: true,
        status: 200,
        headers: new Map([["content-length", String(payload.length)]]),
        body: null,
        arrayBuffer: async () => payload,
      };
    },
  });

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

  // Start real download, verify completion and duplicate prevention
  const startRes = await dm.startDownload({
    id: "movie_416_test",
    title: "Spider-Man #1",
    streamUrl: "https://cdn.example.test/spider.mp4",
    downloadEnabled: true,
  });
  assert.equal(startRes.ok, true);
  // Wait robustly (Windows CI disk flush safe) for download completion
  let finished = null;
  for (let i = 0; i < 40; i += 1) {
    finished = dm.listDownloads().find((d) => d.id === "movie_416_test");
    if (finished && finished.status === "completed") break;
    await new Promise((r) => setTimeout(r, 50));
  }
  assert.equal(finished.status, "completed");
  assert.equal(finished.percent, 100);
  assert.ok(fs.existsSync(finished.filePath));

  // Duplicate attempt must be blocked
  const dupRes = await dm.startDownload({
    id: "movie_416_test",
    title: "Spider-Man #1",
    streamUrl: "https://cdn.example.test/spider.mp4",
    downloadEnabled: true,
  });
  assert.equal(dupRes.ok, false);
  assert.equal(dupRes.duplicate, true);

  safeRmDir(dir);
});

test("7. Strict GitHub Releases separation: Android APK QR (v*) vs Windows PC .exe (win-v*) & Arch Compatibility", async () => {
  const separateReleases = [
    {
      tag_name: "win-v1.1.0",
      name: "NeliPlay Windows Desktop v1.1.0",
      html_url: "https://github.com/baynith1/Nelitv/releases/tag/win-v1.1.0",
      body: "Windows PC release notes",
      published_at: "2026-12-29T10:00:00Z",
      assets: [
        {
          name: "NeliPlay-Portable.exe",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/win-v1.1.0/NeliPlay-Portable.exe",
          size: 82000000,
        },
        {
          name: "NeliPlay-Setup.exe",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/win-v1.1.0/NeliPlay-Setup.exe",
          size: 85000000,
          digest: "sha256:abcdef123456",
        },
        {
          name: "latest.yml",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/win-v1.1.0/latest.yml",
        },
      ],
    },
    {
      tag_name: "v6.3.0",
      name: "NeliPlay Android v6.3.0",
      html_url: "https://github.com/baynith1/Nelitv/releases/tag/v6.3.0",
      body: "Android Mobile & TV APK release",
      published_at: "2026-12-30T10:00:00Z",
      assets: [
        {
          name: "Nelitv-release-fresh.apk",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v6.3.0/Nelitv-release-fresh.apk",
          size: 42000000,
        },
      ],
    },
  ];

  // Android QR strictly picks .apk from Android release and NEVER .exe or win-v*
  const androidRel = findLatestAndroidApkRelease(separateReleases);
  assert.ok(androidRel && androidRel.apkDownloadUrl.endsWith(".apk"));
  assert.equal(androidRel.apkDownloadUrl.endsWith(".exe"), false);

  // Windows updater strictly picks NeliPlay-Setup.exe from win-v1.1.0 and ignores Android v6.3.0
  const winRel = findLatestWindowsRelease(separateReleases, "x64");
  assert.ok(winRel && winRel.installerUrl.endsWith("NeliPlay-Setup.exe"));
  assert.equal(winRel.version, "1.1.0");
  assert.equal(winRel.hasLatestYml, true);
  assert.equal(isVersionNewer("1.0.0", "1.1.0"), true);
  assert.equal(isVersionNewer("1.0.0", "1.0.0"), false);

  // Incompatible arm64-only release MUST be rejected on x64
  const arm64Only = [
    {
      tag_name: "win-v1.2.0",
      assets: [
        {
          name: "NeliPlay-Setup-1.2.0-arm64.exe",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/win-v1.2.0/NeliPlay-Setup-1.2.0-arm64.exe",
        },
      ],
    },
  ];
  assert.equal(findLatestWindowsRelease(arm64Only, "x64"), null);

  // Android-only release (even with higher v6.9.0 tag) MUST NOT trigger Windows update
  const androidOnlyRelease = [
    {
      tag_name: "v6.9.0",
      assets: [
        {
          name: "Nelitv-release-fresh.apk",
          browser_download_url: "https://github.com/baynith1/Nelitv/releases/download/v6.9.0/Nelitv-release-fresh.apk",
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
      json: async () => separateReleases,
    }),
  });
  const winCheck = await svcOnline.checkForWindowsUpdate();
  assert.equal(winCheck.updateAvailable, true);
  assert.equal(winCheck.latestVersion, "1.1.0");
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

  safeRmDir(dir);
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
    safeRmDir(dir);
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

  safeRmDir(dir);
});

test("12. Packaging, NeliPlay-Setup.exe NSIS Installer, NeliPlay-Portable.exe & GitHub Actions Workflow Validation", () => {
  const pkgPath = path.join(__dirname, "..", "package.json");
  const pkg = JSON.parse(fs.readFileSync(pkgPath, "utf8"));

  assert.equal(pkg.build.appId, "com.nelitv.neliplay.desktop");
  assert.equal(pkg.build.win.executableName, "NeliPlay");
  assert.equal(pkg.build.nsis.artifactName, "NeliPlay-Setup.exe");
  assert.equal(pkg.build.portable.artifactName, "NeliPlay-Portable.exe");
  assert.equal(pkg.build.nsis.oneClick, false);
  assert.equal(pkg.build.nsis.createDesktopShortcut, true);
  assert.equal(pkg.build.nsis.createStartMenuShortcut, true);
  assert.ok(pkg.dependencies["electron-updater"], "electron-updater dependency configured");
  assert.ok(pkg.scripts["prepare-assets"], "prepare-assets script exists");
  assert.ok(pkg.scripts["build:win"], "build:win script exists");
  assert.ok(pkg.scripts["build:win:portable"], "build:win:portable script exists");
  assert.ok(pkg.scripts.test, "test script exists");

  assert.ok(fs.existsSync(path.join(__dirname, "..", "build", "installer.nsh")));
  assert.ok(fs.existsSync(path.join(__dirname, "..", "website-download-snippet.html")));
  assert.ok(fs.existsSync(path.join(__dirname, "..", "PUBLIC_DISTRIBUTION.md")));

  const workflowPath = path.join(__dirname, "..", "..", ".github", "workflows", "build-windows.yml");
  assert.ok(fs.existsSync(workflowPath), "GitHub Actions Windows build workflow exists");
  const wf = fs.readFileSync(workflowPath, "utf8");
  assert.match(wf, /runs-on:\s*windows-latest/);
  assert.match(wf, /npm run build:win/);
  assert.match(wf, /NeliPlay-Setup\.exe/);
  assert.match(wf, /NeliPlay-Portable\.exe/);
  assert.match(wf, /latest\.yml/);
});

test("13. Electron IPC Completeness & Security Hardening Audit (preload <-> main + zero innerHTML)", () => {
  const preloadSrc = fs.readFileSync(path.join(__dirname, "..", "src", "main", "preload.js"), "utf8");
  const mainSrc = fs.readFileSync(path.join(__dirname, "..", "src", "main", "main.js"), "utf8");

  const invokedChannels = [...preloadSrc.matchAll(/ipcRenderer\.invoke\(\s*"([^"]+)"/g)].map((m) => m[1]);
  const handledChannels = new Set(
    [...mainSrc.matchAll(/ipcMain\.handle\(\s*"([^"]+)"/g)].map((m) => m[1])
  );

  assert.ok(invokedChannels.length >= 30, "Preload exposes all desktop IPC channels");
  for (const ch of invokedChannels) {
    assert.ok(handledChannels.has(ch), `Missing ipcMain.handle("${ch}") in main.js`);
  }

  // Electron BrowserWindow security requirements
  assert.match(mainSrc, /contextIsolation:\s*true/);
  assert.match(mainSrc, /nodeIntegration:\s*false/);
  assert.match(mainSrc, /sandbox:\s*true/);
  assert.match(mainSrc, /webSecurity:\s*true/);
  assert.match(mainSrc, /pathToFileURL/, "will-navigate must use pathToFileURL for Windows safety");

  // Zero innerHTML usage in renderer files
  const rendererDir = path.join(__dirname, "..", "src", "renderer");
  const stack = [rendererDir];
  while (stack.length > 0) {
    const cur = stack.pop();
    for (const entry of fs.readdirSync(cur, { withFileTypes: true })) {
      const full = path.join(cur, entry.name);
      if (entry.isDirectory()) stack.push(full);
      else if (entry.name.endsWith(".js")) {
        const code = fs.readFileSync(full, "utf8");
        assert.doesNotMatch(code, /\.innerHTML\s*=/, `Disallowed innerHTML assignment in ${entry.name}`);
      }
    }
  }
});

test("14. Player PiP Support, Android TV Strictly Login-Free & Android Mobile Preservation Audit", () => {
  const playerSrc = fs.readFileSync(
    path.join(__dirname, "..", "src", "renderer", "components", "player.js"),
    "utf8"
  );
  assert.match(playerSrc, /requestPictureInPicture/);
  assert.match(playerSrc, /exitPictureInPicture/);
  assert.match(playerSrc, /pictureInPictureEnabled/);

  // Verify Android package/application ID preserved
  const gradlePath = path.join(__dirname, "..", "..", "app", "build.gradle.kts");
  const gradleSrc = fs.readFileSync(gradlePath, "utf8");
  assert.match(gradleSrc, /applicationId\s*=\s*"com\.nelitv\.app"/);

  // Verify Android TV files contain ZERO Login / Signup / Google / Email auth screens
  const tvDir = path.join(__dirname, "..", "..", "app", "src", "main", "java", "com", "example", "ui", "tv");
  const tvFiles = fs.readdirSync(tvDir).filter((f) => f.endsWith(".kt"));
  assert.ok(tvFiles.length >= 5, "Android TV UI package present");
  for (const f of tvFiles) {
    const src = fs.readFileSync(path.join(tvDir, f), "utf8");
    assert.doesNotMatch(
      src,
      /MandatoryGoogleSignInDialog|NeliplayMovieAccountScreen|signInWithGoogle|signInUser|signUpUser/,
      `Android TV file ${f} must remain strictly login-free`
    );
  }

  // Verify MainActivity explicitly guards mandatory sign-in with !isTvMode
  const mainActSrc = fs.readFileSync(
    path.join(__dirname, "..", "..", "app", "src", "main", "java", "com", "example", "MainActivity.kt"),
    "utf8"
  );
  assert.match(mainActSrc, /val needsMandatorySignIn\s*=\s*!isTvMode/);
});

test("15. Desktop Redesign: All Android Live TV Channels, Spider-Man Brand New Day Poster Exemption, Multi-Variant Search & Icon-Only Player Buttons", async () => {
  const {
    resolveChannelLogo,
    resolveExemptPoster,
    SPIDERMAN_BRAND_NEW_DAY_POSTER,
    buildSearchQueryVariants,
    classifyContentItem,
  } = require("../src/main/catalogService");

  // Official ChannelRepository.kt logos resolved for Azam / Sinema Zetu / Wasafi / Crown / ZBC
  assert.ok(resolveChannelLogo("Azam Sports 1 HD", "").startsWith("https://"));
  assert.ok(resolveChannelLogo("Sinema Zetu", "").startsWith("https://"));
  assert.ok(resolveChannelLogo("Wasafi", "").startsWith("https://"));
  assert.ok(resolveChannelLogo("Crown Tv", "").startsWith("https://"));

  // All Android app Live TV channels loaded in Desktop (ChannelRepository + StreamZoneEmbeddedCatalog)
  const dir = makeTempDir("neliplay-livetv-all-");
  const store = createSecureStore({ userDataDir: dir });
  const catalogSvc = createCatalogService({
    fetchImpl: async () => {
      throw new Error("offline_test");
    },
    store,
  });
  const { channels } = await catalogSvc.syncAll({ force: true });
  assert.ok(channels.length >= 60, `Expected >= 60 Android Live TV channels in Desktop, got ${channels.length}`);
  const chNames = channels.map((c) => c.name.toLowerCase());
  for (const expected of ["azam sports 1 hd", "bbc news", "real madrid tv", "al jazeera", "tom and jerry", "mbc 2", "wwe", "ntv kenya"]) {
    assert.ok(chNames.includes(expected), `Missing Android channel '${expected}' in Desktop Live TV`);
  }
  safeRmDir(dir);

  // Permanent Spider-Man: Brand New Day integrated poster exemption + asset file exists
  assert.equal(resolveExemptPoster("Spider-Man: Brand New Day"), SPIDERMAN_BRAND_NEW_DAY_POSTER);
  assert.equal(resolveExemptPoster("spiderman brand new day"), SPIDERMAN_BRAND_NEW_DAY_POSTER);
  assert.equal(resolveExemptPoster("Unknown Title", "", 969681), SPIDERMAN_BRAND_NEW_DAY_POSTER);
  assert.ok(
    fs.existsSync(path.join(__dirname, "..", "assets", "img_spiderman_brand_new_day.jpg")),
    "Desktop bundled Spider-Man: Brand New Day poster asset must exist"
  );
  assert.ok(
    fs.existsSync(
      path.join(__dirname, "..", "..", "app", "src", "main", "res", "drawable", "img_spiderman_brand_new_day.jpg")
    ),
    "Android bundled Spider-Man: Brand New Day poster drawable must exist"
  );

  // Compound search normalization turns "spiderman" into "Spider-Man" variant automatically
  const variants = buildSearchQueryVariants("spiderman", ["Spider-Man: No Way Home"]);
  assert.ok(variants.includes("Spider-Man"), "Must generate hyphenated Spider-Man variant");

  // Short TV (Hongniu type_id 30/51) & Midnight classification
  assert.equal(classifyContentItem({ type_id: 30, title: "CEO Secret" }).normalizedType, "short_tv");
  assert.equal(classifyContentItem({ type_id: 51, title: "AI Short" }).normalizedType, "short_tv");
  assert.equal(classifyContentItem({ type_name: "伦理片", title: "Late Night" }).normalizedType, "adult");

  // TV-Style Desktop Player uses sleek icon-only buttons (no word labels) while keeping full Series & Live TV features
  const playerSrc = fs.readFileSync(
    path.join(__dirname, "..", "src", "renderer", "components", "player.js"),
    "utf8"
  );
  assert.match(playerSrc, /svgIcon\("skip_prev"/);
  assert.match(playerSrc, /svgIcon\("skip_next"/);
  assert.match(playerSrc, /svgIcon\("rewind_10"/);
  assert.match(playerSrc, /svgIcon\("forward_10"/);
  assert.match(playerSrc, /tv-icon-badge/);
  assert.match(playerSrc, /Auto-Play Next Episode/);
  assert.match(playerSrc, /tv-next-ep-card/);
  assert.match(playerSrc, /tv-drawer-panel/);
  assert.doesNotMatch(
    playerSrc,
    /\[svgIcon\([^)]+\),\s*(?:"(?:Prev Ep|Next Ep|Pause|Play|CC|PiP|Settings|Exit PiP)"|`(?:Episodes|Channels)\s*\()/
  );
});

test("16. Cross-Platform Discovery, Non-Empty Short TV, Batch Downloads Queue & Auto-Failover", async () => {
  const { createDownloadManager } = require("../src/main/downloadManager");
  const dir = makeTempDir("neliplay-upgrade16-");
  const store = createSecureStore({ userDataDir: dir });

  try {
    // 1. Catalog sync with international feed populates non-empty Short TV + Top 10 Trending + Genre shelves while excluding Swahili movies
    const mockIntlMovies = [
      { id: "intl_1", title: "Dune: Part Two", genre: "Sci-Fi, Action", year: "2024", rating: "8.6", posterUrl: "https://image.tmdb.org/t/p/w500/d2.jpg", streamUrl: "https://cdn.example/dune2.m3u8" },
      { id: "intl_2", title: "Oppenheimer", genre: "Drama, Thriller", year: "2023", rating: "8.4", posterUrl: "https://image.tmdb.org/t/p/w500/op.jpg", streamUrl: "https://cdn.example/opp.m3u8" },
      { id: "intl_3", title: "Spider-Man: No Way Home", genre: "Action, Adventure", year: "2021", rating: "8.2", posterUrl: "https://image.tmdb.org/t/p/w500/sm.jpg", streamUrl: "https://cdn.example/sm.m3u8" },
      { id: "intl_4", title: "The Batman", genre: "Action, Crime", year: "2022", rating: "7.9", posterUrl: "https://image.tmdb.org/t/p/w500/bt.jpg", streamUrl: "https://cdn.example/bat.m3u8" },
      { id: "intl_5", title: "John Wick: Chapter 4", genre: "Action, Thriller", year: "2023", rating: "7.8", posterUrl: "https://image.tmdb.org/t/p/w500/jw.jpg", streamUrl: "https://cdn.example/jw4.m3u8" },
    ];
    const catalogSvc = createCatalogService({
      fetchImpl: async (url) => {
        if (String(url) === APP_IDENTITY.cdnCatalogUrl) {
          return {
            ok: true,
            json: async () => ({ movies: mockIntlMovies }),
          };
        }
        throw new Error("offline_test");
      },
      store,
    });
    const { catalog, channels } = await catalogSvc.syncAll({ force: true });
    const shortTvItems = catalog.filter((i) => i.type === "short_tv" || i.isShortTv);
    assert.ok(shortTvItems.length >= 4, `Expected >= 4 guaranteed Short TV items, got ${shortTvItems.length}`);

    const shelves = catalogSvc.buildHomeShelves(catalog, channels, [], "TZ");
    assert.ok(Array.isArray(shelves.topTenTrending) && shelves.topTenTrending.length >= 4, "Top 10 Trending shelf must populate");
    assert.ok(Array.isArray(shelves.actionAndThriller), "Action & Thriller shelf must exist");

    // 2. Upgraded search with genre/year/sort + availableGenres
    const searchAll = await catalogSvc.searchCatalog({
      query: "a",
      filter: "all",
      sortBy: "rating",
      includeRemote: false,
    });
    assert.ok(Array.isArray(searchAll.availableGenres) && searchAll.availableGenres.length > 0, "availableGenres must be returned");

    const searchYear = await catalogSvc.searchCatalog({
      query: "a",
      filter: "all",
      year: "2020s",
      sortBy: "newest",
      includeRemote: false,
    });
    assert.ok(Array.isArray(searchYear.results), "searchCatalog must return results array");

    // 3. Batch season download + pauseAllActive / resumeAllPaused / retryAllFailed / clearCompleted
    const batchDlDir = path.join(dir, "dl");
    fs.mkdirSync(batchDlDir, { recursive: true });
    store.updateSettings({ downloadFolder: batchDlDir });
    const dm = createDownloadManager({
      store,
      fetchImpl: async () => {
        throw new Error("simulated_network_offline");
      },
    });
    const batchRes = await dm.startBatchDownload([
      {
        id: "ep_batch_1",
        title: "Test Series - S1E1",
        streamUrl: "https://example.invalid/s1e1.mp4",
        type: "series",
        episodeTitle: "Episode 1",
      },
      {
        id: "ep_batch_2",
        title: "Test Series - S1E2",
        streamUrl: "https://example.invalid/s1e2.mp4",
        type: "series",
        episodeTitle: "Episode 2",
      },
    ]);
    assert.equal(batchRes.ok, true);
    assert.equal(batchRes.startedCount, 2);

    const pauseRes = dm.pauseAllActive();
    assert.equal(pauseRes.ok, true);
    const retryRes = dm.retryAllFailed();
    assert.equal(retryRes.ok, true);
    const resumeRes = dm.resumeAllPaused();
    assert.equal(resumeRes.ok, true);
    const clearRes = dm.clearCompleted();
    assert.equal(clearRes.ok, true);
    dm.pauseAllActive();
    await new Promise((r) => setTimeout(r, 40));

    // 4. Desktop player contains automatic backup stream failover + startup stall watchdog
    const playerSrc = fs.readFileSync(
      path.join(__dirname, "..", "src", "renderer", "components", "player.js"),
      "utf8"
    );
    assert.match(playerSrc, /tryAutomaticFailover/);
    assert.match(playerSrc, /failedSourceUrls/);
    assert.match(playerSrc, /startupStallTimer/);
  } finally {
    safeRmDir(dir);
  }
});

test("17. Global Celebration Engine: Countries, Occasions, Safe Personalization, Auto-Restoration, Timed Free Access Expiry, Admin Isolation & Cross-Platform UI", async () => {
  const {
    createCelebrationService,
    FALLBACK_USER_NAME,
    resolvePersonalizedName,
    computeGregorianEaster,
  } = require("../src/main/celebrationService");

  const dir = makeTempDir("neliplay-celebration17-");
  const dispatchedNotifs = [];

  try {
    // 1. Official NeliPlay N logo assets embedded cleanly on BOTH Android & Desktop
    assert.ok(
      fs.existsSync(path.join(__dirname, "..", "assets", "neliplay-logo.jpg")),
      "Desktop official NeliPlay logo must exist"
    );
    assert.ok(
      fs.existsSync(
        path.join(__dirname, "..", "..", "app", "src", "main", "res", "drawable", "neli_brand_logo_official.jpg")
      ),
      "Android official NeliPlay logo drawable must exist"
    );

    // 2. Personalization safety: NEVER uses email; falls back strictly to "Dear NeliPlay User"
    assert.equal(resolvePersonalizedName({ displayName: "Baynith M", email: "baynith1@gmail.com" }), "Baynith");
    assert.equal(resolvePersonalizedName({ displayName: "user@example.com", email: "user@example.com" }), FALLBACK_USER_NAME);
    assert.equal(resolvePersonalizedName({ displayName: "", email: "no-name@example.com" }), FALLBACK_USER_NAME);
    assert.equal(resolvePersonalizedName(null), FALLBACK_USER_NAME);

    // 3. Gregorian Easter accuracy check
    assert.deepEqual(computeGregorianEaster(2026), { year: 2026, month: 4, day: 5 });
    assert.deepEqual(computeGregorianEaster(2027), { year: 2027, month: 3, day: 28 });

    const mockNotificationService = {
      notify(payload) {
        dispatchedNotifs.push(payload);
        return { sent: true, record: payload };
      },
    };
    const mockCatalogService = {
      getCachedCatalog: () => [
        { id: "m1", title: "Swahili Family Adventure", genre: "Family, Swahili", isAdult: false, posterUrl: "https://example.com/p1.jpg" },
        { id: "adult_99", title: "Midnight Restricted", genre: "18+", isAdult: true, posterUrl: "https://example.com/p2.jpg" },
      ],
    };

    const svc = createCelebrationService({
      userDataDir: dir,
      locationService: { getCurrentRegion: () => ({ countryCode: "TZ", countryName: "Tanzania", source: "geoip" }) },
      catalogService: mockCatalogService,
      notificationService: mockNotificationService,
      fetchImpl: async () => {
        throw new Error("offline_test");
      },
    });

    // 4. Unauthorized user MUST NOT access Admin Celebration Studio or Simulator
    svc.setUser({ displayName: "Regular Viewer", email: "viewer@example.com", provider: "google" });
    assert.equal(svc.isAdminUser(), false);
    assert.throws(() => svc.getAdminStudioData(), /Unauthorized/);
    assert.throws(() => svc.adminUpsertPromotion({ title: "Illegal Promo", durationHours: 24 }), /Unauthorized/);

    // 5. Authorized Admin can run isolated Testing Simulator across countries & occasions without altering real state
    svc.setUser({ displayName: "Baynith", email: "baynith1@gmail.com", provider: "google" });
    assert.equal(svc.isAdminUser(), true);

    const countryOccasionChecks = [
      { cc: "TZ", y: 2026, m: 12, d: 25, expectId: "christmas", expectTheme: "christmas" },
      { cc: "US", y: 2026, m: 1, d: 1, expectId: "new_year", expectTheme: "new_year" },
      { cc: "SA", y: 2026, m: 3, d: 20, expectId: "eid_al_fitr", expectTheme: "eid" },
      { cc: "TZ", y: 2026, m: 5, d: 27, expectId: "eid_al_adha", expectTheme: "eid" },
      { cc: "GB", y: 2026, m: 4, d: 5, expectId: "easter", expectTheme: "easter" },
      { cc: "TZ", y: 2026, m: 12, d: 9, expectId: "tz_independence", expectTheme: "tz_national" },
      { cc: "KE", y: 2026, m: 6, d: 1, expectId: "ke_madaraka", expectTheme: "ke_national" },
      { cc: "UG", y: 2026, m: 10, d: 9, expectId: "ug_independence", expectTheme: "ug_national" },
      { cc: "IN", y: 2026, m: 11, d: 8, expectId: "in_diwali", expectTheme: "diwali" },
      { cc: "CN", y: 2026, m: 2, d: 17, expectId: "lunar_new_year", expectTheme: "lunar_ny" },
      { cc: "US", y: 2026, m: 11, d: 26, expectId: "us_thanksgiving", expectTheme: "thanksgiving" },
      { cc: "TZ", y: 2026, m: 2, d: 14, expectId: "valentines_day", expectTheme: "valentines" },
    ];

    for (const check of countryOccasionChecks) {
      const sim = svc.adminStartSimulation({
        countryCode: check.cc,
        year: check.y,
        month: check.m,
        day: check.d,
        simulatedName: "Baynith",
        includeSampleFreePromo: true,
      });
      assert.equal(sim.activeWindow?.event?.id, check.expectId, `Expected ${check.expectId} for ${check.cc} ${check.y}-${check.m}-${check.d}`);
      assert.equal(sim.effectiveThemeId, check.expectTheme);
      assert.equal(sim.effectiveLogoId, check.expectTheme);
      assert.ok(sim.greetingTitle.includes("Baynith"), "Greeting must personalize name");
      assert.equal(sim.recommendedItem?.id, "m1", "Recommendation must pick real non-adult catalog item");
    }

    // 6. Simulator Preview Isolation: simulated free promo NEVER leaks into real authorization!
    assert.equal(svc.hasActiveFreeCelebrationAccess("ALL"), false, "Simulator promo must never activate real free access");

    // 7. Automatic Original Theme & Logo Restoration on a normal non-holiday day
    const normalDay = svc.adminStartSimulation({
      countryCode: "TZ",
      year: 2026,
      month: 7,
      day: 15,
      userMode: "guest",
    });
    assert.equal(normalDay.activeWindow, null);
    assert.equal(normalDay.effectiveThemeId, "default");
    assert.equal(normalDay.effectiveLogoId, "default");
    assert.equal(normalDay.isOriginalBrandRestored, true);
    assert.equal(normalDay.personalizedUserName, FALLBACK_USER_NAME);

    // 8. Separate Country & Timezone: TZ user traveling in America/New_York still sees TZ holidays using local timezone date
    const tzInNy = svc.adminStartSimulation({
      countryCode: "TZ",
      timeZone: "America/New_York",
      year: 2026,
      month: 12,
      day: 9,
      simulatedName: "Amina",
    });
    assert.equal(tzInNy.profile.confirmedCountryCode, "TZ");
    assert.equal(tzInNy.profile.timeZone, "America/New_York");
    assert.equal(tzInNy.activeWindow?.event?.id, "tz_independence");
    svc.adminStopSimulation();

    // 9. Temporary Free Celebration Access with Trusted Server Time & Automatic Expiration
    const baseServerMs = Date.UTC(2026, 11, 25, 10, 0, 0);
    svc.setTrustedServerTimeForTesting(baseServerMs);
    const published = svc.adminUpsertPromotion({
      title: "Christmas Free Access",
      durationHours: 2,
      countries: ["TZ"],
    });
    assert.equal(published.state.hasFreeCelebrationAccess, true);
    assert.equal(svc.hasActiveFreeCelebrationAccess("ALL", baseServerMs + 30 * 60_000), true);
    // Advance trusted server time past 2-hour expiry -> access MUST automatically expire!
    assert.equal(svc.hasActiveFreeCelebrationAccess("ALL", baseServerMs + 2 * 3_600_000 + 1000), false);

    // 10. Duplicate notification prevention for same holiday occurrence
    svc.evaluateNow({ nowMsOverride: baseServerMs, notifyIfDue: true });
    svc.evaluateNow({ nowMsOverride: baseServerMs + 5000, notifyIfDue: true });
    assert.equal(dispatchedNotifs.length, 1, "Same holiday occurrence must never notify twice");

    // 11. Platform-specific popup & Android TV zero-login structural verification
    const androidPopupsSrc = fs.readFileSync(
      path.join(__dirname, "..", "..", "app", "src", "main", "java", "com", "example", "celebration", "NeliCelebrationPopups.kt"),
      "utf8"
    );
    assert.match(androidPopupsSrc, /mobile_celebration_close_x/, "Android Mobile popup must have top-right X close button");
    assert.match(androidPopupsSrc, /tv_celebration_close_btn/, "Android TV popup must have dedicated D-pad CLOSE button below content");

    const desktopCelebrationUiSrc = fs.readFileSync(
      path.join(__dirname, "..", "src", "renderer", "components", "celebrationUi.js"),
      "utf8"
    );
    assert.match(desktopCelebrationUiSrc, /celebration-close-x-btn/, "Windows Desktop popup must have top-right X close button");
    assert.doesNotMatch(desktopCelebrationUiSrc, /\.innerHTML\s*=/, "Desktop celebration UI must never use innerHTML");
  } finally {
    safeRmDir(dir);
  }
});

test("18. PC Redesign, Live TV Switch Fix, Football Analytics, Private Downloads, Crash Recovery, Image Optimization & Branded Polish", async () => {
  const { createFootballService } = require("../src/main/footballService");
  const { optimizeImageUrl } = require("../src/renderer/utils/dom");

  // 1. Official Windows icon + signAndEditExecutable enabled
  const pkg = JSON.parse(fs.readFileSync(path.join(__dirname, "..", "package.json"), "utf8"));
  assert.equal(pkg.version, "1.0.0");
  assert.equal(pkg.build.win.signAndEditExecutable, true);
  assert.equal(pkg.build.win.icon, "build/icon.ico");
  assert.ok(fs.existsSync(path.join(__dirname, "..", "build", "icon.ico")), "Windows icon.ico must exist");

  // 2. Favorites & Saved removal persistence + Crash Recovery snapshot & clean exit
  const dir = makeTempDir("neliplay-v18-");
  try {
    const store = createSecureStore({ userDataDir: dir });
    store.toggleFavorite({ id: "mov_1", title: "Dune Part Two", type: "movie" });
    store.toggleSaved({ id: "mov_2", title: "Oppenheimer", type: "movie" });
    assert.equal(store.getLibrary().favorites.length, 1);
    assert.equal(store.getLibrary().saved.length, 1);

    // Explicit removal persists across fresh store instance
    store.removeFavorite("mov_1");
    store.removeSaved("mov_2");
    const reloadedStore = createSecureStore({ userDataDir: dir });
    assert.equal(reloadedStore.getLibrary().favorites.length, 0);
    assert.equal(reloadedStore.getLibrary().saved.length, 0);

    // Crash recovery: dirty snapshot restores on next launch, cleanExit clears recovery need
    store.saveCrashRecoverySnapshot({
      route: "movies",
      playback: {
        item: { id: "mov_9", title: "Inception", streamUrl: "https://cdn.example/inc.mp4" },
        positionSec: 345,
        durationSec: 7200,
      },
    });
    const dirtySnap = store.getCrashRecoverySnapshot();
    assert.equal(dirtySnap.cleanExit, false);
    assert.equal(dirtySnap.route, "movies");
    assert.equal(dirtySnap.playback.positionSec, 345);

    store.markCleanExit();
    assert.equal(store.getCrashRecoverySnapshot().cleanExit, true);

    // 3. Private Offline Downloads: rejects encrypted HLS (#EXT-X-KEY) & saves inside offline_media
    const dm = createDownloadManager({
      store,
      fetchImpl: async (url) => {
        if (String(url).includes("drm.m3u8")) {
          return {
            ok: true,
            status: 200,
            headers: new Map(),
            text: async () => "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"https://key.test/k\"\n#EXTINF:6,\nseg1.ts\n",
          };
        }
        return { ok: false, status: 404, headers: new Map(), text: async () => "" };
      },
    });
    const drmRes = await dm.startDownload({
      id: "drm_hls_test",
      title: "Protected Stream",
      streamUrl: "https://cdn.example/drm.m3u8",
      downloadEnabled: true,
    });
    assert.equal(drmRes.ok, true);
    let drmRow = null;
    for (let i = 0; i < 30; i += 1) {
      drmRow = dm.listDownloads().find((d) => d.id === "drm_hls_test");
      if (drmRow && drmRow.status === "failed") break;
      await new Promise((r) => setTimeout(r, 40));
    }
    assert.equal(drmRow.status, "failed");
    assert.match(String(drmRow.statusNote || drmRow.error || ""), /encrypted|protected|DRM/i);

    // 4. Football Service: scoreboard, standings, analytics & universal search
    const footballSvc = createFootballService({
      fetchImpl: async (url) => {
        const u = String(url);
        if (u.includes("/scoreboard")) {
          return {
            ok: true,
            json: async () => ({
              events: [
                {
                  id: "ev_100",
                  date: "2026-12-31T15:00Z",
                  competitions: [
                    {
                      status: { type: { state: "post", shortDetail: "FT" } },
                      competitors: [
                        { homeAway: "home", score: "2", team: { id: "359", displayName: "Arsenal", abbreviation: "ARS", logo: "https://img/ars.png" } },
                        { homeAway: "away", score: "1", team: { id: "363", displayName: "Chelsea", abbreviation: "CHE", logo: "https://img/che.png" } },
                      ],
                    },
                  ],
                },
              ],
            }),
          };
        }
        if (u.includes("/common/v3/search")) {
          return {
            ok: true,
            json: async () => ({
              items: [
                { id: "359", type: "team", sport: "soccer", displayName: "Arsenal", defaultLeagueSlug: "eng.1" },
                { id: "9001", type: "player", sport: "soccer", displayName: "Bukayo Saka", team: { displayName: "Arsenal", id: "359" } },
              ],
            }),
          };
        }
        return { ok: true, json: async () => ({}) };
      },
    });
    const scores = await footballSvc.getScoreboard({ leagueCode: "eng.1", force: true });
    assert.equal(scores.completed.length, 1);
    assert.equal(scores.completed[0].home.name, "Arsenal");
    const fSearch = await footballSvc.searchFootball({ query: "Arsenal" });
    assert.ok(fSearch.matches.length >= 1);
    assert.ok(fSearch.teams.some((t) => t.name === "Arsenal"));
    assert.ok(fSearch.players.some((p) => p.name === "Bukayo Saka"));

    // 5. Image Optimization rewrites TMDB /original to bandwidth-friendly sizes
    assert.equal(
      optimizeImageUrl("https://image.tmdb.org/t/p/original/abc.jpg", "poster"),
      "https://image.tmdb.org/t/p/w342/abc.jpg"
    );
    assert.equal(
      optimizeImageUrl("https://image.tmdb.org/t/p/original/abc.jpg", "backdrop"),
      "https://image.tmdb.org/t/p/w780/abc.jpg"
    );
    assert.equal(
      optimizeImageUrl("https://image.tmdb.org/t/p/original/abc.jpg", "thumb"),
      "https://image.tmdb.org/t/p/w185/abc.jpg"
    );

    // 6. NeliPlay Branded Windows Notifications (no double prefix)
    const sentNotifs = [];
    class BrandedFakeNotif {
      static isSupported() { return true; }
      constructor(opts) { this.opts = opts; }
      on() {}
      show() { sentNotifs.push(this.opts); }
    }
    const notifSvc = createNotificationService({ store, NotificationCtor: BrandedFakeNotif });
    notifSvc.notify({ kind: "system", title: "Ready to Watch", body: "Catalog synced" });
    assert.equal(sentNotifs[0].title, "NeliPlay — Ready to Watch");
    assert.equal(sentNotifs[0].subtitle, "NeliPlay Desktop");

    // 7. Player Live TV switching fix, Audio Tracks, Connection Recovery & Keyboard Shortcuts audit
    const playerSrc = fs.readFileSync(path.join(__dirname, "..", "src", "renderer", "components", "player.js"), "utf8");
    assert.match(playerSrc, /activeLoadAbort\.abort\(\)/);
    assert.match(playerSrc, /returnToPreviousChannel/);
    assert.match(playerSrc, /availableAudioTracks/);
    assert.match(playerSrc, /startNetworkRecovery/);
    assert.match(playerSrc, /Resuming from/);
    assert.match(playerSrc, /speed-quick-btn/);

    // 8. Branded empty states in Library
    const libSrc = fs.readFileSync(path.join(__dirname, "..", "src", "renderer", "pages", "libraryPage.js"), "utf8");
    assert.match(libSrc, /createBrandedEmptyState/);
    assert.match(libSrc, /empty-state-medallion/);
  } finally {
    safeRmDir(dir);
  }
});





