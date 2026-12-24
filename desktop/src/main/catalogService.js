const {
  APP_IDENTITY,
  getBundledCatalogPaths,
  getCdnBaseUrl,
  readJsonFileSafe,
} = require("./platformConfig");
const { isMidnightContentItem } = require("./secureStore");

const FETCH_TIMEOUT_MS = 12_000;

async function fetchJsonWithTimeout(fetchImpl, url, headers = {}, timeoutMs = FETCH_TIMEOUT_MS) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetchImpl(url, {
      headers: {
        Accept: "application/json",
        "User-Agent": "NeliPlay-Desktop/5.7.0",
        ...headers,
      },
      signal: controller.signal,
    });
    if (!res.ok) return null;
    return await res.json();
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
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
    const label = dollarIdx > 0 ? part.slice(0, dollarIdx).trim() : `Episode ${i + 1}`;
    const url = dollarIdx > 0 ? part.slice(dollarIdx + 1).trim() : part;
    if (/^https?:\/\//i.test(url)) {
      results.push({
        id: `s1_e${i + 1}_${i}`,
        seasonNumber: 1,
        episodeNumber: i + 1,
        title: label || `Episode ${i + 1}`,
        label: label || `Episode ${i + 1}`,
        streamUrl: url,
        language: "Original",
      });
    }
  }
  return results;
}

function classifyContentItem(raw) {
  const isAdult = isMidnightContentItem(raw);
  const typeLower = String(raw.type || "").toLowerCase();
  const tagLower = String(raw.contentTypeTag || "").toLowerCase();
  const genreLower = String(raw.genre || "").toLowerCase();

  const isShortTv =
    !isAdult &&
    (raw.isShortTv === true ||
      typeLower === "short" ||
      typeLower === "short_tv" ||
      typeLower === "shorttv" ||
      tagLower === "short_tv" ||
      tagLower === "short_drama" ||
      genreLower.includes("short drama") ||
      genreLower.includes("short tv") ||
      genreLower.includes("mini drama") ||
      genreLower.includes("短剧"));

  const isSeries =
    !isShortTv &&
    (raw.isSeries === true ||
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
  const base = {
    id,
    title,
    originalTitle: title,
    posterUrl: String(raw.posterUrl || ""),
    backdropUrl: String(raw.backdropUrl || raw.posterUrl || ""),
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
  return base;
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
        posterUrl: String(entry.posterUrl || ""),
        backdropUrl: String(entry.backdropUrl || entry.posterUrl || ""),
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
    if (!item.posterUrl && entry.posterUrl) item.posterUrl = String(entry.posterUrl);
    if (!item.backdropUrl && entry.backdropUrl) item.backdropUrl = String(entry.backdropUrl);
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

  const rawId = String(raw.id || raw.vod_id || `cdn_${fallbackType}_${index}`);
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
      : String(raw.language || "Original");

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

  return {
    id: rawId,
    title,
    originalTitle: String(raw.originalTitle || raw.original_title || title),
    posterUrl: String(raw.posterUrl || raw.poster || raw.vod_pic || ""),
    backdropUrl: String(
      raw.backdropUrl || raw.backdrop || raw.posterUrl || raw.poster || raw.vod_pic || ""
    ),
    genre: String(
      raw.genre || raw.type_name || (classification.isAdult ? "Midnight 18+" : "Entertainment")
    ),
    country: String(raw.country || raw.vod_area || "International"),
    releaseYear: String(raw.releaseYear || raw.year || raw.vod_year || "2025"),
    rating: String(raw.rating || raw.vod_score || (classification.isAdult ? "18+" : "7.8")),
    duration: String(
      raw.duration ||
        raw.vod_remarks ||
        (classification.isShortTv ? "Short TV" : classification.isSeries ? "Series" : "HD")
    ),
    synopsis: String(
      raw.synopsis || raw.overview || raw.description || raw.vod_content || ""
    ).replace(/<[^>]+>/g, "").trim(),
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
    source: String(raw.source || "cloudflare_cdn"),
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
    // Merge alternate language / mirror sources cleanly instead of creating duplicates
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
  }
  return Array.from(byKey.values());
}

function normalizeLiveChannel(raw, index, cdnToken = "") {
  const name = String(raw.name || raw.title || "").trim();
  let streamUrl = String(raw.streamUrl || raw.url || "").trim();
  if (!name || !streamUrl) return null;

  if (cdnToken && streamUrl.includes("cdntoken=")) {
    streamUrl = streamUrl.replace(/cdntoken=[^&]+/i, `cdntoken=${encodeURIComponent(cdnToken)}`);
  }

  const format =
    String(raw.streamFormat || "").toLowerCase() ||
    (streamUrl.toLowerCase().includes(".mpd") ? "dash" : "hls");

  const lowerName = name.toLowerCase();
  const category = lowerName.includes("sport")
    ? "Sports"
    : lowerName.includes("sinema") || lowerName.includes("kix")
    ? "Movies"
    : lowerName.includes("wasafi") || lowerName.includes("crown")
    ? "Music & Culture"
    : "News & Entertainment";

  return {
    id: String(raw.id || `live_${index}`),
    name,
    title: name,
    category,
    streamFormat: format,
    streamUrl,
    clearKeys: raw.clearKeys && typeof raw.clearKeys === "object" ? raw.clearKeys : null,
    logoUrl: String(raw.logoUrl || raw.logo || ""),
    isLive: true,
    type: "live_tv",
    downloadEnabled: false,
  };
}

function scoreSearchMatch(item, queryNorm, queryCompact) {
  const titleNorm = normalizeText(item.title || item.name);
  const titleCompact = compactText(item.title || item.name);
  const origNorm = normalizeText(item.originalTitle || "");
  const genreNorm = normalizeText(item.genre || item.category || "");

  if (titleCompact === queryCompact || titleNorm === queryNorm) return 100;
  if (titleNorm.startsWith(queryNorm) || titleCompact.startsWith(queryCompact)) return 85;
  if (titleNorm.includes(queryNorm) || titleCompact.includes(queryCompact)) return 70;
  if (origNorm && (origNorm.includes(queryNorm) || compactText(origNorm).includes(queryCompact))) {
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
    const localChannels = (channelsJson?.channels || [])
      .map((c, i) => normalizeLiveChannel(c, i, token))
      .filter(Boolean);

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

  async function syncAll({ force = false } = {}) {
    if (!force && cachedCatalog && Date.now() - lastSyncMs < 5 * 60 * 1000) {
      return applyRegionViews(cachedCatalog, cachedChannels, true, true);
    }

    const { localMovies, localSeries, localChannels, token: localToken } = loadBundledLocalData();

    const [remoteCdn, remoteChannelsRaw, remoteTokenRaw] = await Promise.all([
      fetchJsonWithTimeout(fetchImpl, APP_IDENTITY.cdnCatalogUrl).catch(() => null),
      fetchJsonWithTimeout(fetchImpl, APP_IDENTITY.githubChannelsRawUrl).catch(() => null),
      fetchJsonWithTimeout(fetchImpl, APP_IDENTITY.githubCdnTokenRawUrl).catch(() => null),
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
      addBatch(remoteCdn.shortTv || remoteCdn.short_tv || remoteCdn.shorts, "short_tv");
      addBatch(remoteCdn.midnight || remoteCdn.adult, "adult");
      addBatch(remoteCdn.items || remoteCdn.catalog, "movie");
    }

    const merged = mergeDuplicateItems([...localMovies, ...localSeries, ...remoteItems]);

    const liveSourceList = Array.isArray(remoteChannelsRaw?.channels)
      ? remoteChannelsRaw.channels
      : null;
    const channels = liveSourceList
      ? liveSourceList.map((c, i) => normalizeLiveChannel(c, i, activeToken)).filter(Boolean)
      : localChannels;

    cachedCatalog = merged;
    cachedChannels = channels.length > 0 ? channels : localChannels;
    lastSyncMs = Date.now();

    return applyRegionViews(cachedCatalog, cachedChannels, false, Boolean(remoteCdn));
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
      recommended,
      recentlyAdded,
      movies: movies.slice(0, 24),
      series: series.slice(0, 24),
      shortTv: shortTv.slice(0, 24),
      midnight: midnight.slice(0, 24),
      liveTvPreview: (channels || []).slice(0, 12),
    };
  }

  async function searchCatalog({ query, filter = "all", includeRemote = true } = {}) {
    const clean = String(query || "").trim();
    const queryNorm = normalizeText(clean);
    const queryCompact = compactText(clean);

    if (!cachedCatalog) {
      await syncAll();
    }

    if (!queryNorm) {
      return {
        query: clean,
        results: [],
        suggestions: [],
        liveMatches: [],
      };
    }

    // 1. Instant local partial-word / token / compact matching
    const localPool = [...(cachedCatalog || [])];
    const localChannelPool = [...(cachedChannels || [])];

    // 2. Remote live search against Cloudflare Edge API (/api/search) + IMDb autocomplete suggestions
    let remoteSearchItems = [];
    let suggestions = [];
    if (includeRemote && clean.length >= 2) {
      const cdnBase = getCdnBaseUrl();
      const firstChar = clean[0].toLowerCase().replace(/[^a-z0-9]/g, "") || "a";
      const imdbUrl = `https://v2.sg.media-imdb.com/suggestion/${firstChar}/${encodeURIComponent(
        clean.toLowerCase()
      )}.json`;

      const [edgeRes, imdbRes] = await Promise.all([
        fetchJsonWithTimeout(
          fetchImpl,
          `${cdnBase}/api/search?q=${encodeURIComponent(clean)}`,
          {},
          7000
        ).catch(() => null),
        fetchJsonWithTimeout(fetchImpl, imdbUrl, {}, 4000).catch(() => null),
      ]);

      const rawEdgeList = Array.isArray(edgeRes)
        ? edgeRes
        : Array.isArray(edgeRes?.results)
        ? edgeRes.results
        : Array.isArray(edgeRes?.items)
        ? edgeRes.items
        : [];
      remoteSearchItems = rawEdgeList
        .map((r, i) => normalizeRemoteCatalogItem(r, i, r.type || "movie"))
        .filter(Boolean);

      if (Array.isArray(imdbRes?.d)) {
        suggestions = imdbRes.d
          .map((d) => String(d.l || "").trim())
          .filter((t) => t.length >= 2)
          .slice(0, 6);
      }
    }

    const combinedItems = mergeDuplicateItems([...localPool, ...remoteSearchItems]);
    const scoredItems = combinedItems
      .map((item) => ({ item, score: scoreSearchMatch(item, queryNorm, queryCompact) }))
      .filter((entry) => entry.score > 0)
      .sort((a, b) => b.score - a.score)
      .map((entry) => entry.item);

    const liveMatches = localChannelPool
      .map((ch) => ({ ch, score: scoreSearchMatch(ch, queryNorm, queryCompact) }))
      .filter((entry) => entry.score > 0)
      .sort((a, b) => b.score - a.score)
      .map((entry) => entry.ch);

    // Local title suggestions merged with IMDb suggestions
    const localSuggestions = scoredItems.map((i) => i.title).slice(0, 6);
    const mergedSuggestions = Array.from(new Set([...localSuggestions, ...suggestions])).slice(0, 8);

    const filteredResults =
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

    return {
      query: clean,
      results: filteredResults,
      suggestions: mergedSuggestions,
      liveMatches,
    };
  }

  async function fetchMediaDetails(item) {
    if (!item || !item.id) return item;
    if (item.streamUrl && (!item.isSeries || (item.episodes && item.episodes.length > 0))) {
      return item;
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
  normalizeText,
  compactText,
  parseEpisodeString,
  parseHongniuPlayUrl,
  classifyContentItem,
  mergeDuplicateItems,
  scoreSearchMatch,
  createCatalogService,
};
