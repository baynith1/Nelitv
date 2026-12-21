#!/usr/bin/env node
/**
 * NeliPlay Pre-Sync Pipeline (Hongniu VOD API + TMDB Metadata -> Cloudflare CDN JSON)
 *
 * Zero external npm dependencies (requires Node.js 20+ built-in fetch).
 * Outputs `public/catalog.json` and `public/meta.json` in the exact schema parsed by
 * Android `MediaContentRepository.parseCatalogSnapshotPayload()`.
 */

import fs from "node:fs/promises";
import path from "node:path";

const PUBLIC_DIR = path.resolve("public");
const CATALOG_PATH = path.join(PUBLIC_DIR, "catalog.json");
const META_PATH = path.join(PUBLIC_DIR, "meta.json");

// All verified Hongniu / Red Bull Resources endpoints (exact `at/josn/` spelling preserved)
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
    key: "backup_zy3_josn",
    label: "hongniuzy3.com (at/josn)",
    url: process.env.HONGNIU_BACKUP_JOSN_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
  },
  {
    key: "backup_zy3_json",
    label: "hongniuzy3.com (at/json)",
    url: process.env.HONGNIU_BACKUP_JSON_URL || "https://www.hongniuzy3.com/api.php/provide/vod/at/json/",
  },
];

const TMDB_API_KEY = (process.env.TMDB_API_KEY || "").trim();
const PAGES_TO_SYNC = Math.max(2, Math.min(40, Number(process.env.PAGES_TO_SYNC || 12)));
const MAX_CATALOG_ITEMS = Math.max(200, Math.min(5000, Number(process.env.MAX_CATALOG_ITEMS || 3000)));
const MAX_TMDB_NEW_LOOKUPS_PER_RUN = Math.max(20, Math.min(500, Number(process.env.MAX_TMDB_NEW_LOOKUPS || 250)));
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
        "User-Agent": "NeliPlay-CatalogSync/1.0",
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

  // Exclude live sports broadcasts from VOD catalog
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

  // Prefer direct .m3u8 groups first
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

  // Try sub/English title first if available, then original Chinese title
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
      // Prefer matches with poster & closer release year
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

  // Fetch full English details + official English posters (`en-US`)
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

async function fetchHongniuPages(startBackfillPage = 5, startMidnightPage = 1) {
  const latestPagesCount = Math.min(4, PAGES_TO_SYNC);
  const backfillCount = Math.max(0, PAGES_TO_SYNC - latestPagesCount);
  const maxBackfillDepth = 180;
  const pagesToFetch = [];
  for (let p = 1; p <= latestPagesCount; p++) pagesToFetch.push(p);
  let cursor = startBackfillPage;
  for (let i = 0; i < backfillCount; i++) {
    if (cursor > maxBackfillDepth) cursor = latestPagesCount + 1;
    if (!pagesToFetch.includes(cursor)) pagesToFetch.push(cursor);
    cursor++;
  }
  const nextBackfillPage = cursor > maxBackfillDepth ? latestPagesCount + 1 : cursor;

  // Also crawl 4 pages of Hongniu's dedicated Midnight (18+ / t=21) category on every run
  const midnightPagesCount = 4;
  const maxMidnightDepth = 40;
  const midnightPages = [];
  let mCursor = startMidnightPage;
  for (let i = 0; i < midnightPagesCount; i++) {
    if (mCursor > maxMidnightDepth) mCursor = 1;
    if (!midnightPages.includes(mCursor)) midnightPages.push(mCursor);
    mCursor++;
  }
  const nextMidnightPage = mCursor > maxMidnightDepth ? 1 : mCursor;

  for (const endpoint of HONGNIU_ENDPOINTS) {
    console.log(
      `[Sync] Trying Hongniu endpoint: ${endpoint.label} (pages: ${pagesToFetch[0]}..${pagesToFetch[latestPagesCount - 1]} + backfill ${pagesToFetch[latestPagesCount] || "-"}..${pagesToFetch[pagesToFetch.length - 1] || "-"} + midnight t=21 pg ${midnightPages.join(",")})`
    );
    const collected = [];
    let okPages = 0;

    for (let idx = 0; idx < pagesToFetch.length; idx++) {
      const page = pagesToFetch[idx];
      const sep = endpoint.url.includes("?") ? "&" : "?";
      const url = `${endpoint.url}${sep}ac=videolist&pg=${page}`;
      const json = await fetchJsonWithTimeout(url, {}, 14000);
      const list = Array.isArray(json?.list) ? json.list : [];
      if (list.length === 0) {
        if (page === 1) break;
        continue;
      }
      okPages++;
      collected.push(...list);
      if (idx < pagesToFetch.length - 1) await sleep(240);
    }

    if (collected.length > 0) {
      let midnightFetched = 0;
      for (const mPage of midnightPages) {
        const sep = endpoint.url.includes("?") ? "&" : "?";
        const mUrl = `${endpoint.url}${sep}ac=videolist&t=21&pg=${mPage}`;
        const mJson = await fetchJsonWithTimeout(mUrl, {}, 14000);
        const mList = Array.isArray(mJson?.list) ? mJson.list : [];
        if (mList.length > 0) {
          for (const rec of mList) {
            rec._forceMidnight = true;
            collected.push(rec);
          }
          midnightFetched += mList.length;
        }
        await sleep(220);
      }
      console.log(
        `[Sync] Fetched ${collected.length} raw records (${okPages} general pages + ${midnightFetched} Midnight t=21 records) from ${endpoint.label}`
      );
      return { endpoint: endpoint.label, records: collected, nextBackfillPage, nextMidnightPage };
    }
  }
  return { endpoint: "none", records: [], nextBackfillPage: startBackfillPage, nextMidnightPage: startMidnightPage };
}

async function loadExistingCatalog() {
  let nextBackfillPage = 5;
  let nextMidnightPage = 1;
  try {
    const rawMeta = await fs.readFile(META_PATH, "utf8");
    const parsedMeta = JSON.parse(rawMeta);
    const saved = Number(parsedMeta?.nextBackfillPage || 5);
    if (Number.isFinite(saved) && saved >= 5) nextBackfillPage = saved;
    const savedMid = Number(parsedMeta?.nextMidnightPage || 1);
    if (Number.isFinite(savedMid) && savedMid >= 1) nextMidnightPage = savedMid;
  } catch {
    // First run or missing meta.json
  }

  try {
    const raw = await fs.readFile(CATALOG_PATH, "utf8");
    const parsed = JSON.parse(raw);
    const itemsById = new Map();
    for (const it of parsed.items || []) {
      if (it?.id) itemsById.set(it.id, it);
    }
    const episodesBySeries = new Map();
    for (const ep of parsed.episodes || []) {
      if (!ep?.sid) continue;
      if (!episodesBySeries.has(ep.sid)) episodesBySeries.set(ep.sid, []);
      episodesBySeries.get(ep.sid).push(ep);
    }
    return { itemsById, episodesBySeries, nextBackfillPage, nextMidnightPage };
  } catch {
    return { itemsById: new Map(), episodesBySeries: new Map(), nextBackfillPage, nextMidnightPage };
  }
}

async function main() {
  await fs.mkdir(PUBLIC_DIR, { recursive: true });
  const existing = await loadExistingCatalog();
  console.log(
    `[Sync] Loaded ${existing.itemsById.size} previously cached items (nextBackfillPage=${existing.nextBackfillPage}, nextMidnightPage=${existing.nextMidnightPage})`
  );

  const { endpoint, records, nextBackfillPage, nextMidnightPage } = await fetchHongniuPages(
    existing.nextBackfillPage,
    existing.nextMidnightPage
  );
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
      episodes: episodes.length,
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

  // Enrich newly discovered items with TMDB (in small parallel batches to stay fast and polite)
  const toEnrich = needsTmdbQueue.slice(0, MAX_TMDB_NEW_LOOKUPS_PER_RUN);
  if (TMDB_API_KEY && toEnrich.length > 0) {
    console.log(`[Sync] Enriching ${toEnrich.length} new items with TMDB metadata...`);
    const BATCH_SIZE = 6;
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
      await sleep(180);
    }
  } else if (!TMDB_API_KEY) {
    console.warn("[Sync] TMDB_API_KEY not set in environment — skipping TMDB enrichment.");
  }

  // Rank & cap catalog to keep CDN download super fast
  const allItems = [...mergedItems.values()]
    .sort((a, b) => {
      const aTmdb = a.tmdbId > 0 ? 1 : 0;
      const bTmdb = b.tmdbId > 0 ? 1 : 0;
      if (bTmdb !== aTmdb) return bTmdb - aTmdb;
      const aYear = Number(normalizeYear(a.releaseYear)) || 0;
      const bYear = Number(normalizeYear(b.releaseYear)) || 0;
      if (bYear !== aYear) return bYear - aYear;
      return (b._updatedAt || 0) - (a._updatedAt || 0);
    })
    .slice(0, MAX_CATALOG_ITEMS)
    .map(({ _updatedAt, ...clean }) => clean);

  const keptIds = new Set(allItems.map((it) => it.id));
  const allEpisodes = [];
  for (const [sid, eps] of mergedEpisodes.entries()) {
    if (keptIds.has(sid)) {
      allEpisodes.push(...eps);
    }
  }

  const generatedAt = new Date().toISOString();
  const tmdbEnrichedCount = allItems.filter((it) => it.tmdbId > 0).length;

  const catalogPayload = {
    version: 1,
    generatedAt,
    activeEndpoint: endpoint,
    totalItems: allItems.length,
    totalEpisodes: allEpisodes.length,
    tmdbEnrichedCount,
    items: allItems,
    episodes: allEpisodes,
  };

  const metaPayload = {
    version: 1,
    generatedAt,
    activeEndpoint: endpoint,
    totalItems: allItems.length,
    totalEpisodes: allEpisodes.length,
    tmdbEnrichedCount,
    midnightItemsCount: allItems.filter((it) => it.isAdult).length,
    nextBackfillPage,
    nextMidnightPage,
  };

  await fs.writeFile(CATALOG_PATH, JSON.stringify(catalogPayload), "utf8");
  await fs.writeFile(META_PATH, JSON.stringify(metaPayload, null, 2), "utf8");

  console.log(
    `[Sync] Done! Wrote ${allItems.length} items (${tmdbEnrichedCount} TMDB-enriched, ${metaPayload.midnightItemsCount} Midnight) & ${allEpisodes.length} episodes to public/catalog.json (nextBackfillPage=${nextBackfillPage}, nextMidnightPage=${nextMidnightPage})`
  );
}

main().catch((err) => {
  console.error("[Sync] Fatal error:", err);
  process.exit(1);
});
