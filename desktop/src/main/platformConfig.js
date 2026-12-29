const fs = require("fs");
const path = require("path");

const APP_IDENTITY = Object.freeze({
  platform: "windows_pc",
  platformLabel: "Windows PC",
  appName: "NeliPlay",
  appUserModelId: "com.nelitv.neliplay.desktop",
  executableName: "NeliPlay.exe",
  tagline: "Your Home of Swahili Entertainment.",
  version: "5.9.3",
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
    "https://neliplay-catalog.aibaynith.workers.dev/catalog.json",
  globalLinkBaseUrl:
    (process.env.GLOBAL_LINK_BASE_URL || "https://global-link-ai-driver.ai.studio").replace(/\/+$/, ""),
  globalLinkCanonicalUrl: "https://global-link-ai-driver-249233555383.europe-west2.run.app",
  globalLinkOpenApiUrl: "https://global-link-ai-driver.ai.studio/api/v1/openapi.json",
  hongniuEndpoints: [
    "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/",
    "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
  ],
});

function resolveRepoRoot() {
  return path.resolve(__dirname, "..", "..", "..");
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

function readJsonFileSafe(filePath) {
  if (!filePath || !fs.existsSync(filePath)) return null;
  try {
    return JSON.parse(fs.readFileSync(filePath, "utf8"));
  } catch {
    return null;
  }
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
  resolveRepoRoot,
  resolveResourceFile,
  readJsonFileSafe,
  loadFirebaseClientConfig,
  getCdnBaseUrl,
  getBundledCatalogPaths,
};
