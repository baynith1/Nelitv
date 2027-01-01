const fs = require("fs");
const path = require("path");

function resolveRepoRoot() {
  return path.resolve(__dirname, "..", "..", "..");
}

function resolveDesktopRoot() {
  return path.resolve(__dirname, "..", "..");
}

/**
 * Zero-dependency `.env` loader for Electron Main Process.
 * Reads `desktop/.env` and root `.env` without overriding variables already injected by the OS/CI.
 * Secrets stay strictly inside Main Process memory and are never exposed to the Renderer.
 */
function parseAndLoadEnvFile(filePath) {
  if (!filePath || !fs.existsSync(filePath)) return 0;
  let loaded = 0;
  try {
    const raw = fs.readFileSync(filePath, "utf8");
    for (const line of raw.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith("#")) continue;
      const eqIdx = trimmed.indexOf("=");
      if (eqIdx <= 0) continue;
      const key = trimmed.slice(0, eqIdx).trim();
      if (!/^[A-Z0-9_]+$/i.test(key)) continue;
      let val = trimmed.slice(eqIdx + 1).trim();
      if (
        (val.startsWith('"') && val.endsWith('"')) ||
        (val.startsWith("'") && val.endsWith("'"))
      ) {
        val = val.slice(1, -1);
      }
      if (val && (process.env[key] === undefined || process.env[key] === "")) {
        process.env[key] = val;
        loaded += 1;
      }
    }
  } catch {
    // Ignore unreadable .env files safely
  }
  return loaded;
}

function loadDesktopEnv() {
  const candidates = [
    path.join(resolveDesktopRoot(), ".env"),
    path.join(resolveRepoRoot(), ".env"),
  ];
  if (process.resourcesPath) {
    candidates.unshift(path.join(process.resourcesPath, "config", ".env"));
  }
  let count = 0;
  for (const candidate of candidates) {
    count += parseAndLoadEnvFile(candidate);
  }
  return count;
}

// Automatically hydrate Main Process environment before building APP_IDENTITY
loadDesktopEnv();

function readJsonFileSafe(filePath) {
  if (!filePath || !fs.existsSync(filePath)) return null;
  try {
    return JSON.parse(fs.readFileSync(filePath, "utf8"));
  } catch {
    return null;
  }
}

function resolveResourceFile(relativeFromRepo, packagedRelative) {
  if (process.resourcesPath) {
    const packagedPath = path.join(process.resourcesPath, packagedRelative);
    if (fs.existsSync(packagedPath)) {
      return packagedPath;
    }
  }
  const repoPath = path.join(resolveRepoRoot(), relativeFromRepo);
  if (fs.existsSync(repoPath)) {
    return repoPath;
  }
  return null;
}

function loadRuntimeConfig() {
  const cfgPath =
    resolveResourceFile(
      path.join("desktop", "build", "runtime-config.json"),
      path.join("config", "runtime-config.json")
    ) || null;
  return readJsonFileSafe(cfgPath) || {};
}

const RUNTIME_CONFIG = loadRuntimeConfig();

const APP_IDENTITY = Object.freeze({
  platform: "windows_pc",
  platformLabel: "Windows PC",
  appName: "NeliPlay",
  appUserModelId: "com.nelitv.neliplay.desktop",
  executableName: "NeliPlay.exe",
  tagline: "Your Home of Entertainment.",
  // Independent Windows Desktop semantic version (strictly separated from Android v6.x releases)
  version: "1.1.0",
  releaseChannel: "windows",
  windowsReleaseTagPrefixes: Object.freeze(["win-v", "desktop-v", "pc-v"]),
  pcExcludeSwahiliMovies: true,
  adsEnabled: false, // PC app is strictly ad-free
  forceUpdateEnabled: false, // Force update popup is Android TV / Mobile only; PC uses its own updater
  githubOwner: "baynith1",
  githubRepo: "Nelitv",
  githubReleasesApiUrl: "https://api.github.com/repos/baynith1/Nelitv/releases",
  githubLatestReleaseApiUrl: "https://api.github.com/repos/baynith1/Nelitv/releases/latest",
  githubChannelsRawUrl: "https://raw.githubusercontent.com/baynith1/Nelitv/refs/heads/main/channels.json",
  githubCdnTokenRawUrl: "https://raw.githubusercontent.com/baynith1/Nelitv/refs/heads/main/cdn-token.json",
  webBackendConfigUrls: [
    "https://nelitv.web.app/api/app-config.json",
    "https://nelitv.web.app/app-config.json",
  ],
  officialWebsiteUrl: "https://nelitv.online",
  supabaseUrl: process.env.NELIPLAY_SUPABASE_URL || "https://qqwlekumeltrdfvutmmt.supabase.co",
  // Public Supabase publishable key (client-safe; never uses service_role key on desktop)
  supabasePublishableKey:
    process.env.NELIPLAY_SUPABASE_PUBLISHABLE_KEY ||
    "sb_publishable_RU9QIfJMuQzk_w4eJRGiKA_akpI_o7S",
  cdnCatalogUrl:
    process.env.NELIPLAY_CDN_CATALOG_URL ||
    RUNTIME_CONFIG.cdnCatalogUrl ||
    "https://neliplay-catalog.aibaynith.workers.dev/catalog.json",
  hongniuEndpoints: [
    "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/",
    "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
  ],
});

/**
 * Loads TMDB metadata configuration strictly inside Electron Main Process.
 * Supports:
 * 1. Backend proxy (`NELIPLAY_CATALOG_API_BASE` -> `/api/v1/tmdb/...`) — recommended for production builds.
 * 2. Direct TMDB v3 API key (`TMDB_API_KEY` or `TMDB_READ_ACCESS_TOKEN` from `.env` / host environment).
 * Never returns keys to renderer IPC.
 */
function loadTmdbConfig() {
  const rawKey = String(process.env.TMDB_API_KEY || "").trim();
  const isPlaceholder =
    !rawKey ||
    /^your[_-]?tmdb/i.test(rawKey) ||
    rawKey === "CHANGE_ME" ||
    rawKey.length < 12;
  const apiKey = isPlaceholder ? "" : rawKey;
  const readToken = String(process.env.TMDB_READ_ACCESS_TOKEN || "").trim();
  const proxyBaseUrl = String(
    process.env.NELIPLAY_CATALOG_API_BASE || RUNTIME_CONFIG.catalogApiBase || ""
  )
    .trim()
    .replace(/\/+$/, "");

  const mode = proxyBaseUrl
    ? "backend_proxy"
    : readToken
    ? "tmdb_bearer"
    : apiKey
    ? "tmdb_api_key"
    : "unconfigured";

  return {
    apiKey,
    readToken,
    proxyBaseUrl,
    mode,
    isConfigured: mode !== "unconfigured",
    imageBaseUrl: "https://image.tmdb.org/t/p",
  };
}

/**
 * Loads the shared NeliPlay Firebase project configuration (`neliplay`) directly from
 * the repository's existing `app/google-services.json` (or packaged resource) so PC, Mobile,
 * and TV authenticate against the exact same account database with zero hardcoded credentials.
 */
function loadFirebaseClientConfig() {
  const gsPath =
    resolveResourceFile(
      path.join("app", "google-services.json"),
      path.join("config", "google-services.json")
    ) ||
    resolveResourceFile(
      path.join("desktop", "build", "google-services.json"),
      path.join("config", "google-services.json")
    );
  const parsed = readJsonFileSafe(gsPath);
  const projectInfo = parsed?.project_info || {};
  const clients = Array.isArray(parsed?.client) ? parsed.client : [];
  const primaryClient =
    clients.find((c) => c?.client_info?.android_client_info?.package_name === "com.nelitv.app") ||
    clients[0] ||
    {};

  const apiKey =
    (process.env.FIREBASE_API_KEY &&
      process.env.FIREBASE_API_KEY !== "YOUR_FIREBASE_API_KEY" &&
      process.env.FIREBASE_API_KEY.trim()) ||
    primaryClient?.api_key?.[0]?.current_key ||
    "";

  const webOAuthClient =
    (primaryClient?.oauth_client || []).find((o) => Number(o.client_type) === 3) ||
    (primaryClient?.services?.appinvite_service?.other_platform_oauth_client || []).find(
      (o) => Number(o.client_type) === 3
    );

  // Desktop OAuth 2.0 Client ID (Google Cloud Console -> OAuth 2.0 Client ID -> Type: Desktop app).
  // Never embeds any client secret; PKCE S256 is used for desktop loopback auth.
  const desktopGoogleClientId = (process.env.NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID || "").trim();
  const webGoogleClientId = webOAuthClient?.client_id || "";

  return {
    projectId: projectInfo.project_id || "neliplay",
    projectNumber: projectInfo.project_number || "39702563643",
    databaseUrl: projectInfo.firebase_url || "https://neliplay-default-rtdb.firebaseio.com",
    storageBucket: projectInfo.storage_bucket || "neliplay.firebasestorage.app",
    apiKey,
    desktopGoogleClientId,
    webGoogleClientId,
  };
}

function getCdnBaseUrl() {
  const url = APP_IDENTITY.cdnCatalogUrl.trim();
  const idx = url.toLowerCase().indexOf("/catalog.json");
  return idx > 0 ? url.slice(0, idx).replace(/\/+$/, "") : url.replace(/\/+$/, "");
}

function getBundledCatalogPaths() {
  return {
    moviesPath: resolveResourceFile("movie.json", path.join("catalog", "movie.json")),
    seriesPath: resolveResourceFile("series.json", path.join("catalog", "series.json")),
    channelsPath: resolveResourceFile("channels.json", path.join("catalog", "channels.json")),
    cdnTokenPath: resolveResourceFile("cdn-token.json", path.join("catalog", "cdn-token.json")),
  };
}

module.exports = {
  APP_IDENTITY,
  loadDesktopEnv,
  parseAndLoadEnvFile,
  loadRuntimeConfig,
  loadTmdbConfig,
  resolveRepoRoot,
  resolveDesktopRoot,
  resolveResourceFile,
  readJsonFileSafe,
  loadFirebaseClientConfig,
  getCdnBaseUrl,
  getBundledCatalogPaths,
};
