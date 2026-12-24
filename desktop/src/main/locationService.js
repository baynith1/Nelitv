const { execFile } = require("child_process");

/**
 * Mirrors NeliPlay's exact existing regional content distribution rules
 * from `app/src/main/java/com/example/data/UserLocationManager.kt`:
 * - Swahili narrated content priority/availability: Tanzania (TZ) & Kenya (KE)
 * - Azam TV live channels: Tanzania (TZ) ONLY
 * - Regional country affinity ranking for Home & Movies without inventing new restrictions
 */
const SWAHILI_ALLOWED_COUNTRIES = new Set(["TZ", "KE"]);
const ENGLISH_MARKETS = new Set(["US", "GB", "CA", "AU", "NZ"]);

const SUPPORTED_COUNTRIES = Object.freeze([
  { code: "TZ", name: "Tanzania", region: "East Africa" },
  { code: "KE", name: "Kenya", region: "East Africa" },
  { code: "UG", name: "Uganda", region: "East Africa" },
  { code: "RW", name: "Rwanda", region: "East Africa" },
  { code: "BI", name: "Burundi", region: "East Africa" },
  { code: "CD", name: "DR Congo", region: "Central Africa" },
  { code: "NG", name: "Nigeria", region: "West Africa" },
  { code: "ZA", name: "South Africa", region: "Southern Africa" },
  { code: "US", name: "United States", region: "North America" },
  { code: "GB", name: "United Kingdom", region: "Europe" },
  { code: "CA", name: "Canada", region: "North America" },
  { code: "AU", name: "Australia", region: "Oceania" },
  { code: "NZ", name: "New Zealand", region: "Oceania" },
  { code: "IN", name: "India", region: "Asia" },
  { code: "KR", name: "South Korea", region: "Asia" },
  { code: "JP", name: "Japan", region: "Asia" },
  { code: "CN", name: "China", region: "Asia" },
  { code: "FR", name: "France", region: "Europe" },
  { code: "DE", name: "Germany", region: "Europe" },
  { code: "ES", name: "Spain", region: "Europe" },
  { code: "IT", name: "Italy", region: "Europe" },
  { code: "BR", name: "Brazil", region: "South America" },
  { code: "TR", name: "Turkey", region: "Europe / Asia" },
  { code: "AE", name: "United Arab Emirates", region: "Middle East" },
]);

const COUNTRY_NAMES = Object.fromEntries(SUPPORTED_COUNTRIES.map((c) => [c.code, c.name]));
const COUNTRY_REGIONS = Object.fromEntries(SUPPORTED_COUNTRIES.map((c) => [c.code, c.region]));

const COUNTRY_ALIASES = {
  US: ["united states", "usa", "us", "america", "hollywood", "美国", "欧美"],
  GB: ["united kingdom", "uk", "britain", "england", "英国"],
  CA: ["canada", "加拿大"],
  AU: ["australia", "澳大利亚"],
  NZ: ["new zealand", "新西兰"],
  TZ: ["tanzania", "bongo", "swahili"],
  KE: ["kenya", "swahili"],
  NG: ["nigeria", "nollywood"],
  ZA: ["south africa"],
  IN: ["india", "bollywood", "印度"],
  KR: ["south korea", "korea", "韩国"],
  JP: ["japan", "日本"],
  CN: ["china", "中国"],
  FR: ["france", "法国"],
  DE: ["germany", "德国"],
};

const TZ_CHANNEL_MARKERS = [
  "azam",
  "sinema zetu",
  "utv",
  "zbc",
  "wasafi",
  "crown tv",
  "kix",
];

function isValidIsoCode(code) {
  return /^[A-Z]{2}$/.test(String(code || "").trim().toUpperCase()) && !["XX", "T1"].includes(String(code || "").toUpperCase());
}

function buildRegionInfo(countryCode, source = "fallback", extra = {}) {
  const code = isValidIsoCode(countryCode) ? String(countryCode).trim().toUpperCase() : "US";
  return {
    countryCode: code,
    countryName: COUNTRY_NAMES[code] || code,
    regionName: COUNTRY_REGIONS[code] || "International",
    isTanzania: code === "TZ",
    isSwahiliRegion: SWAHILI_ALLOWED_COUNTRIES.has(code),
    source, // "windows_location" | "geoip" | "manual" | "timezone_locale" | "cache"
    windowsLocationAvailable: Boolean(extra.windowsLocationAvailable),
    permissionDenied: Boolean(extra.permissionDenied),
    resolvedAtMs: Date.now(),
  };
}

function resolveTimezoneOrLocaleFallback() {
  try {
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone || "";
    const tzMap = {
      "Africa/Dar_es_Salaam": "TZ",
      "Africa/Nairobi": "KE",
      "Africa/Kampala": "UG",
      "Africa/Kigali": "RW",
      "Africa/Bujumbura": "BI",
      "Africa/Lagos": "NG",
      "Africa/Johannesburg": "ZA",
    };
    if (tzMap[tz]) return tzMap[tz];

    const locale = Intl.DateTimeFormat().resolvedOptions().locale || "";
    const parts = locale.split(/[-_]/);
    const maybeRegion = parts.find((p) => p.length === 2 && /^[A-Za-z]{2}$/.test(p));
    if (maybeRegion && isValidIsoCode(maybeRegion.toUpperCase())) {
      return maybeRegion.toUpperCase();
    }
  } catch {
    // ignore
  }
  return "US";
}

/**
 * Checks whether a Live TV channel is an Azam/Tanzania-restricted channel
 * (matching UserLocationManager.kt: Azam TV channels are TZ-only).
 */
function isTanzaniaRestrictedChannel(channel) {
  const name = String(channel?.name || channel?.title || "").toLowerCase();
  const url = String(channel?.streamUrl || "").toLowerCase();
  return (
    TZ_CHANNEL_MARKERS.some((m) => name.includes(m)) ||
    url.includes("afrostream-cdn-relay") ||
    url.includes("/azam")
  );
}

/**
 * Applies existing NeliPlay regional content distribution rules to Live TV channels.
 */
function filterChannelsForRegion(channels, regionInfo) {
  const list = Array.isArray(channels) ? channels : [];
  if (!regionInfo || regionInfo.isTanzania) {
    return list;
  }
  // Outside Tanzania: hide TZ-only Azam channels (matches Android UserLocationManager)
  return list.filter((ch) => !isTanzaniaRestrictedChannel(ch));
}

function matchesCountry(item, countryCode) {
  const code = String(countryCode || "").toUpperCase();
  if (!isValidIsoCode(code)) return false;
  const aliases = COUNTRY_ALIASES[code] || [code.toLowerCase(), (COUNTRY_NAMES[code] || "").toLowerCase()];
  const haystack = `${item.country || ""} ${item.language || ""} ${item.genre || ""}`.toLowerCase();
  return aliases.some((a) => a && haystack.includes(a));
}

function countryAffinityScore(item, countryCode) {
  const code = String(countryCode || "").toUpperCase();
  if (!isValidIsoCode(code)) return 0;
  if (SWAHILI_ALLOWED_COUNTRIES.has(code) && item.narrated) return 140;
  if (matchesCountry(item, code)) return 120;
  if (ENGLISH_MARKETS.has(code) && !item.narrated) return 35;
  return 0;
}

/**
 * Prioritizes catalog titles by regional affinity while preserving existing NeliPlay rules
 * (Swahili narrated titles shown for TZ/KE; country-matched titles first elsewhere).
 */
function applyRegionalCatalogRules(items, regionInfo) {
  const list = Array.isArray(items) ? items : [];
  const code = regionInfo?.countryCode || "US";
  const isSwahiliRegion = Boolean(regionInfo?.isSwahiliRegion);

  // Preserve UserLocationManager rule: Swahili narrated titles are surfaced for TZ/KE
  const filtered = isSwahiliRegion
    ? list
    : list.filter((item) => !(item.narrated && item.source === "swahili_catalog"));

  const pool = filtered.length > 0 ? filtered : list;

  return [...pool].sort((a, b) => countryAffinityScore(b, code) - countryAffinityScore(a, code));
}

/**
 * Maps coarse latitude/longitude locally to East African / major ISO country boxes without sending
 * precise coordinates to any third-party service.
 */
function resolveCoarseCoordsToCountry(lat, lon) {
  if (!Number.isFinite(lat) || !Number.isFinite(lon)) return null;
  const boxes = [
    { code: "TZ", minLat: -11.75, maxLat: -0.95, minLon: 29.3, maxLon: 40.6 },
    { code: "KE", minLat: -4.7, maxLat: 5.1, minLon: 33.9, maxLon: 41.9 },
    { code: "UG", minLat: -1.5, maxLat: 4.25, minLon: 29.55, maxLon: 35.05 },
    { code: "RW", minLat: -2.85, maxLat: -1.05, minLon: 28.85, maxLon: 30.9 },
    { code: "BI", minLat: -4.47, maxLat: -2.3, minLon: 29.0, maxLon: 30.85 },
    { code: "NG", minLat: 4.2, maxLat: 13.9, minLon: 2.6, maxLon: 14.7 },
    { code: "ZA", minLat: -34.9, maxLat: -22.1, minLon: 16.4, maxLon: 32.9 },
    { code: "GB", minLat: 49.8, maxLat: 60.9, minLon: -8.6, maxLon: 1.8 },
    { code: "US", minLat: 24.4, maxLat: 49.4, minLon: -125.0, maxLon: -66.9 },
  ];
  for (const b of boxes) {
    if (lat >= b.minLat && lat <= b.maxLat && lon >= b.minLon && lon <= b.maxLon) {
      return b.code;
    }
  }
  return null;
}

/**
 * On-demand Windows Location Services check (Windows 10/11 WinRT Geolocator via PowerShell).
 * - Runs strictly on demand (never continuous background tracking).
 * - Requests coarse country-level accuracy (50,000m) only, resolves locally to a 2-letter ISO code,
 *   and discards coordinates immediately without exposing them to unrelated services.
 * - Gracefully handles Denied permission or disabled Windows Location Services.
 */
function queryWindowsOsRegionOnDemand() {
  return new Promise((resolve) => {
    if (process.platform !== "win32") {
      resolve({ ok: false, available: false, permissionDenied: false });
      return;
    }

    const psScript = `
      try {
        Add-Type -AssemblyName System.Runtime.WindowsRuntime | Out-Null
        $null = [Windows.Devices.Geolocation.Geolocator, Windows.Devices.Geolocation, ContentType=WindowsRuntime]
        $status = [Windows.Devices.Geolocation.Geolocator]::RequestAccessAsync().GetAwaiter().GetResult()
        $lat = ""
        $lon = ""
        if ($status -eq "Allowed") {
          $geolocator = New-Object Windows.Devices.Geolocation.Geolocator
          $geolocator.DesiredAccuracyInMeters = 50000
          $pos = $geolocator.GetGeopositionAsync([TimeSpan]::FromMinutes(15), [TimeSpan]::FromSeconds(4)).GetAwaiter().GetResult()
          if ($pos -and $pos.Coordinate -and $pos.Coordinate.Point) {
            $lat = [Math]::Round($pos.Coordinate.Point.Position.Latitude, 1)
            $lon = [Math]::Round($pos.Coordinate.Point.Position.Longitude, 1)
          }
        }
        $geo = Get-WinHomeLocation
        Write-Output "ACCESS=$status;LAT=$lat;LON=$lon;GEOID=$($geo.GeoId)"
      } catch {
        try {
          $geo = Get-WinHomeLocation
          Write-Output "ACCESS=Unavailable;GEOID=$($geo.GeoId)"
        } catch {
          Write-Output "ACCESS=Unavailable"
        }
      }
    `;

    execFile(
      "powershell.exe",
      ["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", psScript],
      { timeout: 6500 },
      (err, stdout) => {
        if (err || !stdout) {
          resolve({ ok: false, available: false, permissionDenied: false });
          return;
        }
        const out = String(stdout);
        const denied = /ACCESS=Denied/i.test(out);
        const allowed = /ACCESS=Allowed/i.test(out);
        const latMatch = out.match(/LAT=(-?\d+(?:\.\d+)?)/i);
        const lonMatch = out.match(/LON=(-?\d+(?:\.\d+)?)/i);
        const geoIdMatch = out.match(/GEOID=(\d+)/i);

        let resolvedIso = null;
        if (allowed && latMatch && lonMatch) {
          resolvedIso = resolveCoarseCoordsToCountry(Number(latMatch[1]), Number(lonMatch[1]));
        }

        if (!resolvedIso && allowed && geoIdMatch) {
          const geoIdMap = {
            239: "TZ",
            129: "KE",
            240: "UG",
            204: "RW",
            38: "BI",
            175: "NG",
            209: "ZA",
            244: "US",
            242: "GB",
            39: "CA",
            12: "AU",
            113: "IN",
          };
          resolvedIso = geoIdMap[Number(geoIdMatch[1])] || null;
        }

        if (allowed && resolvedIso) {
          resolve({ ok: true, available: true, permissionDenied: false, countryCode: resolvedIso });
        } else {
          resolve({ ok: false, available: allowed, permissionDenied: denied });
        }
      }
    );
  });
}

function createLocationService({ store, fetchImpl = global.fetch, windowsRegionProbe = queryWindowsOsRegionOnDemand }) {
  const GEOIP_CACHE_TTL_MS = 6 * 60 * 60 * 1000;
  let currentRegion = null;

  async function resolveCountryViaCloudflareGeoIp() {
    const endpoints = [
      "https://www.cloudflare.com/cdn-cgi/trace",
      "https://1.1.1.1/cdn-cgi/trace",
    ];
    for (const url of endpoints) {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 3500);
      try {
        const res = await fetchImpl(url, {
          headers: { "User-Agent": "NeliPlay-Desktop/5.7.0" },
          signal: controller.signal,
        });
        if (!res.ok) continue;
        const text = await res.text();
        const match = text.match(/^loc=([A-Z]{2})$/im);
        if (match && isValidIsoCode(match[1].toUpperCase())) {
          return match[1].toUpperCase();
        }
      } catch {
        // try next endpoint
      } finally {
        clearTimeout(timer);
      }
    }
    return null;
  }

  /**
   * Resolves the user's region once on demand (no continuous background tracking):
   * 1. Manual country selection if the user explicitly chose one.
   * 2. Windows Location Services (only if user opted in / requested on Windows).
   * 3. Country-level IP Geolocation (Cloudflare trace `loc=XX`, cached 6 hours).
   * 4. Cached region or TimeZone/Locale fallback.
   */
  async function resolveRegion({ forceRefresh = false, requestWindowsLocation = false } = {}) {
    const settings = store.getSettings();

    if (settings.locationMode === "manual" && isValidIsoCode(settings.manualCountryCode)) {
      currentRegion = buildRegionInfo(settings.manualCountryCode, "manual");
      return currentRegion;
    }

    // Reuse recent cached region unless forced
    if (
      !forceRefresh &&
      !requestWindowsLocation &&
      settings.cachedRegion &&
      isValidIsoCode(settings.cachedRegion.countryCode) &&
      Date.now() - Number(settings.cachedRegion.resolvedAtMs || 0) < GEOIP_CACHE_TTL_MS
    ) {
      currentRegion = settings.cachedRegion;
      return currentRegion;
    }

    let permissionDenied = false;
    let windowsLocationAvailable = false;

    // Step 1: On-demand Windows Location Services (only if consented or explicitly requested)
    if (requestWindowsLocation || settings.windowsLocationConsent) {
      const winProbe = await windowsRegionProbe();
      permissionDenied = Boolean(winProbe.permissionDenied);
      windowsLocationAvailable = Boolean(winProbe.available);
      if (winProbe.ok && isValidIsoCode(winProbe.countryCode)) {
        currentRegion = buildRegionInfo(winProbe.countryCode, "windows_location", {
          windowsLocationAvailable: true,
          permissionDenied: false,
        });
        store.updateSettings({ cachedRegion: currentRegion });
        return currentRegion;
      }
    }

    // Step 2: Country-level IP Geolocation fallback (Cloudflare Edge trace — zero precise tracking)
    const ipCountry = await resolveCountryViaCloudflareGeoIp();
    if (ipCountry) {
      currentRegion = buildRegionInfo(ipCountry, "geoip", {
        windowsLocationAvailable,
        permissionDenied,
      });
      store.updateSettings({ cachedRegion: currentRegion });
      return currentRegion;
    }

    // Step 3: Cached previous region if offline
    if (settings.cachedRegion && isValidIsoCode(settings.cachedRegion.countryCode)) {
      currentRegion = {
        ...settings.cachedRegion,
        source: "cache",
        permissionDenied,
      };
      return currentRegion;
    }

    // Step 4: OS TimeZone / Locale fallback
    const fallbackCode = resolveTimezoneOrLocaleFallback();
    currentRegion = buildRegionInfo(fallbackCode, "timezone_locale", {
      windowsLocationAvailable,
      permissionDenied,
    });
    return currentRegion;
  }

  function getCurrentRegion() {
    if (currentRegion) return currentRegion;
    const settings = store.getSettings();
    if (settings.locationMode === "manual" && isValidIsoCode(settings.manualCountryCode)) {
      currentRegion = buildRegionInfo(settings.manualCountryCode, "manual");
      return currentRegion;
    }
    if (settings.cachedRegion && isValidIsoCode(settings.cachedRegion.countryCode)) {
      currentRegion = settings.cachedRegion;
      return currentRegion;
    }
    currentRegion = buildRegionInfo(resolveTimezoneOrLocaleFallback(), "timezone_locale");
    return currentRegion;
  }

  function setManualCountry(countryCode) {
    const clean = String(countryCode || "").trim().toUpperCase();
    if (!clean || clean === "AUTO") {
      store.updateSettings({ locationMode: "auto", manualCountryCode: "" });
      return resolveRegion({ forceRefresh: true });
    }
    if (!isValidIsoCode(clean)) {
      throw new Error("Please select a valid 2-letter country code.");
    }
    currentRegion = buildRegionInfo(clean, "manual");
    store.updateSettings({
      locationMode: "manual",
      manualCountryCode: clean,
      cachedRegion: currentRegion,
    });
    return Promise.resolve(currentRegion);
  }

  return {
    SUPPORTED_COUNTRIES,
    resolveRegion,
    getCurrentRegion,
    setManualCountry,
    filterChannelsForRegion,
    applyRegionalCatalogRules,
  };
}

module.exports = {
  SUPPORTED_COUNTRIES,
  isValidIsoCode,
  buildRegionInfo,
  isTanzaniaRestrictedChannel,
  filterChannelsForRegion,
  applyRegionalCatalogRules,
  createLocationService,
};
