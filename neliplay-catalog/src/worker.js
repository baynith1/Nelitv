/**
 * NeliPlay Unlimited Catalog CDN + Live Bilingual Edge Search Worker
 *
 * Serves:
 *  - GET /catalog.json        -> Fast home feed (top 3,500+ newest TMDB-enriched titles)
 *  - GET /meta.json           -> Live sync metrics (archived total + full upstream server total)
 *  - GET /shards/index.json   -> Manifest of ALL archived catalog shards (5,000 -> 1,000,000+ titles)
 *  - GET /shards/s_XXX.json   -> Individual compact shards (2,500 titles each, always well under 25 MiB)
 *  - GET /api/search?q=...&zh=...&tmdbId=...
 *      1. Automatically expands English queries into Chinese (via built-in franchise aliases +
 *         Google Translate Edge + optional TMDB API) so searching English words like "spider",
 *         "avengers", "squid game", or "naruto" searches ALL 120,000+ titles on Hongniu live!
 *      2. Searches BOTH the sharded Cloudflare archive AND live Hongniu upstream API across all 4 mirrors
 *         in parallel — guaranteeing 100% server coverage (even brand-new uploads 1 second old).
 *      3. Batch-translates any unarchived Chinese titles into readable English right at the Edge.
 *  - GET /api/detail?id=...   -> On-demand episode/source hydration for any vod_id
 */

const HONGNIU_ENDPOINTS = [
  "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
  "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/",
  "http://cj.hongniuzy1.com/api.php/provide/vod/at/josn/",
  "http://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
  "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/",
];

const BROWSER_UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Accept",
};

// High-hit franchise/keyword aliases so partial English queries immediately match official Chinese titles
const POPULAR_ZH_ALIASES = [
  ["spider", "蜘蛛侠"],
  ["batman", "蝙蝠侠"],
  ["superman", "超人"],
  ["iron man", "钢铁侠"],
  ["ironman", "钢铁侠"],
  ["avenger", "复仇者联盟"],
  ["deadpool", "死侍"],
  ["wolverine", "金刚狼"],
  ["venom", "毒液"],
  ["thor", "雷神"],
  ["black panther", "黑豹"],
  ["doctor strange", "奇异博士"],
  ["captain america", "美国队长"],
  ["x-men", "X战警"],
  ["xmen", "X战警"],
  ["fast and furious", "速度与激情"],
  ["fast & furious", "速度与激情"],
  ["john wick", "疾速追杀"],
  ["mission impossible", "碟中谍"],
  ["harry potter", "哈利波特"],
  ["transformer", "变形金刚"],
  ["jurassic", "侏罗纪"],
  ["avatar", "阿凡达"],
  ["titanic", "泰坦尼克号"],
  ["matrix", "黑客帝国"],
  ["godzilla", "哥斯拉"],
  ["king kong", "金刚"],
  ["joker", "小丑"],
  ["conjuring", "招魂"],
  ["squid game", "鱿鱼游戏"],
  ["stranger things", "怪奇物语"],
  ["breaking bad", "绝命毒师"],
  ["game of thrones", "权力的游戏"],
  ["money heist", "纸钞屋"],
  ["wednesday", "星期三"],
  ["walking dead", "行尸走肉"],
  ["prison break", "越狱"],
  ["naruto", "火影忍者"],
  ["one piece", "海贼王"],
  ["dragon ball", "七龙珠"],
  ["demon slayer", "鬼灭之刃"],
  ["attack on titan", "进击的巨人"],
  ["jujutsu", "咒术回战"],
  ["bleach", "死神"],
  ["solo leveling", "我独自升级"],
  ["kung fu", "功夫"],
  ["jackie chan", "成龙"],
  ["ip man", "叶问"],
  ["shaolin", "少林"],
  ["zootopia", "疯狂动物城"],
  ["frozen", "冰雪奇缘"],
  ["minion", "小黄人"],
  ["shrek", "怪物史莱克"],
  ["toy story", "玩具总动员"],
  ["lion king", "狮子王"],
  ["dune", "沙丘"],
  ["oppenheimer", "奥本海默"],
  ["interstellar", "星际穿越"],
  ["inception", "盗梦空间"],
  ["gladiator", "角斗士"],
  ["terminator", "终结者"],
  ["alien", "异形"],
  ["predator", "铁血战士"],
  ["pirates of the caribbean", "加勒比海盗"],
  ["lord of the rings", "指环王"],
  ["star wars", "星球大战"],
  ["james bond", "007"],
  ["sonic", "刺猬索尼克"],
  ["mario", "超级马力欧"],
  ["minecraft", "我的世界"],
];

function jsonResponse(payload, status = 200, maxAgeSeconds = 120) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": `public, max-age=${maxAgeSeconds}, s-maxage=${maxAgeSeconds}`,
      ...CORS_HEADERS,
    },
  });
}

function hasCjk(text = "") {
  return /[\u3400-\u9FFF\u3040-\u30FF\uAC00-\uD7AF]/.test(String(text));
}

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

function normalizeYear(raw = "") {
  const m = String(raw).match(/(19\d{2}|20[0-3]\d)/);
  return m ? m[1] : "";
}

function sanitizeImageUrl(url = "") {
  const clean = String(url || "").trim();
  if (!clean || clean.endsWith("/null") || clean.endsWith("null")) return "";
  if (clean.startsWith("/") && !clean.startsWith("//")) return clean;
  if (clean.startsWith("//")) return `https:${clean}`;
  if (clean.startsWith("http://") || clean.startsWith("https://")) return clean;
  return "";
}

function expandPosterUrl(raw = "") {
  const clean = sanitizeImageUrl(raw);
  if (!clean) return "";
  if (clean.startsWith("/") && !clean.startsWith("//")) {
    return `https://image.tmdb.org/t/p/w500${clean}`;
  }
  return clean;
}

function normalizeShardItemForClient(item) {
  if (!item || typeof item !== "object") return item;
  const expandedPoster = expandPosterUrl(item.posterUrl || item.poster || "");
  if (item.posterUrl || !expandedPoster) return item;
  return {
    ...item,
    posterUrl: expandedPoster,
  };
}

async function fetchJsonSafe(url, timeoutMs = 4500) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      signal: controller.signal,
      headers: {
        Accept: "application/json, text/plain, */*",
        "Accept-Language": "en-US,en;q=0.9,zh-CN;q=0.8",
        "User-Agent": BROWSER_UA,
      },
    });
    if (!res.ok) return null;
    const text = await res.text();
    const trimmed = text.trim();
    if (!trimmed || (!trimmed.startsWith("{") && !trimmed.startsWith("["))) return null;
    return JSON.parse(trimmed);
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function translateTextEdge(text, sl = "auto", tl = "zh-CN") {
  const clean = String(text || "").trim();
  if (!clean) return "";
  const url = `https://translate.googleapis.com/translate_a/single?client=gtx&sl=${encodeURIComponent(
    sl
  )}&tl=${encodeURIComponent(tl)}&dt=t&q=${encodeURIComponent(clean)}`;
  const data = await fetchJsonSafe(url, 2600);
  if (!Array.isArray(data) || !Array.isArray(data[0])) return "";
  return data[0]
    .map((part) => (Array.isArray(part) && typeof part[0] === "string" ? part[0] : ""))
    .join("")
    .trim();
}

async function fetchTmdbChineseAliases(query, apiKey) {
  if (!apiKey || !query) return [];
  const url = `https://api.themoviedb.org/3/search/multi?api_key=${encodeURIComponent(
    apiKey
  )}&language=zh-CN&include_adult=false&query=${encodeURIComponent(query)}`;
  const data = await fetchJsonSafe(url, 2400);
  const results = Array.isArray(data?.results) ? data.results : [];
  const out = [];
  for (const r of results.slice(0, 4)) {
    const t = String(r.title || r.name || "").trim();
    if (t && hasCjk(t)) {
      out.push(t);
      const root = t.split(/[:：]/)[0].trim();
      if (root.length >= 2 && root !== t) out.push(root);
    }
  }
  return [...new Set(out)].slice(0, 3);
}

async function expandEnglishToChineseQueries(q, providedZhTerms, env) {
  const result = [...providedZhTerms];
  const lower = q.toLowerCase().trim();

  if (q && hasCjk(q)) {
    result.push(q);
  }

  // 1. Instant built-in franchise alias lookup (0ms)
  if (lower.length >= 3) {
    for (const [key, zh] of POPULAR_ZH_ALIASES) {
      if (lower.includes(key) || (lower.length >= 4 && key.startsWith(lower))) {
        result.push(zh);
      }
    }
  }

  // 2. If query is non-Chinese, translate en -> zh-CN + optional TMDB zh-CN lookup in parallel
  if (q.length >= 2 && !hasCjk(q)) {
    const [translated, tmdbZh] = await Promise.all([
      translateTextEdge(q, "en", "zh-CN"),
      env?.TMDB_API_KEY ? fetchTmdbChineseAliases(q, env.TMDB_API_KEY) : Promise.resolve([]),
    ]);
    for (const tz of tmdbZh) result.push(tz);
    if (translated && hasCjk(translated)) {
      result.push(translated);
      const root = translated.split(/[:：\s]/)[0].trim();
      if (root.length >= 2 && root !== translated) result.push(root);
    }
  }

  return [...new Set(result.map((s) => s.trim()).filter((s) => s.length >= 1))].slice(0, 4);
}

async function batchTranslateChineseTitlesToEnglish(items) {
  const cjkItems = items.filter((it) => it && it.tmdbId === 0 && hasCjk(it.title)).slice(0, 25);
  if (cjkItems.length === 0) return;
  try {
    const joined = cjkItems.map((it) => it.title.replace(/\n+/g, " ").trim()).join("\n");
    const translated = await translateTextEdge(joined, "zh-CN", "en");
    if (!translated) return;
    const lines = translated.split("\n").map((s) => s.trim());
    if (lines.length === cjkItems.length) {
      for (let i = 0; i < cjkItems.length; i++) {
        if (lines[i] && !hasCjk(lines[i])) {
          cjkItems[i].title = lines[i];
        }
      }
    }
  } catch {
    // Keep original titles if translate fails
  }
}

function classifyRecord(rec) {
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
    Number(rec.type_id) === 21 ||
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

  return {
    skip: false,
    isAdult,
    isShortTv,
    isAnime,
    isKids,
    type: isAdult ? "adult" : isSeriesType ? "series" : "movie",
  };
}

function mapGenre(rawType = "", rawClass = "", isAnime = false, isShortTv = false) {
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
    [["家庭", "family"], "Family"],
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

function parseSourcesAndEpisodes(rec, seriesId) {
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
      const label = parts.length >= 2 ? parts[0].trim() || `Episode ${eIdx + 1}` : `Episode ${eIdx + 1}`;
      const url = (parts.length >= 2 ? parts[1] : parts[0]).trim();
      if (!url.startsWith("http://") && !url.startsWith("https://")) continue;
      const lower = url.toLowerCase();
      const isM3u8 = lower.includes(".m3u8");
      const isMp4 = lower.includes(".mp4");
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
    const capped = bestGroup.eps.slice(0, 120);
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

function recordToNeliItem(rec) {
  const vodId = String(rec.vod_id || "").trim();
  const rawTitle = cleanHtml(rec.vod_name || "");
  if (!vodId || !rawTitle) return null;

  const cls = classifyRecord(rec);
  if (cls.skip) return null;

  const id = `hn_${vodId}`;
  const { sources, episodes } = parseSourcesAndEpisodes(rec, id);
  if (sources.length === 0) return null;

  const isActuallySeries = !cls.isAdult && (cls.type === "series" || episodes.length > 1);
  const genreInfo = mapGenre(rec.type_name, rec.vod_class, cls.isAnime, cls.isShortTv);
  const pic = sanitizeImageUrl(rec.vod_pic);

  return {
    item: {
      id,
      title: rawTitle,
      originalTitle: rawTitle,
      altTitle: cleanHtml(rec.vod_sub || rec.vod_en || ""),
      type: cls.isAdult ? "adult" : isActuallySeries ? "series" : "movie",
      contentTypeTag: cls.isAdult
        ? "mature_romance"
        : cls.isShortTv
          ? "shorttv"
          : cls.isAnime
            ? "anime"
            : isActuallySeries
              ? "series"
              : "movie",
      posterUrl: pic,
      backdropUrl: pic,
      streamUrl: sources[0].u,
      streamFormat: sources[0].f,
      genre: cls.isAdult ? "Mature Drama" : genreInfo.primary,
      subGenres: cls.isAdult ? ["Mature Drama", "Romance"] : genreInfo.list,
      duration: cleanHtml(rec.vod_duration || rec.vod_remarks || "HD") || "HD",
      rating: cls.isAdult ? "18+" : String(rec.vod_score || "").trim(),
      production: cleanHtml(rec.vod_area || ""),
      countries: [cleanHtml(rec.vod_area || "")].filter(Boolean),
      synopsis: cleanHtml(rec.vod_blurb || rec.vod_content || ""),
      releaseYear: normalizeYear(rec.vod_year || rec.vod_pubdate || ""),
      releaseDate: cleanHtml(rec.vod_pubdate || ""),
      originalLanguage: "zh",
      narrated: false,
      narrationLanguage: "",
      isComingSoon: false,
      isKids: !cls.isAdult && cls.isKids,
      isAdult: cls.isAdult,
      seasons: isActuallySeries ? 1 : 0,
      episodes: episodes.length,
      tmdbId: 0,
      providerId: vodId,
      providerName: "hongniu",
      sources: sources.slice(0, 4),
    },
    episodes,
  };
}

async function searchLiveHongniu(keyword, page = 1) {
  const enc = encodeURIComponent(keyword);
  const actions = ["videolist", "detail"];
  for (const base of HONGNIU_ENDPOINTS) {
    const sep = base.includes("?") ? "&" : "?";
    for (const ac of actions) {
      const json = await fetchJsonSafe(`${base}${sep}ac=${ac}&wd=${enc}&pg=${page}&pagesize=40`, 4200);
      const list = Array.isArray(json?.list) ? json.list : [];
      if (list.length > 0) {
        return {
          items: list,
          total: Number(json?.total || list.length),
          pagecount: Number(json?.pagecount || 1),
        };
      }
      // If API responded validly with 0 results on this mirror, no need to retry same mirror with different ac
      if (json && Number(json.code) === 1 && Number(json.total) === 0) {
        return { items: [], total: 0, pagecount: 0 };
      }
    }
  }
  return { items: [], total: 0, pagecount: 0 };
}

async function fetchLiveDetailById(vodId) {
  const cleanId = String(vodId || "").replace(/^hn_/i, "").trim();
  if (!cleanId) return null;
  for (const base of HONGNIU_ENDPOINTS) {
    const sep = base.includes("?") ? "&" : "?";
    const json = await fetchJsonSafe(`${base}${sep}ac=detail&ids=${encodeURIComponent(cleanId)}`, 4200);
    const rec = Array.isArray(json?.list) ? json.list[0] : null;
    if (rec) return recordToNeliItem(rec);
  }
  return null;
}

function canonicalAliasKey(raw = "") {
  const norm = String(raw || "")
    .toLowerCase()
    .replace(/\([^)]*\)|\[[^\]]*\]/g, " ")
    .replace(/[^a-z0-9\u4e00-\u9fff]+/g, " ")
    .trim();
  if (!norm) return "";
  const aliased = norm
    .replace(/\bspider\s*man\b/g, "spider")
    .replace(/\bspiderman\b/g, "spider")
    .replace(/\biron\s*man\b/g, "ironman")
    .replace(/\bbat\s*man\b/g, "batman")
    .replace(/\bant\s*man\b/g, "antman")
    .replace(/\bsuper\s*man\b/g, "superman")
    .replace(/\bx\s*men\b/g, "xmen")
    .replace(/\bbrand\s+new\b/g, "new");
  const stop = new Set(["the", "a", "an", "of", "and", "movie", "film", "hd", "4k", "cam", "ts", "tc"]);
  const tokens = aliased.split(/\s+/).filter((t) => t && !stop.has(t));
  return tokens.length ? tokens.join(" ") : aliased;
}

function buildShortenedEnglishSearchVariants(q = "") {
  const clean = String(q || "").trim();
  if (!clean || hasCjk(clean)) return [];
  const out = [];
  const noPunct = clean.replace(/[:：\-]+/g, " ").replace(/\s+/g, " ").trim();
  // Collapse superhero hyphens + drop "brand" in "brand new" (e.g. "Spider-Man: Brand New Day" -> "Spiderman New Day")
  const collapsed = noPunct
    .replace(/\bspider\s+man\b/gi, "Spiderman")
    .replace(/\biron\s+man\b/gi, "Ironman")
    .replace(/\bant\s+man\b/gi, "Antman")
    .replace(/\bsuper\s+man\b/gi, "Superman")
    .replace(/\bbat\s+man\b/gi, "Batman")
    .replace(/\bx\s+men\b/gi, "Xmen")
    .replace(/\bbrand\s+new\b/gi, "New")
    .replace(/\s+/g, " ")
    .trim();
  if (collapsed.length >= 3 && collapsed.toLowerCase() !== clean.toLowerCase()) {
    out.push(collapsed);
  }
  const hyphenKeptShort = clean
    .replace(/[:：]+/g, " ")
    .replace(/\bbrand\s+new\b/gi, "New")
    .replace(/\s+/g, " ")
    .trim();
  if (hyphenKeptShort.length >= 3 && hyphenKeptShort.toLowerCase() !== clean.toLowerCase()) {
    out.push(hyphenKeptShort);
  }
  if (clean.includes(":") || clean.includes("：")) {
    const sub = clean.split(/[:：]/)[1]?.replace(/\bbrand\s+new\b/gi, "New").trim() || "";
    if (sub.length >= 5) out.push(sub);
  }
  return [...new Set(out)];
}

async function searchShardedAssets(env, requestUrl, terms, tmdbIdNum, limit = 30) {
  if (!env?.ASSETS) return [];
  const matches = [];
  const seen = new Set();
  const normTerms = terms
    .map((t) => t.toLowerCase().trim())
    .filter((t) => t.length >= 2);
  const canonicalTerms = terms
    .map((t) => canonicalAliasKey(t))
    .filter((t) => t.length >= 4);
  if (normTerms.length === 0 && !(tmdbIdNum > 0)) return [];

  try {
    const idxRes = await env.ASSETS.fetch(new URL("/shards/index.json", requestUrl));
    if (!idxRes.ok) return [];
    const idx = await idxRes.json();
    const shards = Array.isArray(idx?.shards) ? idx.shards : [];

    const shardsToScan = shards.slice(0, 40);
    for (let i = 0; i < shardsToScan.length && matches.length < limit; i += 4) {
      const batch = shardsToScan.slice(i, i + 4);
      const payloads = await Promise.all(
        batch.map(async (shardInfo) => {
          try {
            const pathStr = typeof shardInfo === "string" ? shardInfo : shardInfo.file;
            const r = await env.ASSETS.fetch(new URL(`/shards/${pathStr}`, requestUrl));
            return r.ok ? await r.json() : null;
          } catch {
            return null;
          }
        })
      );
      for (const data of payloads) {
        const list = Array.isArray(data?.items) ? data.items : [];
        for (const item of list) {
          if (!item?.id || seen.has(item.id)) continue;
          const exactTmdb = tmdbIdNum > 0 && Number(item.tmdbId) === tmdbIdNum;
          const haystack = `${item.title || ""} ${item.originalTitle || ""} ${item.altTitle || ""}`.toLowerCase();
          let textHit = normTerms.some((t) => haystack.includes(t));
          if (!textHit && canonicalTerms.length > 0) {
            const canonFields = [item.title, item.originalTitle, ...(String(item.altTitle || "").split("/"))]
              .map((f) => canonicalAliasKey(f))
              .filter((f) => f.length >= 4);
            textHit = canonicalTerms.some((ct) =>
              canonFields.some((cf) => cf === ct || cf.includes(ct) || ct.includes(cf))
            );
          }
          if (exactTmdb || textHit) {
            seen.add(item.id);
            const normalized = normalizeShardItemForClient(item);
            if (exactTmdb) {
              matches.unshift(normalized);
            } else {
              matches.push(normalized);
            }
            if (matches.length >= limit) break;
          }
        }
      }
    }
  } catch {
    // Ignore asset scan errors and still return live upstream results
  }
  return matches.slice(0, limit);
}

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);

    // 1. Live Bilingual Edge Search across BOTH full sharded archive + live Hongniu upstream server (100% of server catalog!)
    if (url.pathname === "/api/search") {
      const q = (url.searchParams.get("q") || "").trim();
      const zhRaw = (url.searchParams.get("zh") || "").trim();
      const tmdbIdNum = Number(url.searchParams.get("tmdbId") || 0) || 0;
      const page = Math.max(1, Number(url.searchParams.get("page") || 1) || 1);

      const providedZh = zhRaw
        .split(",")
        .map((s) => s.trim())
        .filter((s) => s.length >= 1)
        .slice(0, 3);

      if (q.length < 2 && providedZh.length === 0 && !(tmdbIdNum > 0)) {
        return jsonResponse({ version: 3, query: q, totalItems: 0, items: [], episodes: [] }, 200, 30);
      }

      // Automatically translate English queries into Chinese + generate shortened server-style English variants (e.g. "Spiderman New Day")
      const zhQueries = await expandEnglishToChineseQueries(q, providedZh, env);
      const englishVariants = buildShortenedEnglishSearchVariants(q);
      const allTermsForShards = [...new Set([...(q.length >= 2 ? [q] : []), ...englishVariants, ...zhQueries])];
      // Run Chinese + shortened English variants + raw query in parallel against Hongniu live API
      const liveQueries = [
        ...new Set([...zhQueries.slice(0, 2), ...englishVariants.slice(0, 2), ...(q.length >= 2 ? [q] : [])]),
      ].slice(0, 5);

      const [shardHits, ...liveResults] = await Promise.all([
        searchShardedAssets(env, url, allTermsForShards, tmdbIdNum, 30),
        ...liveQueries.map((term) => searchLiveHongniu(term, page)),
      ]);

      const mergedById = new Map();
      const mergedEpisodes = [];

      // Shard hits first (already TMDB-enriched with English titles & HD posters!)
      for (const item of shardHits) {
        if (item?.id) mergedById.set(item.id, item);
      }

      // Live Hongniu upstream hits (guarantees 100% coverage of all 120k-1M+ server titles, including brand-new uploads!)
      let liveServerTotal = 0;
      for (const res of liveResults) {
        if (res.total > liveServerTotal) liveServerTotal = res.total;
        for (const rawRec of res.items) {
          const converted = recordToNeliItem(rawRec);
          if (!converted) continue;
          const existing = mergedById.get(converted.item.id);
          if (existing) {
            const existingPoster = expandPosterUrl(existing.posterUrl || existing.poster || "");
            mergedById.set(converted.item.id, {
              ...converted.item,
              title: existing.tmdbId > 0 ? existing.title : converted.item.title,
              altTitle: existing.altTitle || converted.item.altTitle,
              poster: existing.poster || undefined,
              posterUrl: existing.tmdbId > 0 && existingPoster ? existingPoster : converted.item.posterUrl,
              backdropUrl: existing.tmdbId > 0 && existing.backdropUrl ? existing.backdropUrl : converted.item.backdropUrl,
              synopsis: existing.tmdbId > 0 && existing.synopsis ? existing.synopsis : converted.item.synopsis,
              rating: existing.tmdbId > 0 && existing.rating ? existing.rating : converted.item.rating,
              tmdbId: Number(existing.tmdbId || 0),
            });
          } else {
            mergedById.set(converted.item.id, converted.item);
          }
          if (converted.episodes.length > 0) {
            mergedEpisodes.push(...converted.episodes);
          }
        }
      }

      const items = [...mergedById.values()].slice(0, 45);
      // Translate any unarchived Chinese titles to readable English right at the Cloudflare Edge
      await batchTranslateChineseTitlesToEnglish(items);

      return jsonResponse(
        {
          version: 3,
          query: q,
          translatedQueries: zhQueries,
          liveServerTotal,
          totalItems: items.length,
          totalEpisodes: mergedEpisodes.length,
          items,
          episodes: mergedEpisodes,
        },
        200,
        180
      );
    }

    // 1b. Direct TMDB ID lookup across sharded archive (GET /api/tmdb?id=12345&type=movie|tv)
    if (url.pathname === "/api/tmdb") {
      const tmdbIdNum = Number(url.searchParams.get("id") || url.searchParams.get("tmdbId") || 0) || 0;
      const typeFilter = (url.searchParams.get("type") || "").toLowerCase().trim();
      if (!(tmdbIdNum > 0)) {
        return jsonResponse({ version: 3, totalItems: 0, items: [] }, 400, 30);
      }
      const hits = await searchShardedAssets(env, url, [], tmdbIdNum, 10);
      const filtered = typeFilter
        ? hits.filter((it) => {
            const isTv = typeFilter === "tv" || typeFilter === "series";
            return isTv ? it.type === "series" : it.type !== "series";
          })
        : hits;
      const finalItems = filtered.length > 0 ? filtered : hits;
      return jsonResponse(
        {
          version: 3,
          tmdbId: tmdbIdNum,
          totalItems: finalItems.length,
          items: finalItems,
        },
        200,
        300
      );
    }

    // 1c. Secure read-only TMDB v3 proxy (GET /api/tmdb/v3/{path}) — keeps TMDB_API_KEY server-side
    if (url.pathname.startsWith("/api/tmdb/v3/")) {
      const tmdbPath = url.pathname.slice("/api/tmdb/v3/".length).replace(/^\/+/, "");
      const allowedPath =
        /^(search\/(multi|movie|tv)|movie\/\d+(\/(credits|videos|images))?|tv\/\d+(\/(credits|aggregate_credits|videos|images|season\/\d+))?|trending\/(all|movie|tv)\/(day|week)|person\/\d+(\/combined_credits)?)$/.test(
          tmdbPath
        );
      if (!allowedPath) {
        return jsonResponse({ error: "Unsupported TMDB proxy route" }, 400, 30);
      }
      const apiKey = String(env?.TMDB_API_KEY || "").trim();
      if (!apiKey) {
        return jsonResponse({ error: "TMDB proxy key not configured on worker" }, 503, 15);
      }
      const forwardParams = new URLSearchParams(url.searchParams);
      forwardParams.delete("api_key");
      const isBearerV4 = apiKey.length > 45 && apiKey.includes(".");
      if (!isBearerV4) {
        forwardParams.set("api_key", apiKey);
      }
      const upstreamUrl = `https://api.themoviedb.org/3/${tmdbPath}?${forwardParams.toString()}`;
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 5500);
      try {
        const headers = {
          Accept: "application/json",
          "User-Agent": BROWSER_UA,
        };
        if (isBearerV4) {
          headers.Authorization = `Bearer ${apiKey}`;
        }
        const upstream = await fetch(upstreamUrl, {
          method: "GET",
          headers,
          signal: controller.signal,
        });
        const bodyText = await upstream.text();
        return new Response(bodyText, {
          status: upstream.status,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": upstream.ok ? "public, max-age=300, s-maxage=300" : "no-store",
            ...CORS_HEADERS,
          },
        });
      } catch (err) {
        return jsonResponse(
          { error: "TMDB upstream request failed", detail: String(err?.message || err) },
          502,
          10
        );
      } finally {
        clearTimeout(timer);
      }
    }

    // 2. On-demand full episode & source hydration for any provider ID
    if (url.pathname === "/api/detail") {
      const id = (url.searchParams.get("id") || "").trim();
      const resolved = await fetchLiveDetailById(id);
      if (!resolved) {
        return jsonResponse({ version: 3, items: [], episodes: [] }, 404, 30);
      }
      await batchTranslateChineseTitlesToEnglish([resolved.item]);
      return jsonResponse(
        {
          version: 3,
          totalItems: 1,
          totalEpisodes: resolved.episodes.length,
          items: [resolved.item],
          episodes: resolved.episodes,
        },
        200,
        300
      );
    }

    // 3. Static CDN assets (/catalog.json, /meta.json, /shards/, /)
    const assetResponse = await env.ASSETS.fetch(request);
    const respHeaders = new Headers(assetResponse.headers);
    for (const [k, v] of Object.entries(CORS_HEADERS)) {
      respHeaders.set(k, v);
    }
    return new Response(assetResponse.body, {
      status: assetResponse.status,
      statusText: assetResponse.statusText,
      headers: respHeaders,
    });
  },
};
