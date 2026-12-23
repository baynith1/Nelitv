#!/usr/bin/env node
/**
 * NeliPlay Unlimited Pre-Sync Pipeline (Hongniu VOD API + TMDB Metadata -> Sharded Cloudflare CDN)
 *
 * Zero external npm dependencies (requires Node.js 20+ built-in fetch).
 *
 * Outputs:
 *  1. `public/catalog.json`      — Fast Home Feed (top 3,500 newest & TMDB-enriched items + episodes, < 8 MB)
 *  2. `public/shards/index.json` — Master manifest of ALL archived shards (unlimited: 5,000 -> 100k -> 1M+ titles)
 *  3. `public/shards/s_XXX.json` — Compact sharded archive (2,500 titles per shard, ~1-2 MB each, never hits 25 MiB limit)
 *  4. `public/meta.json`         — Sync metrics, live upstream server totals, and crawl cursor
 *
 * Paired with `src/worker.js` (`/api/search` + `/api/detail`), 100% of upstream titles (even newly uploaded
 * movies not yet crawled into shards) are immediately searchable & playable via Cloudflare Edge.
 */

import fs from "node:fs/promises";
import path from "node:path";

const PUBLIC_DIR = path.resolve("public");
const SHARDS_DIR = path.join(PUBLIC_DIR, "shards");
const CATALOG_PATH = path.join(PUBLIC_DIR, "catalog.json");
const META_PATH = path.join(PUBLIC_DIR, "meta.json");
const SHARDS_INDEX_PATH = path.join(SHARDS_DIR, "index.json");

const HONGNIU_ENDPOINTS = [
  {
    key: "primary_zy2_josn",
    label: "hongniuzy2.com (at/josn)",
    url: process.env.HONGNIU_PRIMARY_JSON_URL || "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
  },
  {
    key: "hnm3u8_zy2_josn",
    label: "hongniuzy2.com (hnm3u8/at/josn)",
    url: process.env.HONGNIU_HNM3U8_JSON_URL || "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/",
  },
  {
    key: "locomotive_zy1_josn",
    label: "cj.hongniuzy1.com (Locomotive backup)",
    url: process.env.HONGNIU_LOCOMOTIVE_JSON_URL || "http://cj.hongniuzy1.com/api.php/provide/vod/at/josn/",
  },
  {
    key: "primary_zy2_http_josn",
    label: "hongniuzy2.com (HTTP downgrade)",
    url: process.env.HONGNIU_PRIMARY_HTTP_URL || "http://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
  },
  {
    key: "backup_zy3_josn",
    label: "hongniuzy3.com (at/josn)",
    url: process.env.HONGNIU_BACKUP_JOSN_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
  },
];

const TMDB_API_KEY = (process.env.TMDB_API_KEY || "").trim();
// Crawl 48 pages per run (~960+ titles per 15-min run -> ~90,000+ titles crawled automatically!)
const PAGES_TO_SYNC = Math.max(4, Math.min(120, Number(process.env.PAGES_TO_SYNC || 48)));
// Fast home feed kept crisp for <0.5s mobile load; full archive has ZERO item cap!
const FAST_FEED_ITEMS = Math.max(500, Math.min(6000, Number(process.env.FAST_FEED_ITEMS || process.env.MAX_CATALOG_ITEMS || 3500)));
const SHARD_SIZE = 2500;
const MAX_TMDB_NEW_LOOKUPS_PER_RUN = Math.max(30, Math.min(600, Number(process.env.MAX_TMDB_NEW_LOOKUPS || 320)));
const MAX_EPISODES_PER_SERIES = 60;

const TMDB_GENRE_MAP = {
  28: "Action",
  12: "Adventure",
  16: "Animation",
  35: "Comedy",
  80: "Crime",
  99: "Documentary",
  18: "Drama",
  10751: "Family",
  14: "Fantasy",
  36: "History",
  27: "Horror",
  10402: "Music",
  9648: "Mystery",
  10749: "Romance",
  878: "Sci-Fi",
  10770: "TV Movie",
  53: "Thriller",
  10752: "War",
  37: "Western",
  10759: "Action & Adventure",
  10762: "Kids",
  10765: "Sci-Fi & Fantasy",
  10768: "War & Politics",
};

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function cleanHtml(str = "") {
  return String(str)
    .replace(/<[^>]*>/g, " ")
    .replace(/&nbsp;/gi, " ")
    .replace(/&amp;/gi, "&")
    .replace(/&quot;/gi, '"')
    .replace(/&#39;/gi, "'")
    .replace(/\s+/g, " ")
    .trim();
}

function hasCjk(text = "") {
  return /[\u3400-\u9FFF\u3040-\u30FF\uAC00-\uD7AF]/.test(text);
}

function normalizeYear(raw = "") {
  const m = String(raw).match(/(19\d{2}|20[0-3]\d)/);
  return m ? m[1] : "";
}

function sanitizeImageUrl(url = "") {
  const clean = String(url || "").trim();
  if (!clean) return "";
  if (clean.endsWith("/null") || clean.endsWith("null")) return "";
  if (clean.startsWith("//")) return `https:${clean}`;
  if (clean.startsWith("http://") || clean.startsWith("https://")) return clean;
  return "";
}

async function fetchJsonWithTimeout(url, options = {}, timeoutMs = 12000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      ...options,
      signal: controller.signal,
      headers: {
        Accept: "application/json, text/plain, */*",
        "User-Agent": "NeliPlay-CatalogSync/2.0",
        ...(options.headers || {}),
      },
    });
    if (!res.ok) return null;
    const text = await res.text();
    if (!text || !text.trim().startsWith("{")) return null;
    return JSON.parse(text);
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

function classifyHongniuRecord(rec) {
  const typeName = String(rec.type_name || "").toLowerCase();
  const vodName = String(rec.vod_name || "").toLowerCase();
  const vodClass = String(rec.vod_class || "").toLowerCase();
  const combined = `${typeName} ${vodClass} ${vodName}`;

  if (
    typeName.includes("体育") ||
    typeName.includes("足球") ||
    typeName.includes("篮球") ||
    typeName.includes("赛事") ||
    combined.includes("nba") ||
    combined.includes("英超") ||
    combined.includes("欧冠")
  ) {
    return { skip: true };
  }

  const isAdult =
    typeName.includes("伦理") ||
    typeName.includes("福利") ||
    typeName.includes("成人") ||
    typeName.includes("情色") ||
    typeName.includes("理论");

  const isShortTv =
    typeName.includes("短剧") ||
    typeName.includes("爽文") ||
    typeName.includes("微剧") ||
    vodClass.includes("短剧");

  const isAnime =
    typeName.includes("动漫") ||
    typeName.includes("动画") ||
    vodClass.includes("动漫") ||
    vodClass.includes("动画");

  const isKids =
    typeName.includes("少儿") ||
    typeName.includes("儿童") ||
    vodClass.includes("少儿") ||
    vodClass.includes("儿童");

  const isSeriesType =
    isShortTv ||
    typeName.includes("剧") ||
    typeName.includes("综艺") ||
    typeName.includes("连续") ||
    typeName.includes("美剧") ||
    typeName.includes("韩剧") ||
    typeName.includes("日剧") ||
    typeName.includes("泰剧") ||
    typeName.includes("港剧") ||
    typeName.includes("台剧") ||
    typeName.includes("国产");

  let type = "movie";
  let contentTypeTag = "movie";
  if (isShortTv) {
    type = "series";
    contentTypeTag = "shorttv";
  } else if (isAnime) {
    type = isSeriesType ? "series" : "movie";
    contentTypeTag = "anime";
  } else if (isSeriesType) {
    type = "series";
    contentTypeTag = "series";
  }

  return { skip: false, isAdult, isShortTv, isAnime, isKids, type, contentTypeTag };
}

function mapChineseGenreToEnglish(rawType = "", rawClass = "", isAnime = false, isShortTv = false) {
  const src = `${rawType} ${rawClass}`.toLowerCase();
  const genres = [];
  const rules = [
    [["动作", "武侠", "功夫", "action"], "Action"],
    [["科幻", "sci-fi", "science"], "Sci-Fi"],
    [["喜剧", "搞笑", "comedy"], "Comedy"],
    [["爱情", "言情", "romance"], "Romance"],
    [["恐怖", "惊悚", "丧尸", "horror", "thriller"], "Horror"],
    [["悬疑", "犯罪", "刑侦", "mystery", "crime"], "Thriller"],
    [["奇幻", "魔幻", "仙侠", "玄幻", "fantasy"], "Fantasy"],
    [["战争", "抗战", "军事", "war"], "War"],
    [["冒险", "adventure"], "Adventure"],
    [["纪录", "documentary"], "Documentary"],
    [["家庭", "伦理", "family"], "Family"],
    [["历史", "古装", "history"], "History"],
    [["剧情", "drama"], "Drama"],
  ];
  for (const [keys, label] of rules) {
    if (keys.some((k) => src.includes(k))) genres.push(label);
  }
  if (isAnime && !genres.includes("Animation")) genres.unshift("Animation");
  if (isShortTv && !genres.includes("Drama")) genres.unshift("Drama");
  if (genres.length === 0) genres.push("Drama");
  return { primary: genres[0], list: [...new Set(genres)].slice(0, 4) };
}

function parsePlaySourcesAndEpisodes(rec, seriesId) {
  const playFromRaw = String(rec.vod_play_from || "").trim();
  const playUrlRaw = String(rec.vod_play_url || "").trim();
  if (!playUrlRaw) return { sources: [], episodes: [] };

  const fromGroups = playFromRaw ? playFromRaw.split("$$$") : ["hnm3u8"];
  const urlGroups = playUrlRaw.split("$$$");

  const parsedGroups = [];
  for (let i = 0; i < urlGroups.length; i++) {
    const providerKey = (fromGroups[i] || `server_${i + 1}`).trim();
    const rawEntries = urlGroups[i]
      .split("#")
      .map((s) => s.trim())
      .filter(Boolean);

    const eps = [];
    for (let eIdx = 0; eIdx < rawEntries.length; eIdx++) {
      const parts = rawEntries[eIdx].split("$");
      let label = `Episode ${eIdx + 1}`;
      let url = "";
      if (parts.length >= 2) {
        label = parts[0].trim() || label;
        url = parts[1].trim();
      } else {
        url = parts[0].trim();
      }
      if (!url.startsWith("http://") && !url.startsWith("https://")) continue;
      const isM3u8 = url.toLowerCase().includes(".m3u8");
      const isMp4 = url.toLowerCase().includes(".mp4");
      eps.push({
        label,
        url,
        isDirect: isM3u8 || isMp4,
        format: isM3u8 ? "hls" : isMp4 ? "mp4" : "web",
      });
    }
    if (eps.length > 0) {
      parsedGroups.push({
        providerKey,
        isM3u8Group: providerKey.toLowerCase().includes("m3u8") || eps.some((e) => e.url.toLowerCase().includes(".m3u8")),
        eps,
      });
    }
  }

  parsedGroups.sort((a, b) => Number(b.isM3u8Group) - Number(a.isM3u8Group));

  const sources = [];
  for (let i = 0; i < parsedGroups.length; i++) {
    const g = parsedGroups[i];
    const first = g.eps[0];
    if (!first) continue;
    sources.push({
      n: g.providerKey,
      l: g.isM3u8Group ? `HD Server ${i + 1}` : `Server ${i + 1}`,
      u: first.url,
      f: first.format,
      d: first.isDirect,
      p: "hongniu",
      r: String(rec.vod_id || ""),
      a: String(rec.vod_lang || "Original").trim() || "Original",
      v: String(rec.vod_remarks || "HD").trim() || "HD",
    });
  }

  const bestGroup = parsedGroups[0];
  const episodes = [];
  if (bestGroup && bestGroup.eps.length > 1) {
    const capped = bestGroup.eps.slice(0, MAX_EPISODES_PER_SERIES);
    for (let idx = 0; idx < capped.length; idx++) {
      const ep = capped[idx];
      episodes.push({
        id: `${seriesId}_s1_e${idx + 1}`,
        sid: seriesId,
        sn: 1,
        en: idx + 1,
        t: ep.label.length <= 28 ? ep.label : `Episode ${idx + 1}`,
        ov: "",
        img: "",
        u: ep.url,
        f: ep.format === "hls" ? "m3u8" : ep.format,
        rt: 45,
        ad: "",
        nar: false,
        nl: "",
      });
    }
  }

  return { sources, episodes };
}

function buildTmdbRequest(pathAndQuery) {
  if (!TMDB_API_KEY) return null;
  const isBearerV4 = TMDB_API_KEY.length > 45 && TMDB_API_KEY.includes(".");
  const baseUrl = `https://api.themoviedb.org/3/${pathAndQuery.replace(/^\/+/, "")}`;
  if (isBearerV4) {
    return {
      url: baseUrl,
      headers: { Authorization: `Bearer ${TMDB_API_KEY}` },
    };
  }
  const sep = baseUrl.includes("?") ? "&" : "?";
  return {
    url: `${baseUrl}${sep}api_key=${encodeURIComponent(TMDB_API_KEY)}`,
    headers: {},
  };
}

async function fetchTmdbJson(pathAndQuery) {
  const req = buildTmdbRequest(pathAndQuery);
  if (!req) return null;
  return fetchJsonWithTimeout(req.url, { headers: req.headers }, 8000);
}

async function enrichWithTmdb(item) {
  if (!TMDB_API_KEY || item.isAdult) return item;

  const tmdbType = item.type === "series" ? "tv" : "movie";
  const year = normalizeYear(item.releaseYear);
  const queries = [];

  if (item.altTitle && !hasCjk(item.altTitle) && item.altTitle.length >= 2) {
    queries.push({ q: item.altTitle, lang: "en-US" });
  }
  if (item.originalTitle && item.originalTitle.length >= 2) {
    queries.push({ q: item.originalTitle, lang: "zh-CN" });
  }
  if (item.title && item.title !== item.originalTitle && item.title.length >= 2) {
    queries.push({ q: item.title, lang: "en-US" });
  }

  let bestMatch = null;
  for (const { q, lang } of queries) {
    const cleanQ = q
      .replace(/[\[\(（【][^\]\)）】]*[\]\)）】]/g, " ")
      .replace(/第[0-9一二三四五六七八九十]+季/g, " ")
      .replace(/HD|TC|TS|BD|1080P|720P|抢先版|国语|中字|粤语/gi, " ")
      .replace(/\s+/g, " ")
      .trim();
    if (cleanQ.length < 2) continue;

    const yearParam = year ? (tmdbType === "tv" ? `&first_air_date_year=${year}` : `&year=${year}`) : "";
    let data = await fetchTmdbJson(
      `search/${tmdbType}?query=${encodeURIComponent(cleanQ)}&language=${lang}&include_adult=false${yearParam}`
    );
    if (!data?.results?.length && yearParam) {
      data = await fetchTmdbJson(
        `search/${tmdbType}?query=${encodeURIComponent(cleanQ)}&language=${lang}&include_adult=false`
      );
    }
    if (data?.results?.length) {
      const sorted = [...data.results].sort((a, b) => {
        const aHasPoster = a.poster_path ? 1 : 0;
        const bHasPoster = b.poster_path ? 1 : 0;
        if (bHasPoster !== aHasPoster) return bHasPoster - aHasPoster;
        const aYear = normalizeYear(a.release_date || a.first_air_date || "");
        const bYear = normalizeYear(b.release_date || b.first_air_date || "");
        const aYearScore = year && aYear === year ? 2 : year && Math.abs(Number(aYear) - Number(year)) <= 1 ? 1 : 0;
        const bYearScore = year && bYear === year ? 2 : year && Math.abs(Number(bYear) - Number(year)) <= 1 ? 1 : 0;
        if (bYearScore !== aYearScore) return bYearScore - aYearScore;
        return (b.popularity || 0) - (a.popularity || 0);
      });
      bestMatch = sorted[0];
      break;
    }
  }

  if (!bestMatch?.id) return item;

  const details = await fetchTmdbJson(
    `${tmdbType}/${bestMatch.id}?language=en-US&include_image_language=en,null&append_to_response=images`
  );
  if (!details) return item;

  const enTitle = String(details.title || details.name || "").trim();
  const posterPath =
    details.images?.posters?.find((p) => p.iso_639_1 === "en" && p.file_path)?.file_path ||
    details.poster_path ||
    bestMatch.poster_path ||
    "";
  const backdropPath =
    details.images?.backdrops?.find((b) => b.iso_639_1 === "en" && b.file_path)?.file_path ||
    details.backdrop_path ||
    bestMatch.backdrop_path ||
    "";

  const genres = Array.isArray(details.genres)
    ? details.genres.map((g) => g.name).filter(Boolean)
    : Array.isArray(bestMatch.genre_ids)
      ? bestMatch.genre_ids.map((id) => TMDB_GENRE_MAP[id]).filter(Boolean)
      : [];

  const countries = Array.isArray(details.production_countries)
    ? details.production_countries.map((c) => c.iso_3166_1 || c.name).filter(Boolean)
    : Array.isArray(details.origin_country)
      ? details.origin_country.filter(Boolean)
      : item.countries;

  const releaseDate = String(details.release_date || details.first_air_date || item.releaseDate || "").trim();
  const releaseYear = normalizeYear(releaseDate) || item.releaseYear;
  const ratingVal = Number(details.vote_average || bestMatch.vote_average || 0);

  return {
    ...item,
    title: enTitle || item.title,
    altTitle: [item.altTitle, details.original_title || details.original_name || ""]
      .filter((v, idx, arr) => v && arr.indexOf(v) === idx)
      .join(" / "),
    posterUrl: posterPath ? `https://image.tmdb.org/t/p/w500${posterPath}` : item.posterUrl,
    backdropUrl: backdropPath ? `https://image.tmdb.org/t/p/w780${backdropPath}` : item.backdropUrl,
    genre: genres[0] || item.genre,
    subGenres: genres.length ? genres.slice(0, 4) : item.subGenres,
    rating: ratingVal > 0 ? ratingVal.toFixed(1) : item.rating,
    synopsis: cleanHtml(details.overview || "") || item.synopsis,
    releaseDate,
    releaseYear,
    countries: countries.slice(0, 4),
    production: countries[0] || item.production,
    originalLanguage: String(details.original_language || item.originalLanguage || "en"),
    seasons: tmdbType === "tv" ? Math.max(item.seasons || 1, Number(details.number_of_seasons || 1)) : item.seasons,
    tmdbId: Number(details.id),
  };
}

/**
 * Dynamically discovers Hongniu's REAL total pagecount (no 180-page ceiling!)
 * and crawls latest pages (1..6) + a deep backfill batch (40+ pages) + Midnight t=21 pages.
 */
async function fetchHongniuPages(startBackfillPage = 7, startMidnightPage = 1) {
  const latestPagesCount = Math.min(6, PAGES_TO_SYNC);
  const backfillCount = Math.max(0, PAGES_TO_SYNC - latestPagesCount);
  const midnightPagesCount = 6;

  for (const endpoint of HONGNIU_ENDPOINTS) {
    const sep = endpoint.url.includes("?") ? "&" : "?";
    // Probe page 1 first to discover live upstream total & pagecount (scales to 100k-1M+ automatically!)
    const page1Json = await fetchJsonWithTimeout(`${endpoint.url}${sep}ac=videolist&pg=1`, {}, 14000);
    const page1List = Array.isArray(page1Json?.list) ? page1Json.list : [];
    if (page1List.length === 0) continue;

    const totalServerPages = Math.max(1, Number(page1Json?.pagecount || 1));
    const totalServerItems = Math.max(page1List.length, Number(page1Json?.total || page1List.length));

    const pagesToFetch = [];
    for (let p = 2; p <= Math.min(latestPagesCount, totalServerPages); p++) {
      pagesToFetch.push(p);
    }

    let cursor = startBackfillPage < latestPagesCount + 1 ? latestPagesCount + 1 : startBackfillPage;
    if (cursor > totalServerPages) cursor = latestPagesCount + 1;
    for (let i = 0; i < backfillCount && cursor <= totalServerPages; i++) {
      if (!pagesToFetch.includes(cursor)) pagesToFetch.push(cursor);
      cursor++;
    }
    const nextBackfillPage = cursor > totalServerPages ? latestPagesCount + 1 : cursor;

    console.log(
      `[Sync] Active endpoint: ${endpoint.label} | Server reports ${totalServerItems} titles across ${totalServerPages} pages | Fetching ${pagesToFetch.length + 1} general pages (backfill -> pg ${nextBackfillPage})`
    );

    const collected = [...page1List];
    let okPages = 1;

    // Fetch in small concurrent batches of 4 pages so 48+ pages finish in ~12 seconds
    const CONCURRENCY = 4;
    for (let i = 0; i < pagesToFetch.length; i += CONCURRENCY) {
      const batch = pagesToFetch.slice(i, i + CONCURRENCY);
      const results = await Promise.all(
        batch.map(async (page) => {
          const json = await fetchJsonWithTimeout(`${endpoint.url}${sep}ac=videolist&pg=${page}`, {}, 14000);
          return Array.isArray(json?.list) ? json.list : [];
        })
      );
      for (const list of results) {
        if (list.length > 0) {
          okPages++;
          collected.push(...list);
        }
      }
      if (i + CONCURRENCY < pagesToFetch.length) await sleep(180);
    }

    // Crawl Midnight (18+ / t=21) dynamically up to its real total pagecount
    let midnightFetched = 0;
    let totalMidnightPages = 40;
    let nextMidnightPage = startMidnightPage;
    const mProbe = await fetchJsonWithTimeout(`${endpoint.url}${sep}ac=videolist&t=21&pg=${startMidnightPage}`, {}, 14000);
    if (mProbe) {
      totalMidnightPages = Math.max(1, Number(mProbe?.pagecount || 40));
      const mFirstList = Array.isArray(mProbe?.list) ? mProbe.list : [];
      for (const rec of mFirstList) {
        rec._forceMidnight = true;
        collected.push(rec);
      }
      midnightFetched += mFirstList.length;

      const extraMidPages = [];
      let mCursor = startMidnightPage + 1;
      for (let i = 1; i < midnightPagesCount; i++) {
        if (mCursor > totalMidnightPages) mCursor = 1;
        if (mCursor !== startMidnightPage && !extraMidPages.includes(mCursor)) {
          extraMidPages.push(mCursor);
        }
        mCursor++;
      }
      nextMidnightPage = mCursor > totalMidnightPages ? 1 : mCursor;

      const midResults = await Promise.all(
        extraMidPages.map(async (mPage) => {
          const mJson = await fetchJsonWithTimeout(`${endpoint.url}${sep}ac=videolist&t=21&pg=${mPage}`, {}, 14000);
          return Array.isArray(mJson?.list) ? mJson.list : [];
        })
      );
      for (const mList of midResults) {
        for (const rec of mList) {
          rec._forceMidnight = true;
          collected.push(rec);
        }
        midnightFetched += mList.length;
      }
    }

    console.log(
      `[Sync] Fetched ${collected.length} raw records (${okPages} general pages + ${midnightFetched} Midnight t=21 records) from ${endpoint.label}`
    );
    return {
      endpoint: endpoint.label,
      records: collected,
      nextBackfillPage,
      nextMidnightPage,
      totalServerPages,
      totalServerItems,
      totalMidnightPages,
    };
  }

  return {
    endpoint: "none",
    records: [],
    nextBackfillPage: startBackfillPage,
    nextMidnightPage: startMidnightPage,
    totalServerPages: 0,
    totalServerItems: 0,
    totalMidnightPages: 0,
  };
}

/**
 * Loads ALL previously synced items from BOTH `public/catalog.json` AND every shard in `public/shards/`
 * so zero crawled titles are ever lost as the archive scales to 100,000 -> 1,000,000+.
 */
async function loadExistingCatalog() {
  let nextBackfillPage = 7;
  let nextMidnightPage = 1;
  try {
    const rawMeta = await fs.readFile(META_PATH, "utf8");
    const parsedMeta = JSON.parse(rawMeta);
    const saved = Number(parsedMeta?.nextBackfillPage || 7);
    if (Number.isFinite(saved) && saved >= 7) nextBackfillPage = saved;
    const savedMid = Number(parsedMeta?.nextMidnightPage || 1);
    if (Number.isFinite(savedMid) && savedMid >= 1) nextMidnightPage = savedMid;
  } catch {
    // First run
  }

  const itemsById = new Map();
  const episodesBySeries = new Map();

  // 1. Load all archived shards first (unlimited full archive)
  try {
    const idxRaw = await fs.readFile(SHARDS_INDEX_PATH, "utf8");
    const idx = JSON.parse(idxRaw);
    const shardList = Array.isArray(idx?.shards) ? idx.shards : [];
    for (const sInfo of shardList) {
      const fileName = typeof sInfo === "string" ? sInfo : sInfo?.file;
      if (!fileName) continue;
      try {
        const sRaw = await fs.readFile(path.join(SHARDS_DIR, fileName), "utf8");
        const sParsed = JSON.parse(sRaw);
        for (const it of sParsed.items || []) {
          if (it?.id) itemsById.set(it.id, it);
        }
      } catch {
        // Skip unreadable shard
      }
    }
  } catch {
    // No shards yet on first upgrade run
  }

  // 2. Overlay fast feed `catalog.json` (carries richest episodes & freshest TMDB metadata)
  try {
    const raw = await fs.readFile(CATALOG_PATH, "utf8");
    const parsed = JSON.parse(raw);
    for (const it of parsed.items || []) {
      if (it?.id) itemsById.set(it.id, it);
    }
    for (const ep of parsed.episodes || []) {
      if (!ep?.sid) continue;
      if (!episodesBySeries.has(ep.sid)) episodesBySeries.set(ep.sid, []);
      episodesBySeries.get(ep.sid).push(ep);
    }
  } catch {
    // First run
  }

  return { itemsById, episodesBySeries, nextBackfillPage, nextMidnightPage };
}

/**
 * Compact archive projection so each 2,500-item shard stays ~1.1 MB
 * (fast edge scanning & well under Cloudflare's 25 MiB per-file limit).
 */
function toCompactArchiveItem(it) {
  return {
    id: it.id,
    title: it.title,
    originalTitle: it.originalTitle || "",
    altTitle: it.altTitle || "",
    type: it.type || "movie",
    contentTypeTag: it.contentTypeTag || it.type || "movie",
    posterUrl: it.posterUrl || "",
    backdropUrl: it.backdropUrl || it.posterUrl || "",
    streamUrl: it.streamUrl || "",
    streamFormat: it.streamFormat || "hls",
    genre: it.genre || "Drama",
    subGenres: Array.isArray(it.subGenres) ? it.subGenres.slice(0, 3) : [],
    duration: it.duration || "HD",
    rating: it.rating || "",
    production: it.production || "",
    countries: Array.isArray(it.countries) ? it.countries.slice(0, 2) : [],
    synopsis: (it.synopsis || "").slice(0, 260),
    releaseYear: it.releaseYear || "",
    releaseDate: it.releaseDate || "",
    originalLanguage: it.originalLanguage || "en",
    isKids: Boolean(it.isKids),
    isAdult: Boolean(it.isAdult),
    seasons: Number(it.seasons || 0),
    episodes: Number(it.episodes || 0),
    tmdbId: Number(it.tmdbId || 0),
    providerId: it.providerId || "",
    providerName: it.providerName || "hongniu",
    sources: Array.isArray(it.sources) ? it.sources.slice(0, 2) : [],
  };
}

async function main() {
  await fs.mkdir(PUBLIC_DIR, { recursive: true });
  await fs.mkdir(SHARDS_DIR, { recursive: true });

  const existing = await loadExistingCatalog();
  console.log(
    `[Sync] Loaded ${existing.itemsById.size} archived titles (nextBackfillPage=${existing.nextBackfillPage}, nextMidnightPage=${existing.nextMidnightPage})`
  );

  const {
    endpoint,
    records,
    nextBackfillPage,
    nextMidnightPage,
    totalServerPages,
    totalServerItems,
    totalMidnightPages,
  } = await fetchHongniuPages(existing.nextBackfillPage, existing.nextMidnightPage);

  if (records.length === 0) {
    console.warn("[Sync] Warning: All Hongniu endpoints returned 0 records; preserving existing catalog.");
    process.exit(0);
  }

  const mergedItems = new Map(existing.itemsById);
  const mergedEpisodes = new Map(existing.episodesBySeries);
  const needsTmdbQueue = [];

  for (const rec of records) {
    const vodId = String(rec.vod_id || "").trim();
    const rawTitle = cleanHtml(rec.vod_name || "");
    if (!vodId || !rawTitle) continue;

    const cls = classifyHongniuRecord(rec);
    if (cls.skip) continue;
    const isAdultItem = Boolean(cls.isAdult || rec._forceMidnight || Number(rec.type_id) === 21);

    const id = `hn_${vodId}`;
    const { sources, episodes } = parsePlaySourcesAndEpisodes(rec, id);
    if (sources.length === 0) continue;

    const isActuallySeries = !isAdultItem && (cls.type === "series" || episodes.length > 1);
    const genreInfo = mapChineseGenreToEnglish(rec.type_name, rec.vod_class, cls.isAnime, cls.isShortTv);
    const releaseYear = normalizeYear(rec.vod_year || rec.vod_pubdate || "");
    const prev = mergedItems.get(id);

    const baseItem = {
      id,
      title: prev?.tmdbId > 0 ? prev.title : rawTitle,
      originalTitle: rawTitle,
      altTitle: prev?.tmdbId > 0 ? prev.altTitle : cleanHtml(rec.vod_sub || rec.vod_en || ""),
      type: isAdultItem ? "adult" : isActuallySeries ? "series" : "movie",
      contentTypeTag: isAdultItem
        ? "mature_romance"
        : cls.isShortTv
          ? "shorttv"
          : cls.isAnime
            ? "anime"
            : isActuallySeries
              ? "series"
              : "movie",
      posterUrl: prev?.tmdbId > 0 && prev.posterUrl ? prev.posterUrl : sanitizeImageUrl(rec.vod_pic),
      backdropUrl: prev?.tmdbId > 0 && prev.backdropUrl ? prev.backdropUrl : sanitizeImageUrl(rec.vod_pic),
      streamUrl: sources[0].u,
      streamFormat: sources[0].f,
      genre: prev?.tmdbId > 0 ? prev.genre : isAdultItem ? "Mature Drama" : genreInfo.primary,
      subGenres: prev?.tmdbId > 0 && prev.subGenres?.length ? prev.subGenres : isAdultItem ? ["Mature Drama", "Romance"] : genreInfo.list,
      duration: cleanHtml(rec.vod_duration || rec.vod_remarks || "HD") || "HD",
      rating: isAdultItem ? "18+" : prev?.tmdbId > 0 && prev.rating ? prev.rating : String(rec.vod_score || "").trim(),
      production: prev?.tmdbId > 0 && prev.production ? prev.production : cleanHtml(rec.vod_area || ""),
      countries: prev?.tmdbId > 0 && prev.countries?.length ? prev.countries : [cleanHtml(rec.vod_area || "")].filter(Boolean),
      synopsis: prev?.tmdbId > 0 && prev.synopsis ? prev.synopsis : cleanHtml(rec.vod_blurb || rec.vod_content || ""),
      releaseYear: prev?.tmdbId > 0 && prev.releaseYear ? prev.releaseYear : releaseYear,
      releaseDate: prev?.tmdbId > 0 ? prev.releaseDate || "" : cleanHtml(rec.vod_pubdate || ""),
      originalLanguage: prev?.tmdbId > 0 ? prev.originalLanguage || "en" : "zh",
      narrated: false,
      narrationLanguage: "",
      isComingSoon: false,
      isKids: !isAdultItem && cls.isKids,
      isAdult: isAdultItem,
      seasons: isActuallySeries ? Math.max(prev?.seasons || 1, 1) : 0,
      episodes: Math.max(episodes.length, prev?.episodes || 0),
      tmdbId: prev?.tmdbId || 0,
      providerId: vodId,
      providerName: "hongniu",
      sources: sources.slice(0, 4),
      _updatedAt: Date.now(),
    };

    mergedItems.set(id, baseItem);
    if (episodes.length > 0) {
      mergedEpisodes.set(id, episodes);
    }
    if (TMDB_API_KEY && !baseItem.isAdult && (!prev || prev.tmdbId <= 0)) {
      needsTmdbQueue.push(id);
    }
  }

  // Also opportunistically backfill TMDB metadata for older un-enriched archived items
  if (TMDB_API_KEY && needsTmdbQueue.length < MAX_TMDB_NEW_LOOKUPS_PER_RUN) {
    const queuedSet = new Set(needsTmdbQueue);
    for (const [id, item] of mergedItems.entries()) {
      if (needsTmdbQueue.length >= MAX_TMDB_NEW_LOOKUPS_PER_RUN) break;
      if (!queuedSet.has(id) && !item.isAdult && (!item.tmdbId || item.tmdbId <= 0)) {
        needsTmdbQueue.push(id);
        queuedSet.add(id);
      }
    }
  }

  const toEnrich = needsTmdbQueue.slice(0, MAX_TMDB_NEW_LOOKUPS_PER_RUN);
  if (TMDB_API_KEY && toEnrich.length > 0) {
    console.log(`[Sync] Enriching ${toEnrich.length} titles with TMDB metadata...`);
    const BATCH_SIZE = 8;
    for (let i = 0; i < toEnrich.length; i += BATCH_SIZE) {
      const batchIds = toEnrich.slice(i, i + BATCH_SIZE);
      await Promise.all(
        batchIds.map(async (id) => {
          const item = mergedItems.get(id);
          if (!item) return;
          const enriched = await enrichWithTmdb(item);
          mergedItems.set(id, enriched);
        })
      );
      await sleep(160);
    }
  } else if (!TMDB_API_KEY) {
    console.warn("[Sync] TMDB_API_KEY not set in environment — skipping TMDB enrichment.");
  }

  // Sort ALL archived items (unlimited — ZERO items dropped!)
  const allSorted = [...mergedItems.values()]
    .sort((a, b) => {
      const aTmdb = a.tmdbId > 0 ? 1 : 0;
      const bTmdb = b.tmdbId > 0 ? 1 : 0;
      if (bTmdb !== aTmdb) return bTmdb - aTmdb;
      const aYear = Number(normalizeYear(a.releaseYear)) || 0;
      const bYear = Number(normalizeYear(b.releaseYear)) || 0;
      if (bYear !== aYear) return bYear - aYear;
      return (b._updatedAt || 0) - (a._updatedAt || 0);
    })
    .map(({ _updatedAt, ...clean }) => clean);

  // 1. Fast Home Feed (`public/catalog.json`): top 3,500 items + episodes (< 8 MB, instant app launch!)
  const fastFeedItems = allSorted.slice(0, FAST_FEED_ITEMS);
  const fastFeedIds = new Set(fastFeedItems.map((it) => it.id));
  const fastFeedEpisodes = [];
  for (const [sid, eps] of mergedEpisodes.entries()) {
    if (fastFeedIds.has(sid)) {
      fastFeedEpisodes.push(...eps);
    }
  }

  const generatedAt = new Date().toISOString();
  const totalArchivedItems = allSorted.length;
  const tmdbEnrichedCount = allSorted.filter((it) => it.tmdbId > 0).length;
  const midnightItemsCount = allSorted.filter((it) => it.isAdult).length;

  // 2. Unlimited Sharded Full Archive (`public/shards/s_000.json`, `s_001.json`, ...)
  const shardManifestEntries = [];
  const totalShards = Math.max(1, Math.ceil(allSorted.length / SHARD_SIZE));
  for (let s = 0; s < totalShards; s++) {
    const slice = allSorted.slice(s * SHARD_SIZE, (s + 1) * SHARD_SIZE).map(toCompactArchiveItem);
    const fileName = `s_${String(s).padStart(3, "0")}.json`;
    await fs.writeFile(
      path.join(SHARDS_DIR, fileName),
      JSON.stringify({ shard: s, count: slice.length, generatedAt, items: slice }),
      "utf8"
    );
    shardManifestEntries.push({
      shard: s,
      file: fileName,
      count: slice.length,
    });
  }

  // Clean up any stale shard files beyond current count
  try {
    const filesInShards = await fs.readdir(SHARDS_DIR);
    const validFiles = new Set(["index.json", ...shardManifestEntries.map((e) => e.file)]);
    for (const f of filesInShards) {
      if (f.endsWith(".json") && !validFiles.has(f)) {
        await fs.unlink(path.join(SHARDS_DIR, f)).catch(() => {});
      }
    }
  } catch {
    // Ignore cleanup errors
  }

  const shardsIndexPayload = {
    version: 2,
    generatedAt,
    shardSize: SHARD_SIZE,
    totalShards: shardManifestEntries.length,
    totalArchivedItems,
    totalServerItems,
    totalServerPages,
    shards: shardManifestEntries,
  };

  const catalogPayload = {
    version: 2,
    generatedAt,
    activeEndpoint: endpoint,
    totalItems: fastFeedItems.length,
    totalArchivedItems,
    totalServerItems,
    totalEpisodes: fastFeedEpisodes.length,
    tmdbEnrichedCount,
    items: fastFeedItems,
    episodes: fastFeedEpisodes,
  };

  const metaPayload = {
    version: 2,
    generatedAt,
    activeEndpoint: endpoint,
    totalItems: fastFeedItems.length,
    totalArchivedItems,
    totalServerItems,
    totalServerPages,
    totalShards: shardManifestEntries.length,
    totalEpisodes: fastFeedEpisodes.length,
    tmdbEnrichedCount,
    midnightItemsCount,
    nextBackfillPage,
    nextMidnightPage,
    totalMidnightPages,
    liveSearchEnabled: true,
  };

  await fs.writeFile(SHARDS_INDEX_PATH, JSON.stringify(shardsIndexPayload, null, 2), "utf8");
  await fs.writeFile(CATALOG_PATH, JSON.stringify(catalogPayload), "utf8");
  await fs.writeFile(META_PATH, JSON.stringify(metaPayload, null, 2), "utf8");

  console.log(
    `[Sync] Done! Fast feed: ${fastFeedItems.length} items (${fastFeedEpisodes.length} eps) | Full Sharded Archive: ${totalArchivedItems} items across ${shardManifestEntries.length} shards (${tmdbEnrichedCount} TMDB-enriched) | Upstream server: ${totalServerItems} titles / ${totalServerPages} pages`
  );
}

main().catch((err) => {
  console.error("[Sync] Fatal error:", err);
  process.exit(1);
});
