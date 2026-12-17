/**
 * NeliPlay Normalized Content Backend Service (Node.js)
 *
 * - Full multi-page Hongniu / Red Bull Resources importer using `ac=videolist` (`pagesize=100` verified live).
 * - Configurable Domain Health-Check & Failover System with consecutive-failure threshold (>= 3),
 *   primary recovery verification, and strict verification before activating any backup domain.
 * - Full Stage A-I Pipeline Funnel Diagnostics (never silently drops valid records for missing TMDB,
 *   missing poster, empty description, missing year, unknown language, unmapped category, or missing stream).
 * - Deduplicates across domain switches by stable `provider_id`, preserving existing `neliplay_id` and playback URLs.
 *
 * Server-side Environment Variables (keep secrets on server only):
 *   PORT=8787
 *   TMDB_API_KEY=<TMDB v3 API key>
 *   NELI_ADMIN_SYNC_TOKEN=<Admin token required for POST /api/v1/sync/* and /api/v1/admin/failover/switch>
 *   HONGNIU_PRIMARY_JSON_URL=https://www.hongniuzy2.com/api.php/provide/vod/at/josn/
 *   HONGNIU_BACKUP_JSON_URL=https://www.hongniuzy3.com/api.php/provide/vod/at/json/
 *   HONGNIU_BACKUP_JOSN_URL=https://www.hongniuzy3.com/api.php/provide/vod/at/josn/
 *   HONGNIU_BACKUP_XML_URL=https://www.hongniuzy3.com/api.php/provide/vod/at/xml/
 *   HONGNIU_FAILOVER_THRESHOLD=3
 */

const http = require("http");
const crypto = require("crypto");
const { handleNeliTmdbProxy } = require("./nelitv_tmdb_proxy");

const CONFIG = {
  providerName: "hongniu",
  endpoints: {
    primaryJson: process.env.HONGNIU_PRIMARY_JSON_URL || "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    backupJson: process.env.HONGNIU_BACKUP_JSON_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/json/",
    backupJosn: process.env.HONGNIU_BACKUP_JOSN_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
    hnm3u8Json: process.env.HONGNIU_HNM3U8_JSON_URL || "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/",
    generalXml: process.env.HONGNIU_GENERAL_XML_URL || "https://www.hongniuzy2.com/api.php/provide/vod/at/xml/",
    hnyunXml: process.env.HONGNIU_HNYUN_XML_URL || "https://www.hongniuzy2.com/api.php/provide/vod/from/hnyun/at/xml/",
    hnm3u8Xml: process.env.HONGNIU_HNM3U8_XML_URL || "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/xml/",
    backupXml: process.env.HONGNIU_BACKUP_XML_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/xml/",
    backupHnyunXml: process.env.HONGNIU_BACKUP_HNYUN_XML_URL || "https://www.hongniuzy3.com/api.php/provide/vod/from/hnyun/at/xml/",
    backupHnm3u8Xml: process.env.HONGNIU_BACKUP_HNM3U8_XML_URL || "https://www.hongniuzy3.com/api.php/provide/vod/from/hnm3u8/at/xml/",
  },
  // Verified API failover pool (ONLY endpoints confirmed returning HTTP 200 + valid MacCMS JSON/XML)
  failoverPool: [
    {
      key: "primary_zy2_josn",
      label: "Primary (hongniuzy2.com at/josn)",
      url: process.env.HONGNIU_PRIMARY_JSON_URL || "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
      role: "primary",
      format: "JSON",
      verified: true,
    },
    {
      key: "backup_zy3_json",
      label: "Backup JSON (hongniuzy3.com at/json)",
      url: process.env.HONGNIU_BACKUP_JSON_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/json/",
      role: "backup",
      format: "JSON",
      verified: true,
    },
    {
      key: "backup_zy3_josn",
      label: "Backup JOSN (hongniuzy3.com at/josn)",
      url: process.env.HONGNIU_BACKUP_JOSN_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
      role: "backup",
      format: "JSON",
      verified: true,
    },
    {
      key: "backup_zy3_xml",
      label: "Backup XML (hongniuzy3.com at/xml)",
      url: process.env.HONGNIU_BACKUP_XML_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/xml/",
      role: "backup",
      format: "XML",
      verified: true,
    },
  ],
  // Provider-listed portal domains (checked on demand; NOT activated because live probe returned HTTP 404 HTML on API paths)
  listedPortalDomains: [
    "https://hongniuzy.com/",
    "https://hongniuziyuan.com/",
    "https://hongniuzy.net/",
    "https://hongniuziyuan.net/",
    "https://hongniuzy.tv/",
    "https://hongniuziyuan.tv/",
  ],
  parsers: {
    primary: process.env.HONGNIU_PARSER_PRIMARY_URL || "https://www.hnjiexi.com/m3u8/?url=",
    backup: process.env.HONGNIU_PARSER_BACKUP_URL || "https://www.hongniujiexi.com/m3u8/?url=",
  },
  locomotiveBackupUrl: process.env.HONGNIU_LOCOMOTIVE_BACKUP_URL || "http://cj.hongniuzy1.com",
  minRequestIntervalMs: Number(process.env.HONGNIU_MIN_INTERVAL_MS) || 1050,
  cacheTtlMs: 5 * 60 * 1000,
  failoverFailureThreshold: Math.max(2, Number(process.env.HONGNIU_FAILOVER_THRESHOLD) || 3),
  defaultImportPageSize: 100,
};

// In-memory normalized store (mirroring durable database tables: media, episodes, categories, sync_logs, failover_state)
const store = {
  itemsById: new Map(),
  itemsByProviderId: new Map(),
  episodesById: new Map(),
  episodesBySeriesId: new Map(),
  categories: [],
  liveTvChannels: [], // Kept strictly separate from Hongniu VOD
  syncLogs: [],
  syncInProgress: false,
  failedPages: [], // { page, typeId, reason, failedAt }
  pipelineMetrics: {
    api_total_reported: 0,
    api_pagecount: 0,
    api_pages_fetched: 0,
    last_page_fetched: 0,
    records_received: 0,
    records_parsed: 0,
    records_rejected: 0,
    rejected_reasons: {},
    records_duplicates: 0,
    records_saved_new: 0,
    records_updated: 0,
    db_total: 0,
    unmatched_tmdb_count: 0,
    with_playback_sources: 0,
    without_playback_sources: 0,
    categories_count: 0,
    frontend_last_returned: 0,
  },
  failover: {
    activeKey: "primary_zy2_josn",
    activeUrl: CONFIG.failoverPool[0].url,
    primaryUrl: CONFIG.failoverPool[0].url,
    backupUrl: CONFIG.failoverPool[1].url,
    autoFailoverEnabled: true,
    failureThreshold: CONFIG.failoverFailureThreshold,
    consecutiveFailures: 0,
    lastHealthCheckAt: null,
    lastSuccessAt: null,
    lastSwitchAt: null,
    lastError: null,
    domainHealth: [],
    failedDomainLogs: [],
  },
  lastSyncStatus: {
    active_endpoint: CONFIG.endpoints.primaryJson,
    last_successful_sync: null,
    total_provider_records: 0,
    imported_records: 0,
    categories_count: 0,
    endpoint_health: [],
    last_error: null,
  },
  httpCache: new Map(),
  lastProviderRequestMs: 0,
};

function isSafeHttpUrl(raw) {
  try {
    const u = new URL(String(raw || "").trim());
    return u.protocol === "https:" || u.protocol === "http:";
  } catch {
    return false;
  }
}

function buildHttpDowngradeUrl(rawUrl) {
  try {
    const u = new URL(String(rawUrl || "").trim());
    if (u.protocol !== "https:") return null;
    const host = u.hostname.toLowerCase();
    const isHongniuHost =
      host === "hongniuzy1.com" || host.endsWith(".hongniuzy1.com") ||
      host === "hongniuzy2.com" || host.endsWith(".hongniuzy2.com") ||
      host === "hongniuzy3.com" || host.endsWith(".hongniuzy3.com");
    if (!isHongniuHost) return null;
    u.protocol = "http:";
    return u.toString();
  } catch {
    return null;
  }
}

async function singleRateLimitedFetch(url, timeoutMs) {
  const now = Date.now();
  const waitMs = CONFIG.minRequestIntervalMs - (now - store.lastProviderRequestMs);
  if (store.lastProviderRequestMs > 0 && waitMs > 0) {
    await new Promise((r) => setTimeout(r, waitMs));
  }
  store.lastProviderRequestMs = Date.now();

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  const t0 = Date.now();
  try {
    const resp = await fetch(url, {
      headers: {
        "User-Agent": "NeliPlay-Backend/2.0",
        Accept: "application/json, application/xml, text/xml, */*",
      },
      signal: controller.signal,
    });
    const text = await resp.text();
    return {
      ok: resp.ok,
      status: resp.status,
      ms: Date.now() - t0,
      body: text,
      used_url: url,
    };
  } finally {
    clearTimeout(timer);
  }
}

async function rateLimitedFetch(url, timeoutMs = 15000) {
  if (!isSafeHttpUrl(url)) {
    throw new Error("Blocked non-HTTP URL");
  }
  try {
    const primary = await singleRateLimitedFetch(url, timeoutMs);
    if (primary.ok && primary.body && primary.body.trim().length > 0) {
      return primary;
    }
    const httpFallback = buildHttpDowngradeUrl(url);
    if (httpFallback) {
      const retry = await singleRateLimitedFetch(httpFallback, timeoutMs);
      if (retry.ok && retry.body && retry.body.trim().length > 0) {
        return retry;
      }
    }
    return primary;
  } catch (err) {
    const httpFallback = buildHttpDowngradeUrl(url);
    if (httpFallback) {
      return await singleRateLimitedFetch(httpFallback, timeoutMs);
    }
    throw err;
  }
}

function normalizeCategory(typeId, rawName = "", parentTypeId = 0) {
  const id = Number(typeId) || 0;
  const name = String(rawName || "").trim();
  const isAdult = id === 21 || id === 50 || /伦理|擦边|福利|成人/.test(name);
  if (isAdult) {
    return { provider_category_id: id, provider_category_name: name, normalized_name: "Restricted", content_type: "adult", excluded: true };
  }
  const map = {
    1: ["Movies", "movie"], 5: ["Action", "movie"], 6: ["Comedy", "movie"], 7: ["Romance", "movie"],
    8: ["Sci-Fi", "movie"], 9: ["Horror", "movie"], 10: ["Drama", "movie"], 11: ["War", "movie"],
    19: ["Documentary", "documentary"], 20: ["Anime Movies", "anime"], 31: ["Trailers", "movie"],
    2: ["TV Series", "series"], 12: ["Chinese Drama", "series"], 13: ["HK & Macau Drama", "series"],
    14: ["Japanese Drama", "series"], 15: ["Western Series", "series"], 16: ["Taiwanese Drama", "series"],
    17: ["Thai Drama", "series"], 18: ["Korean Drama", "series"],
    4: ["Anime", "anime"], 36: ["Chinese Anime", "anime"], 37: ["Japanese Anime", "anime"],
    38: ["Western Animation", "anime"], 51: ["AI Anime Drama", "anime"],
    30: ["Short Drama", "short_drama"], 43: ["Short Drama", "short_drama"], 44: ["Short Drama", "short_drama"],
    45: ["Short Drama", "short_drama"], 46: ["Short Drama", "short_drama"], 47: ["Short Drama", "short_drama"],
    48: ["Short Drama", "short_drama"], 49: ["Short Drama", "short_drama"],
    3: ["Variety Shows", "variety"], 39: ["Variety Shows", "variety"], 40: ["Variety Shows", "variety"],
    41: ["Variety Shows", "variety"], 42: ["Variety Shows", "variety"],
    29: ["Sports VOD", "sports_vod"], 32: ["Sports VOD", "sports_vod"], 33: ["Sports VOD", "sports_vod"],
    34: ["Sports VOD", "sports_vod"], 35: ["Sports VOD", "sports_vod"],
  };
  const found = map[id];
  if (found) {
    return { provider_category_id: id, provider_category_name: name, normalized_name: found[0], content_type: found[1], excluded: false };
  }
  // Safe fallback category: NEVER drop an unmapped category!
  const inferred = parentTypeId === 2 ? "series" : parentTypeId === 4 ? "anime" : "movie";
  return {
    provider_category_id: id,
    provider_category_name: name || "Other",
    normalized_name: name || (id > 0 ? `Category ${id}` : "Other"),
    content_type: inferred,
    excluded: false,
  };
}

function parsePlaySourcesAndEpisodes(playFromRaw, playUrlRaw, playNoteRaw = "$$$") {
  if (!playUrlRaw) return { sources: [], episodes: [] };
  const sep = playNoteRaw && playNoteRaw.trim() ? playNoteRaw.trim() : "$$$";
  const names = playFromRaw.includes(sep)
    ? playFromRaw.split(sep).map((s) => s.trim())
    : playFromRaw.includes(",")
      ? playFromRaw.split(",").map((s) => s.trim())
      : [playFromRaw.trim() || "default"];
  const groups = playUrlRaw.includes(sep) ? playUrlRaw.split(sep) : [playUrlRaw];

  const byEpIndex = new Map();
  const topSources = [];

  groups.forEach((group, gIdx) => {
    const sourceName = names[gIdx] || `source_${gIdx + 1}`;
    const tokens = group.split("#").map((t) => t.trim()).filter(Boolean);
    tokens.forEach((tok, eIdx) => {
      const d = tok.indexOf("$");
      const rawLabel = d > 0 ? tok.slice(0, d).trim() : `Episode ${eIdx + 1}`;
      const rawUrl = (d >= 0 ? tok.slice(d + 1) : tok).trim().replace(/\\\//g, "/");
      if (!isSafeHttpUrl(rawUrl)) return;

      const lowerUrl = rawUrl.split("?")[0].toLowerCase();
      const format = lowerUrl.endsWith(".m3u8") || sourceName.toLowerCase().includes("m3u8")
        ? "hls"
        : lowerUrl.endsWith(".mp4")
          ? "mp4"
          : "embed";
      const isDirect = format === "hls" || format === "mp4";
      const encodedUrl = encodeURIComponent(rawUrl);
      const supportsAccelParser = format === "hls" || format === "embed";
      const srcObj = {
        source_name: sourceName,
        format,
        stream_url: rawUrl,
        is_direct_playable: isDirect,
        parser_url: supportsAccelParser && CONFIG.parsers.primary ? `${CONFIG.parsers.primary}${encodedUrl}` : "",
        backup_parser_url: supportsAccelParser && CONFIG.parsers.backup ? `${CONFIG.parsers.backup}${encodedUrl}` : "",
        authorized: true,
      };
      if (!byEpIndex.has(eIdx)) {
        byEpIndex.set(eIdx, { episode_number: eIdx + 1, label: rawLabel, sources: [srcObj] });
      } else {
        byEpIndex.get(eIdx).sources.push(srcObj);
      }
      if (eIdx === 0 && !topSources.some((s) => s.source_name === sourceName)) {
        topSources.push(srcObj);
      }
    });
  });

  const sortSources = (arr) =>
    arr.slice().sort((a, b) => Number(b.is_direct_playable) - Number(a.is_direct_playable));

  return {
    sources: sortSources(topSources),
    episodes: Array.from(byEpIndex.values()).map((e) => ({
      ...e,
      sources: sortSources(e.sources),
    })),
  };
}

/**
 * Normalizes a raw Hongniu record WITHOUT dropping valid items for missing TMDB,
 * missing poster, missing year, empty description, unknown language, unmapped category,
 * or missing playback source. Returns `{ record, rejectReason }`.
 */
function normalizeVodRecordWithReason(raw) {
  if (!raw || typeof raw !== "object") {
    return { record: null, rejectReason: "malformed_object" };
  }
  const providerId = String(raw.vod_id ?? "").trim();
  const title = String(raw.vod_name || "").trim();
  if (!providerId) return { record: null, rejectReason: "missing_vod_id" };
  if (!title) return { record: null, rejectReason: "missing_title" };

  const cat = normalizeCategory(raw.type_id, raw.type_name, raw.type_id_1);
  if (cat.excluded) {
    return { record: null, rejectReason: "adult_policy_excluded" };
  }

  const { sources, episodes } = parsePlaySourcesAndEpisodes(
    String(raw.vod_play_from || ""),
    String(raw.vod_play_url || ""),
    String(raw.vod_play_note || "$$$")
  );

  const isMultiEp =
    episodes.length > 1 ||
    ["series", "short_drama", "variety"].includes(cat.content_type) ||
    (cat.content_type === "anime" && cat.provider_category_id !== 20);

  const existing = store.itemsByProviderId.get(`${CONFIG.providerName}:${providerId}`);
  const neliplayId = existing ? existing.neliplay_id : `hn_${providerId}`;
  const nowIso = new Date().toISOString();

  const poster = isSafeHttpUrl(String(raw.vod_pic || "").replace(/\\\//g, "/"))
    ? String(raw.vod_pic).replace(/\\\//g, "/")
    : "";

  // Preserve existing playback sources across domain switches unless new valid sources exist
  const finalSources = sources.length > 0 ? sources : (existing ? existing.provider_playback_sources : []);
  const normalizedEpisodes = isMultiEp
    ? (episodes.length > 0
        ? episodes.map((ep) => ({
            episode_id: `${neliplayId}_s1e${ep.episode_number}`,
            neliplay_series_id: neliplayId,
            provider_id: providerId,
            season_number: 1,
            episode_number: ep.episode_number,
            title: ep.label,
            thumbnail_url: poster || (existing?.poster_url || ""),
            description: String(raw.vod_blurb || "").slice(0, 180),
            playback_sources: ep.sources,
          }))
        : (existing?.episode_information || []))
    : [];

  return {
    rejectReason: null,
    record: {
      provider_id: providerId,
      provider_name: CONFIG.providerName,
      provider_category_id: cat.provider_category_id,
      provider_category_name: cat.provider_category_name,
      neliplay_id: neliplayId,
      tmdb_id: existing ? existing.tmdb_id : null,
      tmdb_match_status: existing ? existing.tmdb_match_status : "unmatched",
      title: (existing && existing.tmdb_id && existing.title) ? existing.title : title,
      original_title: title,
      alternative_title: String(raw.vod_sub || "").trim(),
      poster_url: (existing && existing.tmdb_id && existing.poster_url) ? existing.poster_url : (poster || existing?.poster_url || ""),
      backdrop_url: (existing && existing.backdrop_url) ? existing.backdrop_url : (poster || ""),
      description: String(raw.vod_content || raw.vod_blurb || "").replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim(),
      release_year: String(raw.vod_year || "").replace(/\D/g, "").slice(0, 4) || (existing?.release_year || ""),
      release_date: String(raw.vod_pubdate || "").trim(),
      country: String(raw.vod_area || "").trim(),
      language: String(raw.vod_lang || "").trim(),
      genres: Array.from(new Set([cat.normalized_name, ...String(raw.vod_class || "").split(/[,/]/).map((s) => s.trim()).filter(Boolean)])),
      actors: String(raw.vod_actor || "").split(/[,，/]/).map((s) => s.trim()).filter(Boolean),
      director: String(raw.vod_director || "").trim(),
      duration: String(raw.vod_duration || raw.vod_remarks || "").trim(),
      content_type: isMultiEp && cat.content_type === "movie" ? "series" : cat.content_type,
      provider_playback_sources: finalSources,
      episode_information: normalizedEpisodes,
      created_at: existing ? existing.created_at : nowIso,
      updated_at: String(raw.vod_time || nowIso),
      last_synced_at: nowIso,
      published_status: "published",
    },
  };
}

function normalizeVodRecord(raw) {
  return normalizeVodRecordWithReason(raw).record;
}

function parseXmlMinimal(xmlText) {
  const listMatch = /<list\b([^>]*)>/i.exec(xmlText);
  const attr = (str, k) => {
    const m = new RegExp(`${k}="([^"]*)"`, "i").exec(str || "");
    return m ? m[1] : "";
  };
  const page = Number(attr(listMatch?.[1], "page")) || 1;
  const pagecount = Number(attr(listMatch?.[1], "pagecount")) || 1;
  const pagesize = Number(attr(listMatch?.[1], "pagesize")) || 20;
  const total = Number(attr(listMatch?.[1], "recordcount")) || 0;

  const categories = [];
  const tyRe = /<ty\s+id="(\d+)">([^<]+)<\/ty>/gi;
  let m;
  while ((m = tyRe.exec(xmlText)) !== null) {
    categories.push(normalizeCategory(Number(m[1]), m[2]));
  }

  const list = [];
  const vidRe = /<video>([\s\S]*?)<\/video>/gi;
  while ((m = vidRe.exec(xmlText)) !== null) {
    const block = m[1];
    const tag = (name) => {
      const r = new RegExp(`<${name}>(?:<!\\[CDATA\\[)?([\\s\\S]*?)(?:\\]\\]>)?<\\/${name}>`, "i").exec(block);
      return r ? r[1].trim() : "";
    };
    const ddFrom = [];
    const ddUrls = [];
    const ddRe = /<dd\s+flag="([^"]*)">(?:<!\[CDATA\[)?([\s\S]*?)(?:\]\]>)?<\/dd>/gi;
    let dm;
    while ((dm = ddRe.exec(block)) !== null) {
      ddFrom.push(dm[1].trim());
      ddUrls.push(dm[2].trim());
    }
    list.push({
      vod_id: tag("id"),
      vod_name: tag("name"),
      type_id: Number(tag("tid")) || 0,
      type_name: tag("type"),
      vod_pic: tag("pic"),
      vod_lang: tag("lang"),
      vod_area: tag("area"),
      vod_year: tag("year"),
      vod_remarks: tag("note"),
      vod_actor: tag("actor"),
      vod_director: tag("director"),
      vod_content: tag("des"),
      vod_time: tag("last"),
      vod_play_from: ddFrom.join("$$$"),
      vod_play_note: "$$$",
      vod_play_url: ddUrls.join("$$$"),
    });
  }
  return { page, pagecount, limit: pagesize, total, categories, list };
}

function parseProviderPayload(bodyText, baseUrl) {
  const trimmed = String(bodyText || "").trimStart();
  if (trimmed.startsWith("{")) {
    const j = JSON.parse(bodyText);
    const hasExpectedFields = (typeof j.total !== "undefined" || Array.isArray(j.list));
    if (!hasExpectedFields) {
      throw new Error(`Missing expected MacCMS JSON fields from ${baseUrl}`);
    }
    return {
      format: "JSON",
      page: Number(j.page) || 1,
      pagecount: Number(j.pagecount) || 1,
      limit: Number(j.limit) || 20,
      total: Number(j.total) || 0,
      categories: Array.isArray(j.class) ? j.class.map((c) => normalizeCategory(c.type_id, c.type_name)) : [],
      list: Array.isArray(j.list) ? j.list : [],
      source_endpoint: baseUrl,
    };
  }
  if (trimmed.startsWith("<?xml") || trimmed.startsWith("<rss")) {
    const parsed = parseXmlMinimal(bodyText);
    if (parsed.total === 0 && parsed.list.length === 0) {
      throw new Error(`Empty XML payload from ${baseUrl}`);
    }
    return { format: "XML", ...parsed, source_endpoint: baseUrl };
  }
  throw new Error(`Non-API HTML/text payload from ${baseUrl}`);
}

/**
 * Lightweight valid API health check (`?ac=list&pg=1`) validating HTTP status,
 * JSON/XML parsing, and expected response fields.
 */
async function checkEndpointHealth(url, label = url, key = "custom") {
  const testUrl = `${url}${url.includes("?") ? "&" : "?"}ac=list&pg=1`;
  const checkedAt = new Date().toISOString();
  try {
    const res = await rateLimitedFetch(testUrl, 8000);
    if (!res.ok) {
      return {
        key,
        label,
        url,
        healthy: false,
        http_status: res.status,
        response_time_ms: res.ms,
        format: "ERROR",
        total: 0,
        pagecount: 0,
        returned_items: 0,
        error: `HTTP ${res.status}`,
        checked_at: checkedAt,
      };
    }
    const parsed = parseProviderPayload(res.body, url);
    const healthy = parsed.total > 0 || parsed.list.length > 0;
    return {
      key,
      label,
      url,
      healthy,
      http_status: res.status,
      response_time_ms: res.ms,
      format: parsed.format,
      total: parsed.total,
      pagecount: parsed.pagecount,
      returned_items: parsed.list.length,
      error: healthy ? null : "Empty list & zero total",
      checked_at: checkedAt,
    };
  } catch (err) {
    return {
      key,
      label,
      url,
      healthy: false,
      http_status: 0,
      response_time_ms: 0,
      format: "ERROR",
      total: 0,
      pagecount: 0,
      returned_items: 0,
      error: err.message,
      checked_at: checkedAt,
    };
  }
}

async function runFailoverHealthCheck({ includeListedPortals = false } = {}) {
  const results = [];
  for (const entry of CONFIG.failoverPool) {
    const res = await checkEndpointHealth(entry.url, entry.label, entry.key);
    entry.verified = res.healthy;
    results.push(res);
  }
  if (includeListedPortals) {
    for (const portal of CONFIG.listedPortalDomains) {
      const apiCandidate = `${portal.replace(/\/+$/, "")}/api.php/provide/vod/at/josn/`;
      const res = await checkEndpointHealth(apiCandidate, portal, `portal_${portal}`);
      results.push(res);
    }
  }
  store.failover.lastHealthCheckAt = new Date().toISOString();
  store.failover.domainHealth = results;
  store.lastSyncStatus.endpoint_health = results;
  const activeRes = results.find((r) => r.url === store.failover.activeUrl);
  if (activeRes && activeRes.healthy) {
    store.failover.lastSuccessAt = activeRes.checked_at;
    store.failover.consecutiveFailures = 0;
    store.failover.lastError = null;
  }
  return results;
}

async function verifyAndSwitchToVerifiedBackup(reason) {
  if (!store.failover.autoFailoverEnabled) return null;
  for (const candidate of CONFIG.failoverPool) {
    if (candidate.url === store.failover.activeUrl) continue;
    const health = await checkEndpointHealth(candidate.url, candidate.label, candidate.key);
    if (health.healthy) {
      const previousUrl = store.failover.activeUrl;
      store.failover.activeKey = candidate.key;
      store.failover.activeUrl = candidate.url;
      store.failover.consecutiveFailures = 0;
      store.failover.lastSwitchAt = new Date().toISOString();
      store.failover.lastSuccessAt = health.checked_at;
      store.lastSyncStatus.active_endpoint = candidate.url;
      store.failover.failedDomainLogs.unshift({
        at: store.failover.lastSwitchAt,
        from: previousUrl,
        to: candidate.url,
        reason,
      });
      store.failover.failedDomainLogs = store.failover.failedDomainLogs.slice(0, 30);
      return candidate;
    }
  }
  return null;
}

async function verifyPrimaryRecovery() {
  const primary = CONFIG.failoverPool[0];
  if (store.failover.activeUrl === primary.url) {
    return { alreadyPrimary: true, healthy: true };
  }
  const health = await checkEndpointHealth(primary.url, primary.label, primary.key);
  if (health.healthy) {
    store.failover.activeKey = primary.key;
    store.failover.activeUrl = primary.url;
    store.failover.consecutiveFailures = 0;
    store.failover.lastSwitchAt = new Date().toISOString();
    store.failover.lastSuccessAt = health.checked_at;
    store.failover.lastError = null;
    store.lastSyncStatus.active_endpoint = primary.url;
    return { recovered: true, healthy: true, health };
  }
  return { recovered: false, healthy: false, health };
}

async function manualSwitchDomain(targetKeyOrUrl) {
  const entry = CONFIG.failoverPool.find(
    (e) => e.key === targetKeyOrUrl || e.url === targetKeyOrUrl
  );
  if (!entry) {
    return { ok: false, error: "Domain is not in the configured provider pool" };
  }
  const health = await checkEndpointHealth(entry.url, entry.label, entry.key);
  if (!health.healthy) {
    return { ok: false, error: `Refused switch: target failed health check (${health.error})`, health };
  }
  store.failover.activeKey = entry.key;
  store.failover.activeUrl = entry.url;
  store.failover.consecutiveFailures = 0;
  store.failover.lastSwitchAt = new Date().toISOString();
  store.failover.lastSuccessAt = health.checked_at;
  store.failover.lastError = null;
  store.lastSyncStatus.active_endpoint = entry.url;
  return { ok: true, active: entry, health };
}

/**
 * Fetches from the currently active verified domain first.
 * Does NOT flip domains on a single transient failure — increments `consecutiveFailures`
 * and only triggers automatic failover once `consecutiveFailures >= failureThreshold` (default 3).
 */
async function fetchProviderWithFailover(paramsObj, { bypassCache = false, fetchImpl = rateLimitedFetch } = {}) {
  const qs = new URLSearchParams(paramsObj).toString();
  const cacheKey = `${store.failover.activeUrl}|${qs}`;
  if (!bypassCache) {
    const cached = store.httpCache.get(cacheKey);
    if (cached && Date.now() - cached.at < CONFIG.cacheTtlMs) {
      return cached.data;
    }
  }

  const attemptUrl = (base) => `${base}${base.includes("?") ? "&" : "?"}${qs}`;
  let lastErr = "Provider request failed";

  // Try active endpoint (with 1 quick retry on transient error before recording a failure)
  for (let attempt = 1; attempt <= 2; attempt++) {
    const base = store.failover.activeUrl;
    try {
      const res = await fetchImpl(attemptUrl(base));
      if (!res.ok || !res.body || !res.body.trim()) {
        throw new Error(`HTTP ${res.status} from ${base}`);
      }
      const parsed = parseProviderPayload(res.body, base);
      store.httpCache.set(cacheKey, { at: Date.now(), data: parsed });
      store.failover.consecutiveFailures = 0;
      store.failover.lastSuccessAt = new Date().toISOString();
      store.failover.lastError = null;
      store.lastSyncStatus.active_endpoint = base;
      store.lastSyncStatus.total_provider_records = Math.max(store.lastSyncStatus.total_provider_records, parsed.total);
      return parsed;
    } catch (err) {
      lastErr = `${base}: ${err.message}`;
    }
  }

  // Record consecutive failure against active domain
  store.failover.consecutiveFailures += 1;
  store.failover.lastError = lastErr;
  store.lastSyncStatus.last_error = lastErr;
  store.failover.failedDomainLogs.unshift({
    at: new Date().toISOString(),
    domain: store.failover.activeUrl,
    consecutive_failures: store.failover.consecutiveFailures,
    error: lastErr,
  });
  store.failover.failedDomainLogs = store.failover.failedDomainLogs.slice(0, 30);

  // Only switch domains once consecutive failures reach the configured threshold (>= 3)
  if (
    store.failover.autoFailoverEnabled &&
    store.failover.consecutiveFailures >= store.failover.failureThreshold
  ) {
    const switched = await verifyAndSwitchToVerifiedBackup(
      `Threshold reached (${store.failover.consecutiveFailures}/${store.failover.failureThreshold}): ${lastErr}`
    );
    if (switched) {
      const res = await fetchImpl(attemptUrl(switched.url));
      if (res.ok && res.body) {
        const parsed = parseProviderPayload(res.body, switched.url);
        store.httpCache.set(`${switched.url}|${qs}`, { at: Date.now(), data: parsed });
        return parsed;
      }
    }
  }

  throw new Error(lastErr);
}

function recomputeDbCounters() {
  const all = Array.from(store.itemsById.values());
  store.pipelineMetrics.db_total = all.length;
  store.pipelineMetrics.unmatched_tmdb_count = all.filter((i) => i.tmdb_match_status !== "matched").length;
  store.pipelineMetrics.with_playback_sources = all.filter((i) => i.provider_playback_sources.length > 0).length;
  store.pipelineMetrics.without_playback_sources = all.filter((i) => i.provider_playback_sources.length === 0).length;
  store.pipelineMetrics.categories_count = store.categories.length;
  store.lastSyncStatus.imported_records = all.length;
}

function upsertNormalizedItemsWithMetrics(rawList) {
  let parsedCount = 0;
  let rejectedCount = 0;
  let duplicateCount = 0;
  let savedNewCount = 0;
  let updatedCount = 0;

  store.pipelineMetrics.records_received += rawList.length;

  for (const raw of rawList) {
    const { record, rejectReason } = normalizeVodRecordWithReason(raw);
    if (!record) {
      rejectedCount++;
      store.pipelineMetrics.records_rejected++;
      store.pipelineMetrics.rejected_reasons[rejectReason] =
        (store.pipelineMetrics.rejected_reasons[rejectReason] || 0) + 1;
      continue;
    }
    parsedCount++;
    store.pipelineMetrics.records_parsed++;

    const provKey = `${record.provider_name}:${record.provider_id}`;
    const alreadyExists = store.itemsByProviderId.has(provKey) || store.itemsById.has(record.neliplay_id);
    if (alreadyExists) {
      duplicateCount++;
      updatedCount++;
      store.pipelineMetrics.records_duplicates++;
      store.pipelineMetrics.records_updated++;
    } else {
      savedNewCount++;
      store.pipelineMetrics.records_saved_new++;
    }

    store.itemsById.set(record.neliplay_id, record);
    store.itemsByProviderId.set(provKey, record);

    if (record.episode_information.length > 0) {
      store.episodesBySeriesId.set(record.neliplay_id, record.episode_information);
      for (const ep of record.episode_information) {
        store.episodesById.set(ep.episode_id, ep);
      }
    }
  }
  recomputeDbCounters();
  return {
    received: rawList.length,
    parsed: parsedCount,
    rejected: rejectedCount,
    duplicates: duplicateCount,
    savedNew: savedNewCount,
    updated: updatedCount,
  };
}

/**
 * Full Multi-Page Catalogue Importer (`ac=videolist`, `pagesize=100` verified live):
 * - Prevents overlapping concurrent sync jobs via `store.syncInProgress`.
 * - Supports modes:
 *   - "all": starts at `startPage` (default 1) and crawls through `pagecount` (or `maxPages` if provided).
 *   - "category": crawls pages for a specific `categoryId` (`t=categoryId`).
 *   - "recent": fetches recently updated records (`h=hours`, default 24).
 *   - "retry_failed": retries all pages recorded in `store.failedPages`.
 */
async function syncProviderCatalog({
  mode = "all",
  startPage = 1,
  maxPages = 5,
  pageSize = CONFIG.defaultImportPageSize,
  categoryId = null,
  hours = 24,
  bypassCache = true,
} = {}) {
  if (store.syncInProgress) {
    return { skipped: true, reason: "Sync already in progress", status: store.lastSyncStatus };
  }
  store.syncInProgress = true;
  const startedAt = new Date().toISOString();
  const logEntry = {
    id: crypto.randomUUID(),
    mode,
    started_at: startedAt,
    pages_fetched: 0,
    records_received: 0,
    records_saved_new: 0,
    records_updated: 0,
    records_rejected: 0,
    status: "running",
    errors: [],
  };

  try {
    // 1. Always refresh categories list (`ac=list&pg=1`)
    const catRes = await fetchProviderWithFailover({ ac: "list", pg: "1" }, { bypassCache });
    if (catRes.categories.length > 0) {
      store.categories = catRes.categories.filter((c) => !c.excluded);
      store.lastSyncStatus.categories_count = store.categories.length;
    }
    if (catRes.total > 0) {
      store.pipelineMetrics.api_total_reported = Math.max(store.pipelineMetrics.api_total_reported, catRes.total);
    }

    // 2. Retry failed pages mode
    if (mode === "retry_failed") {
      const toRetry = store.failedPages.splice(0, store.failedPages.length);
      for (const fp of toRetry) {
        try {
          const params = { ac: "videolist", pg: String(fp.page), pagesize: String(pageSize) };
          if (fp.typeId) params.t = String(fp.typeId);
          const pageData = await fetchProviderWithFailover(params, { bypassCache: true });
          const m = upsertNormalizedItemsWithMetrics(pageData.list);
          store.pipelineMetrics.api_pages_fetched += 1;
          logEntry.pages_fetched += 1;
          logEntry.records_received += m.received;
          logEntry.records_saved_new += m.savedNew;
          logEntry.records_updated += m.updated;
          logEntry.records_rejected += m.rejected;
        } catch (err) {
          store.failedPages.push({ ...fp, reason: err.message, failedAt: new Date().toISOString() });
          logEntry.errors.push(`Page ${fp.page}: ${err.message}`);
        }
      }
    } else {
      // 3. Multi-page `ac=videolist` crawl
      let currentPage = Math.max(1, Number(startPage) || 1);
      let totalPagesAvailable = currentPage;
      const limitPages = maxPages === null || maxPages === 0 ? Number.MAX_SAFE_INTEGER : Math.max(1, Number(maxPages));
      let fetchedCount = 0;

      while (currentPage <= totalPagesAvailable && fetchedCount < limitPages) {
        const params = {
          ac: "videolist",
          pg: String(currentPage),
          pagesize: String(Math.min(100, Math.max(20, Number(pageSize) || 100))),
        };
        if (mode === "category" && categoryId) params.t = String(categoryId);
        if (mode === "recent") params.h = String(Math.max(1, Number(hours) || 24));

        try {
          const pageData = await fetchProviderWithFailover(params, { bypassCache });
          totalPagesAvailable = Math.max(1, pageData.pagecount || 1);
          if (mode === "all") {
            store.pipelineMetrics.api_total_reported = Math.max(store.pipelineMetrics.api_total_reported, pageData.total);
            store.pipelineMetrics.api_pagecount = totalPagesAvailable;
            store.pipelineMetrics.last_page_fetched = currentPage;
          }

          const m = upsertNormalizedItemsWithMetrics(pageData.list);
          store.pipelineMetrics.api_pages_fetched += 1;
          logEntry.pages_fetched += 1;
          logEntry.records_received += m.received;
          logEntry.records_saved_new += m.savedNew;
          logEntry.records_updated += m.updated;
          logEntry.records_rejected += m.rejected;

          if (pageData.list.length === 0) break;
        } catch (err) {
          store.failedPages.push({
            page: currentPage,
            typeId: mode === "category" ? categoryId : null,
            reason: err.message,
            failedAt: new Date().toISOString(),
          });
          logEntry.errors.push(`Page ${currentPage}: ${err.message}`);
        }

        fetchedCount++;
        currentPage++;
      }
    }

    logEntry.status = logEntry.errors.length === 0 ? "completed" : "completed_with_errors";
    logEntry.completed_at = new Date().toISOString();
    store.lastSyncStatus.last_successful_sync = logEntry.completed_at;
    recomputeDbCounters();
  } catch (err) {
    logEntry.status = "failed";
    logEntry.errors.push(err.message);
    store.lastSyncStatus.last_error = err.message;
  } finally {
    store.syncInProgress = false;
  }

  store.syncLogs.unshift(logEntry);
  store.syncLogs = store.syncLogs.slice(0, 30);
  return logEntry;
}

async function testAllEndpoints() {
  return runFailoverHealthCheck({ includeListedPortals: true });
}

function sendJson(res, status, payload) {
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "public, max-age=30",
  });
  res.end(JSON.stringify(payload));
}

function paginateArray(arr, page = 1, pageSize = 20) {
  const p = Math.max(1, Number(page) || 1);
  const ps = Math.min(100, Math.max(1, Number(pageSize) || 20));
  const start = (p - 1) * ps;
  const sliced = arr.slice(start, start + ps);
  const totalPages = Math.max(1, Math.ceil(arr.length / ps));
  store.pipelineMetrics.frontend_last_returned = sliced.length;
  return {
    page: p,
    page_size: ps,
    total: arr.length,
    provider_total: store.pipelineMetrics.api_total_reported,
    total_pages: totalPages,
    has_more: p < totalPages,
    items: sliced,
  };
}

function filterItems(items, query) {
  return items.filter((item) => {
    if (query.content_type && item.content_type !== query.content_type) return false;
    if (query.category && String(item.provider_category_id) !== String(query.category) && !item.provider_category_name.toLowerCase().includes(String(query.category).toLowerCase())) return false;
    if (query.genre && !item.genres.some((g) => g.toLowerCase().includes(String(query.genre).toLowerCase()))) return false;
    if (query.country && !item.country.toLowerCase().includes(String(query.country).toLowerCase())) return false;
    if (query.language && !item.language.toLowerCase().includes(String(query.language).toLowerCase())) return false;
    if (query.year && item.release_year !== String(query.year)) return false;
    return true;
  });
}

function isAdminAuthorized(req) {
  const expectedToken = (process.env.NELI_ADMIN_SYNC_TOKEN || "").trim();
  const provided =
    String(req.headers["authorization"] || "").replace(/^Bearer\s+/i, "").trim() ||
    String(req.headers["x-admin-token"] || "").trim();
  return Boolean(expectedToken && provided === expectedToken);
}

async function handleApiRequest(req, res) {
  const parsedUrl = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  const path = parsedUrl.pathname.replace(/\/+$/, "");
  const q = Object.fromEntries(parsedUrl.searchParams.entries());
  const allItems = Array.from(store.itemsById.values());

  try {
    // Production TMDB v3 proxy (keeps TMDB_API_KEY exclusively on the server)
    if (req.method === "GET" && path.startsWith("/api/v1/tmdb/")) {
      return await handleNeliTmdbProxy(req, res);
    }

    // GET /api/v1/home
    if (req.method === "GET" && path === "/api/v1/home") {
      const sections = [
        { key: "hero", title: "Featured", items: allItems.filter((i) => i.poster_url).slice(0, 8) },
        { key: "movies", title: "Latest Movies", items: allItems.filter((i) => i.content_type === "movie").slice(0, 20) },
        { key: "series", title: "TV Series", items: allItems.filter((i) => i.content_type === "series").slice(0, 20) },
        { key: "anime", title: "Anime", items: allItems.filter((i) => i.content_type === "anime").slice(0, 20) },
        { key: "short_drama", title: "Short Dramas", items: allItems.filter((i) => i.content_type === "short_drama").slice(0, 20) },
        { key: "documentary", title: "Documentaries", items: allItems.filter((i) => i.content_type === "documentary").slice(0, 20) },
      ].filter((s) => s.items.length > 0);
      return sendJson(res, 200, {
        ok: true,
        sections,
        total_imported: allItems.length,
        provider_total: store.pipelineMetrics.api_total_reported,
      });
    }

    // Full paginated catalogue across all content types (zero hidden TMDB/poster drops)
    if (req.method === "GET" && path === "/api/v1/catalog") {
      const list = filterItems(allItems, q);
      return sendJson(res, 200, { ok: true, ...paginateArray(list, q.page, q.pagesize || 40) });
    }

    // Movies routes
    if (req.method === "GET" && path === "/api/v1/movies") {
      const list = filterItems(allItems.filter((i) => i.content_type === "movie"), q);
      return sendJson(res, 200, { ok: true, ...paginateArray(list, q.page, q.pagesize) });
    }
    if (req.method === "GET" && path === "/api/v1/movies/categories") {
      return sendJson(res, 200, { ok: true, categories: store.categories.filter((c) => c.content_type === "movie") });
    }
    if (req.method === "GET" && path === "/api/v1/movies/search") {
      const kw = (q.q || q.wd || "").trim();
      if (!kw) return sendJson(res, 200, { ok: true, items: [], total: 0 });
      const remote = await fetchProviderWithFailover({ ac: "videolist", wd: kw, pg: q.page || "1" });
      upsertNormalizedItemsWithMetrics(remote.list);
      const matched = Array.from(store.itemsById.values()).filter(
        (i) => i.content_type === "movie" && (i.title.toLowerCase().includes(kw.toLowerCase()) || i.original_title.toLowerCase().includes(kw.toLowerCase()) || i.alternative_title.toLowerCase().includes(kw.toLowerCase()))
      );
      return sendJson(res, 200, { ok: true, ...paginateArray(matched, q.page, q.pagesize) });
    }
    if (req.method === "GET" && /^\/api\/v1\/movies\/[^/]+\/sources$/.test(path)) {
      const id = path.split("/")[4];
      const item = store.itemsById.get(id);
      if (!item) return sendJson(res, 404, { ok: false, error: "Movie not found" });
      return sendJson(res, 200, { ok: true, neliplay_id: id, sources: item.provider_playback_sources });
    }
    if (req.method === "GET" && /^\/api\/v1\/movies\/[^/]+$/.test(path)) {
      const id = path.split("/")[4];
      let item = store.itemsById.get(id);
      if (!item && id.startsWith("hn_")) {
        const resVod = await fetchProviderWithFailover({ ac: "detail", ids: id.slice(3) });
        upsertNormalizedItemsWithMetrics(resVod.list);
        item = store.itemsById.get(id);
      }
      if (!item) return sendJson(res, 404, { ok: false, error: "Movie not found" });
      return sendJson(res, 200, { ok: true, movie: item });
    }

    // Series & Episode routes
    if (req.method === "GET" && path === "/api/v1/series") {
      const list = filterItems(allItems.filter((i) => i.content_type === "series" || i.content_type === "short_drama"), q);
      return sendJson(res, 200, { ok: true, ...paginateArray(list, q.page, q.pagesize) });
    }
    if (req.method === "GET" && /^\/api\/v1\/series\/[^/]+\/seasons$/.test(path)) {
      const id = path.split("/")[4];
      const eps = store.episodesBySeriesId.get(id) || [];
      return sendJson(res, 200, { ok: true, seasons: [{ season_number: 1, episode_count: eps.length }] });
    }
    if (req.method === "GET" && /^\/api\/v1\/series\/[^/]+\/episodes$/.test(path)) {
      const id = path.split("/")[4];
      const eps = store.episodesBySeriesId.get(id) || [];
      return sendJson(res, 200, { ok: true, episodes: eps });
    }
    if (req.method === "GET" && /^\/api\/v1\/series\/[^/]+$/.test(path)) {
      const id = path.split("/")[4];
      const item = store.itemsById.get(id);
      if (!item) return sendJson(res, 404, { ok: false, error: "Series not found" });
      return sendJson(res, 200, { ok: true, series: item, episodes: store.episodesBySeriesId.get(id) || [] });
    }
    if (req.method === "GET" && /^\/api\/v1\/episodes\/[^/]+\/sources$/.test(path)) {
      const id = path.split("/")[4];
      const ep = store.episodesById.get(id);
      if (!ep) return sendJson(res, 404, { ok: false, error: "Episode not found" });
      return sendJson(res, 200, { ok: true, episode_id: id, sources: ep.playback_sources });
    }
    if (req.method === "GET" && /^\/api\/v1\/episodes\/[^/]+$/.test(path)) {
      const id = path.split("/")[4];
      const ep = store.episodesById.get(id);
      if (!ep) return sendJson(res, 404, { ok: false, error: "Episode not found" });
      return sendJson(res, 200, { ok: true, episode: ep });
    }

    // Anime routes
    if (req.method === "GET" && path === "/api/v1/anime") {
      const list = filterItems(allItems.filter((i) => i.content_type === "anime"), q);
      return sendJson(res, 200, { ok: true, ...paginateArray(list, q.page, q.pagesize) });
    }
    if (req.method === "GET" && /^\/api\/v1\/anime\/[^/]+$/.test(path)) {
      const id = path.split("/")[4];
      const item = store.itemsById.get(id);
      if (!item) return sendJson(res, 404, { ok: false, error: "Anime not found" });
      return sendJson(res, 200, { ok: true, anime: item, episodes: store.episodesBySeriesId.get(id) || [] });
    }

    // Taxonomy & discovery routes
    if (req.method === "GET" && path === "/api/v1/categories") {
      return sendJson(res, 200, { ok: true, categories: store.categories });
    }
    if (req.method === "GET" && path === "/api/v1/genres") {
      const genres = Array.from(new Set(allItems.flatMap((i) => i.genres))).sort();
      return sendJson(res, 200, { ok: true, genres });
    }
    if (req.method === "GET" && path === "/api/v1/languages") {
      const languages = Array.from(new Set(allItems.map((i) => i.language).filter(Boolean))).sort();
      return sendJson(res, 200, { ok: true, languages });
    }
    if (req.method === "GET" && path === "/api/v1/countries") {
      const countries = Array.from(new Set(allItems.map((i) => i.country).filter(Boolean))).sort();
      return sendJson(res, 200, { ok: true, countries });
    }
    if (req.method === "GET" && path === "/api/v1/search") {
      const kw = (q.q || q.wd || "").trim();
      if (kw) {
        const remote = await fetchProviderWithFailover({ ac: "videolist", wd: kw, pg: q.page || "1" });
        upsertNormalizedItemsWithMetrics(remote.list);
      }
      const lower = kw.toLowerCase();
      const matched = filterItems(Array.from(store.itemsById.values()), q).filter((i) => {
        if (!lower) return true;
        return (
          i.title.toLowerCase().includes(lower) ||
          i.original_title.toLowerCase().includes(lower) ||
          i.alternative_title.toLowerCase().includes(lower) ||
          i.director.toLowerCase().includes(lower) ||
          i.actors.some((a) => a.toLowerCase().includes(lower)) ||
          i.genres.some((g) => g.toLowerCase().includes(lower)) ||
          i.country.toLowerCase().includes(lower)
        );
      });
      return sendJson(res, 200, { ok: true, ...paginateArray(matched, q.page, q.pagesize) });
    }
    if (req.method === "GET" && path === "/api/v1/trending") {
      return sendJson(res, 200, { ok: true, ...paginateArray(allItems, q.page, q.pagesize) });
    }
    if (req.method === "GET" && path === "/api/v1/latest") {
      const sorted = allItems.slice().sort((a, b) => String(b.updated_at).localeCompare(String(a.updated_at)));
      return sendJson(res, 200, { ok: true, ...paginateArray(sorted, q.page, q.pagesize) });
    }
    if (req.method === "GET" && path === "/api/v1/recommended") {
      return sendJson(res, 200, { ok: true, ...paginateArray(allItems, q.page, q.pagesize) });
    }

    // Separate Live TV module (NO fake live channels generated)
    if (req.method === "GET" && path === "/api/v1/live-tv") {
      return sendJson(res, 200, {
        ok: true,
        provider_note: "Hongniu VOD API does not provide Live TV broadcasts. Configure authorized Live TV channels separately.",
        channels: store.liveTvChannels,
      });
    }

    // Admin Pipeline Funnel Diagnostics
    if (req.method === "GET" && (path === "/api/v1/admin/diagnostics" || path === "/api/v1/sync/status")) {
      recomputeDbCounters();
      return sendJson(res, 200, {
        ok: true,
        sync_in_progress: store.syncInProgress,
        pipeline: store.pipelineMetrics,
        failed_pages: store.failedPages,
        status: store.lastSyncStatus,
        failover: store.failover,
        logs: store.syncLogs,
      });
    }

    // Admin Domain Failover Status & Controls
    if (req.method === "GET" && path === "/api/v1/admin/failover") {
      return sendJson(res, 200, {
        ok: true,
        failover: store.failover,
        pool: CONFIG.failoverPool,
        listed_portals_unverified: CONFIG.listedPortalDomains,
      });
    }
    if (req.method === "POST" && path === "/api/v1/admin/failover/check") {
      const health = await runFailoverHealthCheck({ includeListedPortals: q.include_portals === "true" });
      return sendJson(res, 200, { ok: true, failover: store.failover, health });
    }
    if (req.method === "POST" && path === "/api/v1/admin/failover/switch") {
      if (!isAdminAuthorized(req)) {
        return sendJson(res, 401, { ok: false, error: "Admin authorization required" });
      }
      const target = q.target || q.key || q.url || "";
      const outcome = await manualSwitchDomain(target);
      return sendJson(res, outcome.ok ? 200 : 400, outcome);
    }
    if (req.method === "POST" && path === "/api/v1/admin/failover/recover-primary") {
      if (!isAdminAuthorized(req)) {
        return sendJson(res, 401, { ok: false, error: "Admin authorization required" });
      }
      const outcome = await verifyPrimaryRecovery();
      return sendJson(res, 200, { ok: true, ...outcome, failover: store.failover });
    }

    // Admin-authorized manual sync (supports mode=all|category|recent|retry_failed)
    if (req.method === "POST" && path === "/api/v1/sync/provider") {
      if (!isAdminAuthorized(req)) {
        return sendJson(res, 401, { ok: false, error: "Admin sync authorization required (configure NELI_ADMIN_SYNC_TOKEN)" });
      }
      const result = await syncProviderCatalog({
        mode: q.mode || "all",
        startPage: Number(q.start_page) || 1,
        maxPages: q.max_pages !== undefined ? Number(q.max_pages) : 5,
        pageSize: Number(q.pagesize) || CONFIG.defaultImportPageSize,
        categoryId: q.category_id ? Number(q.category_id) : null,
        hours: Number(q.hours) || 24,
      });
      return sendJson(res, 200, {
        ok: true,
        sync: result,
        pipeline: store.pipelineMetrics,
        status: store.lastSyncStatus,
      });
    }

    return sendJson(res, 404, { ok: false, error: "Route not found" });
  } catch (err) {
    return sendJson(res, 502, { ok: false, error: err.message });
  }
}

if (require.main === module) {
  const port = Number(process.env.PORT) || 8787;
  const server = http.createServer(handleApiRequest);
  server.listen(port, () => {
    console.log(`NeliPlay Hongniu Backend listening on port ${port}`);
  });
}

module.exports = {
  CONFIG,
  store,
  handleApiRequest,
  syncProviderCatalog,
  testAllEndpoints,
  checkEndpointHealth,
  runFailoverHealthCheck,
  verifyPrimaryRecovery,
  manualSwitchDomain,
  fetchProviderWithFailover,
  normalizeCategory,
  normalizeVodRecord,
  normalizeVodRecordWithReason,
  upsertNormalizedItemsWithMetrics,
  parsePlaySourcesAndEpisodes,
  parseXmlMinimal,
};
