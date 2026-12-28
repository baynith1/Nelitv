const {
  APP_IDENTITY,
  getBundledCatalogPaths,
  getCdnBaseUrl,
  readJsonFileSafe,
} = require("./platformConfig");
const { isMidnightContentItem } = require("./secureStore");
const { ANDROID_EMBEDDED_LIVE_CHANNELS } = require("./androidLiveChannels");

const STREAMZONE_CHANNELS_API_URL = "https://streamzone.fun/api/channels";
const SPIDERMAN_BRAND_NEW_DAY_POSTER = "../../assets/img_spiderman_brand_new_day.jpg";

const FETCH_TIMEOUT_MS = 10_000;
const HONGNIU_TIMEOUT_MS = 7_500;

/**
 * Official NeliPlay Live TV channel logo mapping — mirrors Android ChannelRepository.kt
 * so Live TV cards display genuine broadcast logos rather than empty text boxes.
 */
const OFFICIAL_CHANNEL_LOGOS = Object.freeze({
  azamsport1: "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
  azamsports1: "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
  azamsports1hd: "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
  azamsport2: "https://i.ibb.co/Y7Cj3Wtj/azam-sport-2-01.png",
  azamsports2: "https://i.ibb.co/Y7Cj3Wtj/azam-sport-2-01.png",
  azamsports2hd: "https://i.ibb.co/Y7Cj3Wtj/azam-sport-2-01.png",
  azamsport3: "https://i.ibb.co/2YfLQ545/1000221070.png",
  azamsports3: "https://i.ibb.co/2YfLQ545/1000221070.png",
  azamsports3hd: "https://i.ibb.co/2YfLQ545/1000221070.png",
  azamsport4: "https://i.ibb.co/SwtFQNsh/1000221063.jpg",
  azamsports4: "https://i.ibb.co/SwtFQNsh/1000221063.jpg",
  azamsports4hd: "https://i.ibb.co/SwtFQNsh/1000221063.jpg",
  azamsport5: "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
  azamsports5: "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
  azamsports5hd: "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
  azamone: "https://i.ibb.co/8gtr1n42/1000221072.jpg",
  azamxtra: "https://i.ibb.co/8gtr1n42/1000221072.jpg",
  azamtwo: "https://i.ibb.co/Z6sdp2tg/1000221074.jpg",
  sinemazetu: "https://i.ibb.co/twBGTs4s/1000221073.jpg",
  azammovies: "https://i.ibb.co/twBGTs4s/1000221073.jpg",
  utv: "https://i.ibb.co/N2nCDLwD/1000221071.png",
  utvtanzania: "https://i.ibb.co/N2nCDLwD/1000221071.png",
  zbc: "https://i.ibb.co/xtynWQsN/1000221078.png",
  zbc2: "https://i.ibb.co/xtynWQsN/1000221078.png",
  wasafitv: "https://i.ibb.co/W4PYYhRV/157731247083407-Y3-Jvc-Cwx-MTQ0-LDg5-NCww-LDU4-OA.png",
  wasafi: "https://i.ibb.co/W4PYYhRV/157731247083407-Y3-Jvc-Cwx-MTQ0-LDg5-NCww-LDU4-OA.png",
  crowntv: "https://i.ibb.co/GfWDtdQT/1000221075.png",
  crown: "https://i.ibb.co/GfWDtdQT/1000221075.png",
  kix: "https://i.ibb.co/ch6qGQT3/KIX-logo-svg.png",
  kixmovies: "https://i.ibb.co/ch6qGQT3/KIX-logo-svg.png",
});

// Mirrors HongniuApiService.kt category IDs
const HONGNIU_SHORT_DRAMA_TYPE_IDS = new Set([30, 43, 44, 45, 46, 47, 48, 49, 51]);
const HONGNIU_SERIES_TYPE_IDS = new Set([2, 12, 13, 14, 15, 16, 17, 18, 4, 36, 37, 38]);
const HONGNIU_TYPE_GENRE_MAP = Object.freeze({
  1: "Movies",
  5: "Action",
  6: "Comedy",
  7: "Romance",
  8: "Sci-Fi",
  9: "Horror",
  10: "Drama",
  11: "War",
  19: "Documentary",
  20: "Anime",
  2: "TV Series",
  12: "Chinese Drama",
  13: "HK & Macau Drama",
  14: "Japanese Drama",
  15: "Western Series",
  16: "Taiwanese Drama",
  17: "Thai Drama",
  18: "Korean Drama",
  4: "Anime",
  30: "Short Drama",
  43: "Short Drama",
  44: "Short Drama",
  45: "Short Drama",
  46: "Short Drama",
  47: "Short Drama",
  48: "Short Drama",
  49: "Short Drama",
  51: "AI Drama",
});

async function fetchJsonWithTimeout(fetchImpl, url, headers = {}, timeoutMs = FETCH_TIMEOUT_MS) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetchImpl(url, {
      headers: {
        Accept: "application/json, text/plain, */*",
        "User-Agent": "NeliPlay-Desktop/5.7.0",
        ...headers,
      },
      signal: controller.signal,
    });
    if (!res || !res.ok) return null;
    if (typeof res.json === "function") {
      return await res.json();
    }
    if (typeof res.text === "function") {
      return JSON.parse(await res.text());
    }
    return null;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function fetchHongniuJson(fetchImpl, queryParams, timeoutMs = HONGNIU_TIMEOUT_MS) {
  const endpoints = APP_IDENTITY.hongniuEndpoints || [
    "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
  ];
  const qs = new URLSearchParams(queryParams).toString();
  for (const base of endpoints) {
    const url = `${base}${base.includes("?") ? "&" : "?"}${qs}`;
    const data = await fetchJsonWithTimeout(fetchImpl, url, {}, timeoutMs);
    if (data && (Array.isArray(data.list) || Array.isArray(data.class))) {
      return data;
    }
    // Provider-documented fallback: try http:// if https:// timed out or failed TLS
    if (url.startsWith("https://")) {
      const httpUrl = `http://${url.slice("https://".length)}`;
      const fallbackData = await fetchJsonWithTimeout(fetchImpl, httpUrl, {}, Math.min(timeoutMs, 5000));
      if (fallbackData && (Array.isArray(fallbackData.list) || Array.isArray(fallbackData.class))) {
        return fallbackData;
      }
    }
  }
  return null;
}

function normalizeText(value) {
  return String(value || "")
    .toLowerCase()
    .replace(/['’`\-_.:,!?()[\]]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function compactText(value) {
  return normalizeText(value).replace(/\s+/g, "");
}

function isSpiderManBrandNewDay(title, originalTitle = "", tmdbId = null) {
  if (Number(tmdbId) === 969681) return true;
  const combined = `${title || ""} ${originalTitle || ""}`.toLowerCase();
  const compact = compactText(combined);
  if (compact.includes("spidermanbrandnewday") || compact.includes("spiderbrandnewday")) return true;
  if (compact.includes("spiderman4") && (compact.includes("newday") || compact.includes("2026"))) return true;
  if (combined.includes("spider") && combined.includes("brand new day")) return true;
  if (combined.includes("spider") && combined.includes("new day") && !combined.includes("no way home")) return true;
  if (combined.includes("蜘蛛侠") && (combined.includes("崭新之日") || combined.includes("全新之日"))) return true;
  return false;
}

function resolveExemptPoster(title, originalTitle = "", tmdbId = null) {
  if (isSpiderManBrandNewDay(title, originalTitle, tmdbId)) {
    return SPIDERMAN_BRAND_NEW_DAY_POSTER;
  }
  return "";
}

function cleanPosterUrl(rawUrl) {
  const clean = String(rawUrl || "").trim();
  if (!clean || clean.endsWith("/null") || clean.endsWith("null")) return "";
  if (/^\.\.\/\.\.\/assets\/[a-zA-Z0-9._-]+\.(?:png|jpe?g|webp)$/i.test(clean)) return clean;
  if (clean.startsWith("//")) return `https:${clean}`;
  if (clean.startsWith("/") && !clean.startsWith("//")) {
    return `https://image.tmdb.org/t/p/w500${clean}`;
  }
  if (clean.toLowerCase().startsWith("http://image.tmdb.org")) {
    return `https://${clean.slice("http://".length)}`;
  }
  if (/^https?:\/\//i.test(clean)) return clean;
  return "";
}

function resolveChannelLogo(name, rawLogoUrl) {
  const explicit = cleanPosterUrl(rawLogoUrl);
  if (explicit) return explicit;
  const key = compactText(name);
  if (OFFICIAL_CHANNEL_LOGOS[key]) return OFFICIAL_CHANNEL_LOGOS[key];
  for (const [k, url] of Object.entries(OFFICIAL_CHANNEL_LOGOS)) {
    if (key.includes(k) || k.includes(key)) return url;
  }
  return "";
}

function parseEpisodeString(rawStr, index, seasonNumber = 1) {
  const text = String(rawStr || "").trim();
  const match = text.match(/^(.*?)\s*\((https?:\/\/[^)]+)\)\s*$/i);
  if (match) {
    const label = match[1].trim() || `Episode ${index + 1}`;
    const url = match[2].trim();
    const numMatch = label.match(/(\d+)/);
    const epNum = numMatch ? Number(numMatch[1]) : index + 1;
    return {
      id: `s${seasonNumber}_e${epNum}_${index}`,
      seasonNumber,
      episodeNumber: epNum,
      title: `Episode ${epNum}`,
      label,
      streamUrl: url,
      language: "Swahili",
    };
  }
  if (/^https?:\/\//i.test(text)) {
    return {
      id: `s${seasonNumber}_e${index + 1}_${index}`,
      seasonNumber,
      episodeNumber: index + 1,
      title: `Episode ${index + 1}`,
      label: `ep ${String(index + 1).padStart(2, "0")}`,
      streamUrl: text,
      language: "Swahili",
    };
  }
  return null;
}

function parseHongniuPlayUrl(playUrlRaw) {
  const text = String(playUrlRaw || "").trim();
  if (!text) return [];
  const groups = text.split("$$$");
  const bestGroup =
    groups.find((g) => g.toLowerCase().includes(".m3u8")) ||
    groups.find((g) => g.toLowerCase().includes(".mp4")) ||
    groups[0] ||
    "";
  const parts = bestGroup.split("#").filter(Boolean);
  const results = [];
  for (let i = 0; i < parts.length; i += 1) {
    const part = parts[i].trim();
    const dollarIdx = part.indexOf("$");
    const rawLabel = dollarIdx > 0 ? part.slice(0, dollarIdx).trim() : `Episode ${i + 1}`;
    const url = dollarIdx > 0 ? part.slice(dollarIdx + 1).trim() : part;
    if (/^https?:\/\//i.test(url)) {
      const epNumMatch = rawLabel.match(/(\d+)/);
      const epNum = epNumMatch ? Number(epNumMatch[1]) : i + 1;
      const cleanTitle =
        rawLabel && !/^https?:\/\//i.test(rawLabel) ? rawLabel : `Episode ${epNum}`;
      results.push({
        id: `s1_e${epNum}_${i}`,
        seasonNumber: 1,
        episodeNumber: epNum,
        title: cleanTitle,
        label: cleanTitle,
        streamUrl: url,
        language: "Original",
      });
    }
  }
  return results;
}

function classifyContentItem(raw) {
  const typeId = Number(raw.type_id || raw.typeId || 0);
  const typeNameLower = String(raw.type_name || "").toLowerCase();
  const isMatureHongniu =
    typeNameLower.includes("伦理") ||
    typeNameLower.includes("福利") ||
    typeNameLower.includes("成人") ||
    typeNameLower.includes("mature");

  const isAdult = isMatureHongniu || isMidnightContentItem(raw);
  const typeLower = String(raw.type || "").toLowerCase();
  const tagLower = String(raw.contentTypeTag || "").toLowerCase();
  const genreLower = String(raw.genre || raw.type_name || "").toLowerCase();

  const isShortTv =
    !isAdult &&
    (raw.isShortTv === true ||
      HONGNIU_SHORT_DRAMA_TYPE_IDS.has(typeId) ||
      typeLower === "short" ||
      typeLower === "short_tv" ||
      typeLower === "shorttv" ||
      typeLower === "short_drama" ||
      tagLower === "short_tv" ||
      tagLower === "short_drama" ||
      genreLower.includes("short drama") ||
      genreLower.includes("short tv") ||
      genreLower.includes("mini drama") ||
      genreLower.includes("ai drama") ||
      genreLower.includes("短剧") ||
      genreLower.includes("漫剧"));

  const isSeries =
    !isShortTv &&
    (raw.isSeries === true ||
      HONGNIU_SERIES_TYPE_IDS.has(typeId) ||
      typeLower === "series" ||
      typeLower === "tv" ||
      typeLower === "drama" ||
      typeLower === "anime" ||
      (Array.isArray(raw.episodes) && raw.episodes.length > 1) ||
      (Array.isArray(raw.seasons) && raw.seasons.length > 0));

  const normalizedType = isAdult
    ? "adult"
    : isShortTv
    ? "short_tv"
    : isSeries
    ? "series"
    : "movie";

  return { isAdult, isShortTv, isSeries, normalizedType };
}

function normalizeSwahiliMovie(raw, index) {
  const title = String(raw.title || "").trim();
  const streamUrl = String(raw.streamUrl || "").trim();
  if (!title) return null;
  const id = `sw_movie_${raw.tmdbId || raw.number || index}`;
  const isSwahili = String(raw.lang || "sw").toLowerCase() === "sw";
  const exemptPoster = resolveExemptPoster(title, title, raw.tmdbId);
  return {
    id,
    title,
    originalTitle: title,
    posterUrl: exemptPoster || cleanPosterUrl(raw.posterUrl),
    backdropUrl: exemptPoster || cleanPosterUrl(raw.backdropUrl || raw.posterUrl),
    genre: String(raw.genre || "Action"),
    country: String(raw.country || "International"),
    releaseYear: String(raw.year || "2025"),
    rating: String(raw.rating || "8.0"),
    duration: String(raw.duration || "1h 55m"),
    synopsis: String(raw.synopsis || "Swahili narrated cinema on NeliPlay."),
    streamUrl,
    playbackSources: streamUrl
      ? [
          {
            label: isSwahili ? "Swahili (DJ Narrated)" : "Original Audio",
            language: isSwahili ? "Swahili" : "Original",
            streamUrl,
            quality: streamUrl.includes("480p") ? "480p" : "HD",
          },
        ]
      : [],
    episodes: [],
    seasons: [],
    language: isSwahili ? "Swahili" : "Original",
    narrated: isSwahili,
    isAdult: false,
    isShortTv: false,
    isSeries: false,
    type: "movie",
    contentTypeTag: "movie",
    downloadEnabled: Boolean(streamUrl),
    source: "swahili_catalog",
    tmdbId: raw.tmdbId || null,
  };
}

function normalizeSwahiliSeriesList(rawSeriesArray) {
  const grouped = new Map();
  for (const entry of rawSeriesArray || []) {
    const name = String(entry.name || entry.title || "").trim();
    if (!name) continue;
    const key = compactText(name);
    const seasonNum = Number(entry.season || 1);
    const parsedEpisodes = (entry.episodes || [])
      .map((ep, idx) => parseEpisodeString(ep, idx, seasonNum))
      .filter(Boolean);

    if (!grouped.has(key)) {
      grouped.set(key, {
        id: `sw_series_${key}`,
        title: name,
        originalTitle: name,
        posterUrl: cleanPosterUrl(entry.posterUrl),
        backdropUrl: cleanPosterUrl(entry.backdropUrl || entry.posterUrl),
        genre: String(entry.genre || "Drama"),
        country: String(entry.country || "International"),
        releaseYear: String(entry.year || "2024"),
        rating: String(entry.rating || "8.4"),
        duration: "Series",
        synopsis: String(
          entry.synopsis || `${name} — Swahili narrated episodes streaming on NeliPlay.`
        ),
        streamUrl: parsedEpisodes[0]?.streamUrl || "",
        playbackSources: [],
        seasons: [],
        episodes: [],
        language: String(entry.lang || "sw").toLowerCase() === "sw" ? "Swahili" : "Original",
        narrated: String(entry.lang || "sw").toLowerCase() === "sw",
        isAdult: false,
        isShortTv: false,
        isSeries: true,
        type: "series",
        contentTypeTag: "series",
        downloadEnabled: true,
        source: "swahili_catalog",
      });
    }

    const item = grouped.get(key);
    if (!item.posterUrl && entry.posterUrl) item.posterUrl = cleanPosterUrl(entry.posterUrl);
    if (!item.backdropUrl && entry.backdropUrl) {
      item.backdropUrl = cleanPosterUrl(entry.backdropUrl);
    }
    if (parsedEpisodes.length > 0) {
      item.seasons.push({
        seasonNumber: seasonNum,
        title: `Season ${seasonNum}`,
        episodes: parsedEpisodes,
      });
      item.episodes.push(...parsedEpisodes);
      if (!item.streamUrl) item.streamUrl = parsedEpisodes[0].streamUrl;
    }
  }

  for (const item of grouped.values()) {
    item.seasons.sort((a, b) => a.seasonNumber - b.seasonNumber);
  }
  return Array.from(grouped.values());
}

function normalizeRemoteCatalogItem(raw, index, fallbackType = "movie") {
  const title = String(raw.title || raw.name || raw.vod_name || "").trim();
  if (!title) return null;

  const isHongniu = Boolean(raw.vod_id || raw.vod_play_url || raw.vod_pic);
  const rawId = String(
    raw.id || (raw.vod_id ? `hn_${raw.vod_id}` : `cdn_${fallbackType}_${index}`)
  );
  const parsedEpisodes = Array.isArray(raw.episodes)
    ? raw.episodes
        .map((ep, i) => {
          if (typeof ep === "string") return parseEpisodeString(ep, i, 1);
          const url = String(ep?.streamUrl || ep?.url || "").trim();
          if (!url) return null;
          return {
            id: String(ep.id || `${rawId}_ep_${i + 1}`),
            seasonNumber: Number(ep.seasonNumber || ep.season || 1),
            episodeNumber: Number(ep.episodeNumber || ep.number || i + 1),
            title: String(ep.title || ep.name || `Episode ${i + 1}`),
            label: String(ep.label || ep.title || `Ep ${i + 1}`),
            streamUrl: url,
            language: String(ep.language || "Original"),
          };
        })
        .filter(Boolean)
    : raw.vod_play_url
    ? parseHongniuPlayUrl(raw.vod_play_url)
    : [];

  const directStream =
    String(raw.streamUrl || raw.stream_url || raw.videoUrl || "").trim() ||
    parsedEpisodes[0]?.streamUrl ||
    "";

  const classification = classifyContentItem({
    ...raw,
    id: rawId,
    type: raw.type || fallbackType,
    episodes: parsedEpisodes,
  });

  const seasonsMap = new Map();
  for (const ep of parsedEpisodes) {
    const sNum = ep.seasonNumber || 1;
    if (!seasonsMap.has(sNum)) {
      seasonsMap.set(sNum, { seasonNumber: sNum, title: `Season ${sNum}`, episodes: [] });
    }
    seasonsMap.get(sNum).episodes.push(ep);
  }
  const seasons = Array.from(seasonsMap.values()).sort((a, b) => a.seasonNumber - b.seasonNumber);

  const lang =
    raw.narrated || String(raw.lang || raw.language || "").toLowerCase().includes("sw")
      ? "Swahili"
      : String(raw.language || raw.vod_lang || "Original");

  const sources = [];
  if (directStream) {
    sources.push({
      label: lang === "Swahili" ? "Swahili (DJ Narrated)" : "Original Audio",
      language: lang,
      streamUrl: directStream,
      quality: "HD",
    });
  }
  if (Array.isArray(raw.playbackSources)) {
    for (const s of raw.playbackSources) {
      if (s?.streamUrl && !sources.some((x) => x.streamUrl === s.streamUrl)) {
        sources.push({
          label: String(s.label || s.language || "Stream"),
          language: String(s.language || "Original"),
          streamUrl: String(s.streamUrl),
          quality: String(s.quality || "HD"),
        });
      }
    }
  }

  const mappedGenre =
    HONGNIU_TYPE_GENRE_MAP[Number(raw.type_id || 0)] ||
    raw.genre ||
    (classification.isAdult
      ? "Midnight 18+"
      : classification.isShortTv
      ? "Short Drama"
      : raw.type_name || "Entertainment");

  const originalTitle = String(
    raw.originalTitle || raw.original_title || raw.vod_en || raw.vod_sub || title
  );
  const exemptPoster = resolveExemptPoster(title, originalTitle, raw.tmdbId || raw.tmdb_id);
  const posterUrl = exemptPoster || cleanPosterUrl(raw.posterUrl || raw.poster || raw.vod_pic);
  const backdropUrl =
    exemptPoster ||
    cleanPosterUrl(raw.backdropUrl || raw.backdrop || raw.posterUrl || raw.poster || raw.vod_pic);

  return {
    id: rawId,
    vodId: raw.vod_id ? String(raw.vod_id) : "",
    title,
    originalTitle,
    posterUrl,
    backdropUrl,
    genre: String(mappedGenre),
    country: String(raw.country || raw.vod_area || "International"),
    releaseYear: String(raw.releaseYear || raw.year || raw.vod_year || "2025"),
    rating: String(raw.rating || raw.vod_score || (classification.isAdult ? "18+" : "7.8")),
    duration: String(
      raw.duration ||
        raw.vod_remarks ||
        (classification.isShortTv ? "Short TV" : classification.isSeries ? "Series" : "HD")
    ),
    synopsis: String(
      raw.synopsis || raw.overview || raw.description || raw.vod_content || raw.vod_blurb || ""
    )
      .replace(/<[^>]+>/g, "")
      .trim(),
    streamUrl: directStream,
    playbackSources: sources,
    episodes: parsedEpisodes,
    seasons,
    language: lang,
    narrated: lang === "Swahili",
    isAdult: classification.isAdult,
    isShortTv: classification.isShortTv,
    isSeries: classification.isSeries,
    type: classification.normalizedType,
    contentTypeTag: String(raw.contentTypeTag || classification.normalizedType),
    downloadEnabled:
      raw.downloadEnabled !== undefined
        ? Boolean(raw.downloadEnabled)
        : !classification.isAdult && Boolean(directStream || parsedEpisodes.length > 0),
    source: String(raw.source || (isHongniu ? "hongniu_api" : "cloudflare_cdn")),
  };
}

function mergeDuplicateItems(items) {
  const byKey = new Map();
  for (const item of items) {
    if (!item || !item.title) continue;
    const bucket = item.isAdult ? "adult" : item.isShortTv ? "short" : item.isSeries ? "series" : "movie";
    const key = `${bucket}::${compactText(item.title)}`;
    if (!byKey.has(key)) {
      byKey.set(key, {
        ...item,
        playbackSources: [...(item.playbackSources || [])],
        episodes: [...(item.episodes || [])],
        seasons: [...(item.seasons || [])],
      });
      continue;
    }
    const existing = byKey.get(key);
    for (const src of item.playbackSources || []) {
      if (src.streamUrl && !existing.playbackSources.some((s) => s.streamUrl === src.streamUrl)) {
        existing.playbackSources.push(src);
      }
    }
    if (item.narrated && !existing.narrated) {
      existing.narrated = true;
      existing.language = "Swahili & Original";
    }
    if (!existing.posterUrl && item.posterUrl) existing.posterUrl = item.posterUrl;
    if (!existing.backdropUrl && item.backdropUrl) existing.backdropUrl = item.backdropUrl;
    if (!existing.synopsis && item.synopsis) existing.synopsis = item.synopsis;
    if (!existing.streamUrl && item.streamUrl) existing.streamUrl = item.streamUrl;
    if (existing.episodes.length === 0 && Array.isArray(item.episodes) && item.episodes.length > 0) {
      existing.episodes = [...item.episodes];
      existing.seasons = Array.isArray(item.seasons) ? [...item.seasons] : [];
    }
    const exempt = resolveExemptPoster(existing.title, existing.originalTitle, existing.tmdbId);
    if (exempt) {
      existing.posterUrl = exempt;
      existing.backdropUrl = exempt;
    }
  }
  return Array.from(byKey.values()).map((entry) => {
    const exempt = resolveExemptPoster(entry.title, entry.originalTitle, entry.tmdbId);
    if (exempt) {
      return { ...entry, posterUrl: exempt, backdropUrl: exempt };
    }
    return entry;
  });
}

function resolveLiveChannelCategory(raw, name) {
  const explicitCat = String(raw.category || "").trim();
  if (explicitCat) {
    const c = explicitCat.toLowerCase();
    if (c.includes("sport")) return "Sports";
    if (c.includes("movie") || c.includes("cinema")) return "Movies";
    if (c.includes("kid") || c.includes("cartoon") || c.includes("anim")) return "Kids";
    if (c.includes("music") || c.includes("culture")) return "Music & Culture";
    if (c.includes("doc")) return "Documentary";
    if (c === "news") return "News";
    return explicitCat;
  }
  const cats = Array.isArray(raw.categories)
    ? raw.categories.map((x) => String(x || "").toLowerCase()).join(" ")
    : "";
  const lowerName = `${name} ${cats}`.toLowerCase();
  if (
    lowerName.includes("sport") ||
    lowerName.includes("espn") ||
    lowerName.includes("mutv") ||
    lowerName.includes("fifa") ||
    lowerName.includes("real madrid") ||
    lowerName.includes("inter tv") ||
    lowerName.includes("wwe") ||
    lowerName.includes("lfc tv") ||
    lowerName.includes("red bull")
  ) {
    return "Sports";
  }
  if (
    lowerName.includes("sinema") ||
    lowerName.includes("kix") ||
    lowerName.includes("movie") ||
    lowerName.includes("cinema") ||
    lowerName.includes("mbc 2") ||
    lowerName.includes("mbc 4") ||
    lowerName.includes("mbc action")
  ) {
    return "Movies";
  }
  if (
    lowerName.includes("kid") ||
    lowerName.includes("cartoon") ||
    lowerName.includes("tom and jerry") ||
    lowerName.includes("nick jr") ||
    lowerName.includes("lego") ||
    lowerName.includes("moonbug") ||
    lowerName.includes("baby tv") ||
    lowerName.includes("cbeebies") ||
    lowerName.includes("tiny pop") ||
    lowerName.includes("pop animation") ||
    lowerName.includes("mbc 3") ||
    lowerName.includes("fix & foxi") ||
    lowerName.includes("anime")
  ) {
    return "Kids";
  }
  if (
    lowerName.includes("wasafi") ||
    lowerName.includes("crown") ||
    lowerName.includes("music") ||
    lowerName.includes("trace")
  ) {
    return "Music & Culture";
  }
  if (lowerName.includes("doc") || lowerName.includes("safari") || lowerName.includes("wild") || lowerName.includes("foodies")) {
    return "Documentary";
  }
  if (
    lowerName.includes("news") ||
    lowerName.includes("cnn") ||
    lowerName.includes("al jazeera") ||
    lowerName.includes("cgtn") ||
    lowerName.includes("finance") ||
    lowerName.includes("tbc 1") ||
    lowerName.includes("ntv") ||
    lowerName.includes("tv47")
  ) {
    return "News";
  }
  return "News & Entertainment";
}

function normalizeLiveChannel(raw, index, cdnToken = "") {
  const name = String(raw.name || raw.title || "").trim();
  let streamUrl = String(raw.streamUrl || raw.stream_url || raw.url || "").trim();
  if (!name || !streamUrl) return null;

  const rawFormat = String(raw.streamFormat || raw.stream_format || "").toLowerCase();
  if (rawFormat === "embedded") return null;

  if (cdnToken && streamUrl.includes("cdntoken=")) {
    streamUrl = streamUrl.replace(/cdntoken=[^&]+/i, `cdntoken=${encodeURIComponent(cdnToken)}`);
  }

  let backupStreamUrl = String(raw.backupStreamUrl || raw.backup_stream_url || "").trim();
  if (cdnToken && backupStreamUrl.includes("cdntoken=")) {
    backupStreamUrl = backupStreamUrl.replace(/cdntoken=[^&]+/i, `cdntoken=${encodeURIComponent(cdnToken)}`);
  }

  const format = rawFormat || (streamUrl.toLowerCase().includes(".mpd") ? "dash" : "hls");
  const category = resolveLiveChannelCategory(raw, name);

  return {
    id: String(raw.id || `live_${index}`),
    name,
    title: name,
    description: String(raw.description || "").trim(),
    category,
    streamFormat: format,
    streamUrl,
    backupStreamUrl,
    clearKeys:
      raw.clearKeys && typeof raw.clearKeys === "object" && Object.keys(raw.clearKeys).length > 0
        ? raw.clearKeys
        : null,
    logoUrl: resolveChannelLogo(name, raw.logoUrl || raw.thumbnailUrl || raw.logo),
    country: String(raw.country || "").trim(),
    isAzam: Boolean(raw.isAzam),
    isLive: true,
    type: "live_tv",
    downloadEnabled: false,
  };
}

function mergeLiveChannels(primaryList = [], extraList = [], cdnToken = "") {
  const byKey = new Map();
  const ingest = (list, isPrimary) => {
    for (let i = 0; i < (list || []).length; i += 1) {
      const normalized = list[i]?.isLive
        ? list[i]
        : normalizeLiveChannel(list[i], i, cdnToken);
      if (!normalized || !normalized.name || !normalized.streamUrl) continue;
      const key = compactText(normalized.name);
      if (!key) continue;
      if (!byKey.has(key)) {
        byKey.set(key, { ...normalized });
      } else {
        const existing = byKey.get(key);
        // Preserve higher-priority tokenized streamUrl & clearKeys, enrich missing metadata
        if (isPrimary && normalized.streamUrl) {
          existing.streamUrl = normalized.streamUrl;
          existing.streamFormat = normalized.streamFormat;
          if (normalized.clearKeys) existing.clearKeys = normalized.clearKeys;
        }
        if (!existing.clearKeys && normalized.clearKeys) existing.clearKeys = normalized.clearKeys;
        if (!existing.logoUrl && normalized.logoUrl) existing.logoUrl = normalized.logoUrl;
        if (!existing.backupStreamUrl && normalized.backupStreamUrl) {
          existing.backupStreamUrl = normalized.backupStreamUrl;
        }
        if (!existing.description && normalized.description) {
          existing.description = normalized.description;
        }
        if (!existing.country && normalized.country) existing.country = normalized.country;
        if (normalized.isAzam) existing.isAzam = true;
      }
    }
  };
  ingest(primaryList, true);
  ingest(extraList, false);
  return Array.from(byKey.values());
}

function buildSearchQueryVariants(cleanQuery, imdbSuggestions = []) {
  const variants = new Set([cleanQuery]);
  const lower = cleanQuery.toLowerCase().trim();

  // Split common compound superhero/franchise words (e.g. "spiderman" -> "spider-man", "spider man")
  const compoundSplits = [
    [/^spider\s*man/i, ["Spider-Man", "Spider Man"]],
    [/^iron\s*man/i, ["Iron Man"]],
    [/^bat\s*man/i, ["Batman", "Bat-Man"]],
    [/^super\s*man/i, ["Superman"]],
    [/^ant\s*man/i, ["Ant-Man"]],
    [/^dead\s*pool/i, ["Deadpool"]],
    [/^john\s*wick/i, ["John Wick"]],
    [/^fast\s*and\s*furious/i, ["Fast & Furious"]],
    [/^money\s*heist/i, ["Money Heist"]],
    [/^squid\s*game/i, ["Squid Game"]],
  ];
  for (const [regex, alts] of compoundSplits) {
    if (regex.test(lower)) {
      for (const a of alts) variants.add(a);
    }
  }

  // Also include the top IMDb canonical title if it closely matches the user's compact query
  const compactQ = compactText(cleanQuery);
  for (const s of imdbSuggestions || []) {
    const compactS = compactText(s);
    if (compactS && (compactS === compactQ || compactS.startsWith(compactQ))) {
      variants.add(s);
      if (variants.size >= 4) break;
    }
  }

  return Array.from(variants).slice(0, 4);
}

function scoreSearchMatch(item, queryNorm, queryCompact) {
  const titleNorm = normalizeText(item.title || item.name);
  const titleCompact = compactText(item.title || item.name);
  const origNorm = normalizeText(item.originalTitle || "");
  const origCompact = compactText(item.originalTitle || "");
  const genreNorm = normalizeText(item.genre || item.category || "");

  if (titleCompact === queryCompact || titleNorm === queryNorm) return 100;
  if (titleNorm.startsWith(queryNorm) || titleCompact.startsWith(queryCompact)) return 85;
  if (titleNorm.includes(queryNorm) || titleCompact.includes(queryCompact)) return 70;
  if (origNorm && (origNorm.includes(queryNorm) || origCompact.includes(queryCompact))) {
    return 65;
  }

  const tokens = queryNorm.split(" ").filter((t) => t.length >= 2);
  if (tokens.length > 0) {
    const matched = tokens.filter(
      (t) => titleNorm.includes(t) || titleCompact.includes(t) || genreNorm.includes(t)
    );
    if (matched.length === tokens.length) return 60;
    if (matched.length > 0) return Math.round((matched.length / tokens.length) * 45);
  }
  return 0;
}

function createCatalogService({ fetchImpl = global.fetch, store, locationService = null, onAnnouncement = () => {} } = {}) {
  let cachedCatalog = null;
  let cachedChannels = null;
  let lastSyncMs = 0;
  const remoteSearchCache = new Map();
  const REMOTE_SEARCH_CACHE_TTL_MS = 5 * 60 * 1000;

  function loadBundledLocalData() {
    const paths = getBundledCatalogPaths();
    const movieJson = readJsonFileSafe(paths.moviesPath);
    const seriesJson = readJsonFileSafe(paths.seriesPath);
    const channelsJson = readJsonFileSafe(paths.channelsPath);
    const cdnTokenJson = readJsonFileSafe(paths.cdnTokenPath);

    const localMovies = (movieJson?.movies || [])
      .map((m, i) => normalizeSwahiliMovie(m, i))
      .filter(Boolean);
    const localSeries = normalizeSwahiliSeriesList(seriesJson?.series || []);
    const token = String(cdnTokenJson?.token || cdnTokenJson?.cdnToken || "").trim();
    const bundledJsonChannels = (channelsJson?.channels || [])
      .map((c, i) => normalizeLiveChannel(c, i, token))
      .filter(Boolean);
    const localChannels = mergeLiveChannels(
      bundledJsonChannels,
      ANDROID_EMBEDDED_LIVE_CHANNELS,
      token
    );

    return { localMovies, localSeries, localChannels, token };
  }

  async function checkBackendContentAnnouncements() {
    const urls = APP_IDENTITY.webBackendConfigUrls || [];
    for (const url of urls) {
      const cfg = await fetchJsonWithTimeout(fetchImpl, url, {}, 5000).catch(() => null);
      if (!cfg || typeof cfg !== "object") continue;
      const annObj = cfg.announcement || cfg.notice;
      const msg =
        typeof annObj === "string"
          ? annObj.trim()
          : annObj && annObj.enabled !== false && annObj.active !== false
          ? String(annObj.message || annObj.text || annObj.title || "").trim()
          : "";
      if (msg) {
        const id = (typeof annObj === "object" && annObj.id) || `ann_${msg.slice(0, 32)}`;
        onAnnouncement({ id, message: msg });
      }
      return;
    }
  }

  /**
   * Hydrates Short TV (short_drama) and Midnight (mature_romance) directly from NeliPlay's
   * Hongniu MacCMS JSON endpoints (mirroring Android's HongniuApiService.kt) when Cloudflare
   * catalog.json doesn't populate them.
   */
  async function fetchHongniuCategoryFeeds() {
    const results = [];
    try {
      // Discover dynamic category IDs (especially Mature/Midnight & Short Drama)
      const [shortDramaRes, aiDramaRes, listMetaRes] = await Promise.all([
        fetchHongniuJson(fetchImpl, { ac: "detail", t: "30", pg: "1" }, HONGNIU_TIMEOUT_MS).catch(() => null),
        fetchHongniuJson(fetchImpl, { ac: "detail", t: "51", pg: "1" }, HONGNIU_TIMEOUT_MS).catch(() => null),
        fetchHongniuJson(fetchImpl, { ac: "list", pg: "1" }, 5500).catch(() => null),
      ]);

      const addHongniuList = (payload, fallbackType) => {
        if (!Array.isArray(payload?.list)) return;
        for (let i = 0; i < payload.list.length; i += 1) {
          const item = normalizeRemoteCatalogItem(payload.list[i], i, fallbackType);
          if (item && (item.streamUrl || item.episodes.length > 0)) {
            results.push(item);
          }
        }
      };

      addHongniuList(shortDramaRes, "short_tv");
      addHongniuList(aiDramaRes, "short_tv");

      // Discover dynamic Mature / Short Drama type IDs from provider's `class` list
      const classes = Array.isArray(listMetaRes?.class) ? listMetaRes.class : [];
      const matureClass = classes.find((c) => {
        const n = String(c?.type_name || "");
        return n.includes("伦理") || n.includes("福利") || n.includes("成人") || /mature|adult/i.test(n);
      });
      const extraShortClass =
        results.filter((r) => r.type === "short_tv").length < 8
          ? classes.find((c) => {
              const id = Number(c?.type_id || 0);
              const n = String(c?.type_name || "");
              return (
                id !== 30 &&
                id !== 51 &&
                (HONGNIU_SHORT_DRAMA_TYPE_IDS.has(id) || n.includes("短剧") || n.includes("漫剧"))
              );
            })
          : null;

      const extraCalls = [];
      if (matureClass?.type_id) {
        extraCalls.push(
          fetchHongniuJson(fetchImpl, { ac: "detail", t: String(matureClass.type_id), pg: "1" }, HONGNIU_TIMEOUT_MS)
            .then((data) => addHongniuList(data, "adult"))
            .catch(() => {})
        );
      }
      if (extraShortClass?.type_id) {
        extraCalls.push(
          fetchHongniuJson(
            fetchImpl,
            { ac: "detail", t: String(extraShortClass.type_id), pg: "1" },
            HONGNIU_TIMEOUT_MS
          )
            .then((data) => addHongniuList(data, "short_tv"))
            .catch(() => {})
        );
      }
      if (extraCalls.length > 0) {
        await Promise.all(extraCalls);
      }
    } catch {
      // Offline / network blocked — handled cleanly
    }
    return results;
  }

  async function syncAll({ force = false } = {}) {
    if (!force && cachedCatalog && Date.now() - lastSyncMs < 5 * 60 * 1000) {
      return applyRegionViews(cachedCatalog, cachedChannels, true, true);
    }

    const { localMovies, localSeries, localChannels, token: localToken } = loadBundledLocalData();

    const [remoteCdn, remoteChannelsRaw, remoteTokenRaw, streamZoneRaw, hongniuCategoryItems] =
      await Promise.all([
        fetchJsonWithTimeout(fetchImpl, APP_IDENTITY.cdnCatalogUrl).catch(() => null),
        fetchJsonWithTimeout(fetchImpl, APP_IDENTITY.githubChannelsRawUrl).catch(() => null),
        fetchJsonWithTimeout(fetchImpl, APP_IDENTITY.githubCdnTokenRawUrl).catch(() => null),
        fetchJsonWithTimeout(fetchImpl, STREAMZONE_CHANNELS_API_URL, {}, 6500).catch(() => null),
        fetchHongniuCategoryFeeds().catch(() => []),
      ]);

    checkBackendContentAnnouncements().catch(() => {});

    const activeToken =
      String(remoteTokenRaw?.token || remoteTokenRaw?.cdnToken || "").trim() || localToken;

    const remoteItems = [];
    if (remoteCdn && typeof remoteCdn === "object") {
      const addBatch = (arr, fallbackType) => {
        if (!Array.isArray(arr)) return;
        for (let i = 0; i < arr.length; i += 1) {
          const item = normalizeRemoteCatalogItem(arr[i], i, fallbackType);
          if (item) remoteItems.push(item);
        }
      };
      addBatch(remoteCdn.movies, "movie");
      addBatch(remoteCdn.series, "series");
      addBatch(remoteCdn.dramas, "series");
      addBatch(remoteCdn.shortTv || remoteCdn.short_tv || remoteCdn.shorts || remoteCdn.shortDramas, "short_tv");
      addBatch(remoteCdn.midnight || remoteCdn.adult || remoteCdn.mature, "adult");
      addBatch(remoteCdn.items || remoteCdn.catalog, "movie");
    }

    const mergedRaw = mergeDuplicateItems([
      ...localMovies,
      ...localSeries,
      ...remoteItems,
      ...(Array.isArray(hongniuCategoryItems) ? hongniuCategoryItems : []),
    ]);

    // Guarantee Short TV is NEVER empty even offline or when Hongniu is unreachable:
    // synthesize curated playable Quick Watch / Short Drama entries from Swahili series/movies if < 8 short_tv items exist.
    const existingShorts = mergedRaw.filter((i) => i.type === "short_tv" && !i.isAdult);
    const synthesizedShorts = [];
    if (existingShorts.length < 8) {
      const needed = 12 - existingShorts.length;
      const candidates = [...localSeries, ...localMovies].filter(
        (i) => !i.isAdult && (i.streamUrl || (Array.isArray(i.episodes) && i.episodes.length > 0))
      );
      for (const src of candidates) {
        if (synthesizedShorts.length >= needed) break;
        const firstEp = Array.isArray(src.episodes) && src.episodes.length > 0 ? src.episodes[0] : null;
        const playableUrl = firstEp?.streamUrl || src.streamUrl;
        if (!playableUrl) continue;
        synthesizedShorts.push({
          ...src,
          id: `short_quick_${src.id}`,
          title: src.title,
          genre: "Short Drama",
          duration: firstEp ? `${src.episodes.length} Mini Eps` : "Quick Watch",
          streamUrl: playableUrl,
          isShortTv: true,
          isSeries: Boolean(firstEp && src.episodes.length > 1),
          type: "short_tv",
          contentTypeTag: "short_tv",
          isFallbackShortTv: true,
          downloadEnabled: Boolean(playableUrl),
        });
      }
    }
    const merged = [...mergedRaw, ...synthesizedShorts];

    const remoteGithubChannels = Array.isArray(remoteChannelsRaw?.channels)
      ? remoteChannelsRaw.channels
          .map((c, i) => normalizeLiveChannel(c, i, activeToken))
          .filter(Boolean)
      : [];
    const streamZoneList = Array.isArray(streamZoneRaw)
      ? streamZoneRaw
      : Array.isArray(streamZoneRaw?.channels)
      ? streamZoneRaw.channels
      : [];
    const streamZoneChannels = streamZoneList
      .map((c, i) => normalizeLiveChannel(c, i, activeToken))
      .filter(Boolean);

    // Merge remote GitHub Azam channels + live StreamZone channels + ALL Android embedded channels
    const mergedChannels = mergeLiveChannels(
      remoteGithubChannels.length > 0 ? remoteGithubChannels : localChannels,
      [...streamZoneChannels, ...ANDROID_EMBEDDED_LIVE_CHANNELS, ...localChannels],
      activeToken
    );

    cachedCatalog = merged;
    cachedChannels = mergedChannels.length > 0 ? mergedChannels : localChannels;
    lastSyncMs = Date.now();

    return applyRegionViews(
      cachedCatalog,
      cachedChannels,
      false,
      Boolean(remoteCdn || (hongniuCategoryItems && hongniuCategoryItems.length > 0))
    );
  }

  function applyRegionViews(catalogList, channelsList, fromCache, syncedRemote) {
    const region = locationService ? locationService.getCurrentRegion() : null;
    const regionalCatalog =
      locationService && region
        ? locationService.applyRegionalCatalogRules(catalogList, region)
        : catalogList;
    const regionalChannels =
      locationService && region
        ? locationService.filterChannelsForRegion(channelsList, region)
        : channelsList;
    return {
      catalog: regionalCatalog,
      channels: regionalChannels,
      region,
      fromCache,
      syncedRemote,
    };
  }

  function buildHomeShelves(catalog, channels) {
    const movies = catalog.filter((i) => i.type === "movie" && !i.isAdult);
    const series = catalog.filter((i) => i.type === "series" && !i.isAdult);
    const shortTv = catalog.filter((i) => i.type === "short_tv" && !i.isAdult);
    const midnight = catalog.filter((i) => i.isAdult);

    // CRITICAL MIDNIGHT RULE: Continue Watching strictly excludes Midnight content
    const continueWatching = store ? store.getHomeContinueWatching() : [];
    const safeContinue = continueWatching.filter((c) => !isMidnightContentItem(c));

    // Featured Hero: pick top movies/series with crisp backdrops (never Midnight)
    const featured = [...movies, ...series]
      .filter((i) => i.backdropUrl || i.posterUrl)
      .slice(0, 6);

    // Top 10 Trending on NeliPlay: ranked blend of top rating, recency, Swahili availability, and artwork
    const topTenTrending = [...movies, ...series]
      .filter((i) => !i.isAdult && (i.posterUrl || i.backdropUrl))
      .sort((a, b) => {
        const score = (x) =>
          Number(x.rating || 7.5) * 10 +
          (Number(x.releaseYear || 2020) >= 2025 ? 8 : 0) +
          (x.narrated ? 4 : 0) +
          (x.isSeries ? 2 : 0);
        return score(b) - score(a);
      })
      .slice(0, 10);

    // Curated Discovery Shelves
    const swahiliOriginals = [...movies, ...series]
      .filter((i) => !i.isAdult && i.narrated)
      .slice(0, 20);

    const actionAndThriller = [...movies, ...series]
      .filter((i) => {
        if (i.isAdult) return false;
        const g = normalizeText(i.genre);
        return (
          g.includes("action") ||
          g.includes("thriller") ||
          g.includes("sci fi") ||
          g.includes("adventure") ||
          g.includes("crime")
        );
      })
      .slice(0, 20);

    // Recommended for You: personalized by favorite/watched genres (excluding Midnight)
    const library = store ? store.getLibrary() : { watchHistory: [], favorites: [] };
    const preferredGenres = new Set(
      [...(library.watchHistory || []), ...(library.favorites || [])]
        .filter((x) => !isMidnightContentItem(x))
        .map((x) => normalizeText(x.genre))
        .filter(Boolean)
    );
    const recommendedPool = [...movies, ...series].filter((i) => !i.isAdult);
    const recommended = [...recommendedPool]
      .sort((a, b) => {
        const aMatch = preferredGenres.has(normalizeText(a.genre)) ? 1 : 0;
        const bMatch = preferredGenres.has(normalizeText(b.genre)) ? 1 : 0;
        if (bMatch !== aMatch) return bMatch - aMatch;
        return Number(b.rating || 0) - Number(a.rating || 0);
      })
      .slice(0, 20);

    const recentlyAdded = [...movies, ...series, ...shortTv]
      .filter((i) => !i.isAdult)
      .sort((a, b) => Number(b.releaseYear || 0) - Number(a.releaseYear || 0))
      .slice(0, 20);

    return {
      featured,
      continueWatching: safeContinue,
      topTenTrending,
      recommended,
      swahiliOriginals,
      actionAndThriller,
      recentlyAdded,
      movies: movies.slice(0, 24),
      series: series.slice(0, 24),
      shortTv: shortTv.slice(0, 24),
      midnight: midnight.slice(0, 24),
      liveTvPreview: (channels || []).slice(0, 16),
    };
  }

  async function searchCatalog({
    query,
    filter = "all",
    genre = "All",
    year = "all",
    sortBy = "relevance",
    includeRemote = true,
  } = {}) {
    const clean = String(query || "").trim();
    const queryNorm = normalizeText(clean);
    const queryCompact = compactText(clean);

    if (!cachedCatalog) {
      // Load bundled local catalog immediately (<15ms) instead of stalling search on a full remote syncAll()
      const bundled = loadBundledLocalData();
      cachedCatalog = bundled.catalog || [];
      cachedChannels = bundled.channels || [];
      syncAll().catch(() => {});
    }

    if (!queryNorm) {
      return {
        query: clean,
        results: [],
        suggestions: [],
        liveMatches: [],
        availableGenres: ["All"],
      };
    }

    const localPool = [...(cachedCatalog || [])];
    const localChannelPool = [...(cachedChannels || [])];

    let remoteSearchItems = [];
    let suggestions = [];

    if (includeRemote && clean.length >= 2) {
      const cacheEntry = remoteSearchCache.get(queryNorm);
      if (cacheEntry && Date.now() - cacheEntry.ts < REMOTE_SEARCH_CACHE_TTL_MS) {
        remoteSearchItems = cacheEntry.items;
        suggestions = cacheEntry.suggestions;
      } else {
        const cdnBase = getCdnBaseUrl();
        const firstChar = clean[0].toLowerCase().replace(/[^a-z0-9]/g, "") || "a";
        const imdbUrl = `https://v2.sg.media-imdb.com/suggestion/${firstChar}/${encodeURIComponent(
          clean.toLowerCase()
        )}.json`;

        // Build query variants synchronously (NEVER wait sequentially for IMDb before querying Edge/Hongniu!)
        const variants = buildSearchQueryVariants(clean, []);
        const collectedEdge = [];
        const collectedHongniu = [];
        let collectedSuggestions = [];

        const tasks = [];

        tasks.push(
          fetchJsonWithTimeout(fetchImpl, imdbUrl, {}, 1100)
            .then((imdbRes) => {
              if (Array.isArray(imdbRes?.d)) {
                collectedSuggestions = imdbRes.d
                  .map((d) => String(d.l || "").trim())
                  .filter((t) => t.length >= 2)
                  .slice(0, 6);
              }
            })
            .catch(() => null)
        );

        for (const variant of variants.slice(0, 2)) {
          tasks.push(
            fetchJsonWithTimeout(
              fetchImpl,
              `${cdnBase}/api/search?q=${encodeURIComponent(variant)}`,
              {},
              1450
            )
              .then((edgeRes) => {
                if (edgeRes) collectedEdge.push(edgeRes);
              })
              .catch(() => null)
          );
          tasks.push(
            fetchHongniuJson(fetchImpl, { ac: "detail", wd: variant }, 1450)
              .then((hnRes) => {
                if (hnRes) collectedHongniu.push(hnRes);
              })
              .catch(() => null)
          );
        }

        // Strict 1.6s ceiling: collect every provider that finishes fast so search ALWAYS returns under 2 seconds!
        let deadlineTimer = null;
        await Promise.race([
          Promise.allSettled(tasks),
          new Promise((resolve) => {
            deadlineTimer = setTimeout(resolve, 1600);
          }),
        ]);
        if (deadlineTimer) clearTimeout(deadlineTimer);

        suggestions = collectedSuggestions;

        for (const edgeRes of collectedEdge) {
          const rawEdgeList = Array.isArray(edgeRes)
            ? edgeRes
            : Array.isArray(edgeRes?.results)
            ? edgeRes.results
            : Array.isArray(edgeRes?.items)
            ? edgeRes.items
            : [];
          for (let i = 0; i < rawEdgeList.length; i += 1) {
            const item = normalizeRemoteCatalogItem(rawEdgeList[i], i, rawEdgeList[i]?.type || "movie");
            if (item) remoteSearchItems.push(item);
          }
        }

        for (const hnRes of collectedHongniu) {
          if (!Array.isArray(hnRes?.list)) continue;
          for (let i = 0; i < hnRes.list.length; i += 1) {
            const item = normalizeRemoteCatalogItem(hnRes.list[i], i, "movie");
            if (item && (item.streamUrl || item.episodes.length > 0)) {
              remoteSearchItems.push(item);
            }
          }
        }

        if (remoteSearchItems.length > 0 || suggestions.length > 0) {
          if (remoteSearchCache.size >= 60) {
            const oldestKey = remoteSearchCache.keys().next().value;
            if (oldestKey !== undefined) remoteSearchCache.delete(oldestKey);
          }
          remoteSearchCache.set(queryNorm, {
            items: remoteSearchItems,
            suggestions,
            ts: Date.now(),
          });
        }
      }
    }

    const combinedItems = mergeDuplicateItems([...localPool, ...remoteSearchItems]);
    // Score against both the user's raw query and hyphen/space normalized variants
    const variantNorms = buildSearchQueryVariants(clean, suggestions).map((v) => ({
      norm: normalizeText(v),
      compact: compactText(v),
    }));

    const scoredEntries = combinedItems
      .map((item) => {
        let best = scoreSearchMatch(item, queryNorm, queryCompact);
        for (const vn of variantNorms) {
          const sc = scoreSearchMatch(item, vn.norm, vn.compact);
          if (sc > best) best = sc;
        }
        return { item, score: best };
      })
      .filter((entry) => entry.score > 0)
      .sort((a, b) => b.score - a.score);

    const scoredItems = scoredEntries.map((entry) => entry.item);

    const liveMatches = localChannelPool
      .map((ch) => ({ ch, score: scoreSearchMatch(ch, queryNorm, queryCompact) }))
      .filter((entry) => entry.score > 0)
      .sort((a, b) => b.score - a.score)
      .map((entry) => entry.ch);

    const localSuggestions = scoredItems
      .filter((i) => (filter === "midnight" ? i.isAdult : !i.isAdult))
      .map((i) => i.title)
      .slice(0, 6);
    const mergedSuggestions = Array.from(new Set([...localSuggestions, ...suggestions])).slice(0, 8);

    const baseFiltered =
      filter === "movies"
        ? scoredItems.filter((i) => i.type === "movie")
        : filter === "series"
        ? scoredItems.filter((i) => i.type === "series")
        : filter === "short_tv"
        ? scoredItems.filter((i) => i.type === "short_tv")
        : filter === "midnight"
        ? scoredItems.filter((i) => i.isAdult)
        : filter === "live_tv"
        ? liveMatches
        : [...scoredItems.filter((i) => !i.isAdult), ...liveMatches];

    const availableGenres = [
      "All",
      ...Array.from(
        new Set(
          baseFiltered
            .filter((i) => !i.isLive)
            .map((i) => String(i.genre || "").trim())
            .filter(Boolean)
        )
      ).slice(0, 12),
    ];

    const normalizedGenre = String(genre || "All").trim().toLowerCase();
    const normalizedYear = String(year || "all").trim().toLowerCase();
    const normalizedSort = String(sortBy || "relevance").trim().toLowerCase();

    let refinedResults = baseFiltered.filter((item) => {
      if (normalizedGenre && normalizedGenre !== "all") {
        if (item.isLive) return false;
        const g = String(item.genre || "").toLowerCase();
        if (!g.includes(normalizedGenre)) return false;
      }
      if (normalizedYear && normalizedYear !== "all") {
        if (item.isLive) return false;
        const y = Number(String(item.releaseYear || "").slice(0, 4)) || 0;
        if (normalizedYear === "older") {
          if (y >= 2024 || y === 0) return false;
        } else {
          if (String(y) !== normalizedYear) return false;
        }
      }
      return true;
    });

    if (normalizedSort === "newest") {
      refinedResults = [...refinedResults].sort(
        (a, b) => (Number(b.releaseYear || 0) || 0) - (Number(a.releaseYear || 0) || 0)
      );
    } else if (normalizedSort === "rating") {
      refinedResults = [...refinedResults].sort(
        (a, b) => (Number(b.rating || 0) || 0) - (Number(a.rating || 0) || 0)
      );
    }

    return {
      query: clean,
      results: refinedResults,
      suggestions: mergedSuggestions,
      liveMatches,
      availableGenres,
    };
  }

  async function fetchMediaDetails(item) {
    if (!item || !item.id) return item;
    if (item.streamUrl && (!item.isSeries || (item.episodes && item.episodes.length > 0))) {
      return item;
    }

    // Hydrate Hongniu item directly by vod_id if applicable
    if (item.vodId || String(item.id).startsWith("hn_")) {
      const vodId = item.vodId || String(item.id).replace(/^hn_/, "");
      const hnDetail = await fetchHongniuJson(fetchImpl, { ac: "detail", ids: vodId }, 7000).catch(
        () => null
      );
      const first = Array.isArray(hnDetail?.list) ? hnDetail.list[0] : null;
      if (first) {
        const normalized = normalizeRemoteCatalogItem(first, 0, item.type);
        if (normalized) return { ...item, ...normalized, id: item.id };
      }
    }

    // Hydrate full episodes / playable sources from Cloudflare Edge /api/detail
    const cdnBase = getCdnBaseUrl();
    const detailRes = await fetchJsonWithTimeout(
      fetchImpl,
      `${cdnBase}/api/detail?id=${encodeURIComponent(item.id)}`,
      {},
      8000
    ).catch(() => null);
    if (!detailRes || typeof detailRes !== "object") return item;

    const normalized = normalizeRemoteCatalogItem(
      { ...item, ...detailRes, id: item.id },
      0,
      item.type
    );
    return normalized ? { ...item, ...normalized } : item;
  }

  return {
    loadBundledLocalData,
    syncAll,
    buildHomeShelves,
    searchCatalog,
    fetchMediaDetails,
  };
}

module.exports = {
  OFFICIAL_CHANNEL_LOGOS,
  SPIDERMAN_BRAND_NEW_DAY_POSTER,
  isSpiderManBrandNewDay,
  resolveExemptPoster,
  normalizeText,
  compactText,
  resolveChannelLogo,
  buildSearchQueryVariants,
  parseEpisodeString,
  parseHongniuPlayUrl,
  classifyContentItem,
  mergeDuplicateItems,
  mergeLiveChannels,
  scoreSearchMatch,
  createCatalogService,
};
