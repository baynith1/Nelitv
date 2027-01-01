import { el, safeImageUrl, svgIcon } from "../utils/dom.js";
import { renderFootballDashboard } from "./footballPage.js";

function channelThemeClass(channel) {
  const cat = String(channel.category || "").toLowerCase();
  const name = String(channel.name || "").toLowerCase();
  if (cat.includes("sport") || name.includes("sport")) return "theme-sports";
  if (cat.includes("movie") || name.includes("sinema") || name.includes("kix") || name.includes("mbc")) return "theme-movies";
  if (cat.includes("music") || cat.includes("kid") || name.includes("wasafi") || name.includes("crown")) return "theme-music";
  return "theme-news";
}

function channelMonogram(name) {
  const parts = String(name || "TV")
    .replace(/[^a-z0-9\s]/gi, " ")
    .trim()
    .split(/\s+/)
    .filter(Boolean);
  if (parts.length === 1) return parts[0].slice(0, 3).toUpperCase();
  return parts
    .slice(0, 3)
    .map((p) => p[0])
    .join("")
    .toUpperCase();
}

export function createPosterCard(
  item,
  { onOpenDetails, onPlay, progressPercent = 0, isContinue = false, isShortCard = false }
) {
  const thumbSrc = safeImageUrl(
    isContinue ? item.backdropUrl || item.posterUrl : item.posterUrl,
    isContinue ? "backdrop" : "poster"
  );
  const tagText = item.isAdult
    ? "18+ MIDNIGHT"
    : item.isShortTv
    ? "SHORT TV"
    : item.isSeries
    ? `${item.episodes?.length ? `${item.episodes.length} EPS` : "SERIES"}`
    : item.releaseYear || "HD";

  const thumbWrapClass = isContinue
    ? "poster-thumb-wrap landscape"
    : isShortCard || item.isShortTv
    ? "poster-thumb-wrap short-vertical"
    : "poster-thumb-wrap";

  return el(
    "button",
    {
      type: "button",
      className: `poster-card${isContinue ? " continue-card" : ""}`,
      onClick: () => (isContinue && onPlay ? onPlay(item) : onOpenDetails(item)),
    },
    [
      el("div", { className: thumbWrapClass }, [
        thumbSrc
          ? el("img", {
              src: thumbSrc,
              alt: item.title,
              className: "poster-thumb",
              loading: "lazy",
              decoding: "async",
            })
          : el("div", { className: "poster-fallback", text: item.title }),
        el("div", { className: "poster-hover-overlay" }, [
          el("div", { className: "poster-play-bubble" }, [svgIcon("play", 20)]),
        ]),
        el("span", {
          className: `poster-top-tag${item.isAdult ? " mature" : ""}`,
          text: tagText,
        }),
        item.rating && !isContinue
          ? el("span", { className: "poster-rating-pill", text: `★ ${item.rating}` })
          : null,
        progressPercent > 0
          ? el("div", { className: "poster-progress-track" }, [
              el("div", {
                className: "poster-progress-fill",
                style: `width:${Math.min(100, Math.max(3, progressPercent))}%`,
              }),
            ])
          : null,
      ]),
      el("div", { className: "poster-body" }, [
        el("div", { className: "poster-title", text: item.title }),
        el("div", {
          className: "poster-sub",
          text: isContinue
            ? `${progressPercent}% watched • Click to resume`
            : [item.genre, item.releaseYear, item.duration !== "HD" ? item.duration : ""]
                .filter(Boolean)
                .slice(0, 3)
                .join(" • "),
        }),
      ]),
    ]
  );
}

export function createLiveChannelCard(channel, { onPlayLive, staggerIndex = 0 }) {
  const logoSrc = safeImageUrl(channel.logoUrl);
  const themeClass = channelThemeClass(channel);
  const delayMs = Math.min(Math.max(0, Number(staggerIndex) || 0), 12) * 28;
  let logoNode;
  if (logoSrc) {
    const img = el("img", {
      src: logoSrc,
      alt: channel.name,
      className: "live-logo-img",
      loading: "lazy",
      decoding: "async",
    });
    const frame = el("div", { className: "live-logo-frame" }, [img]);
    img.addEventListener("error", () => {
      frame.replaceWith(el("div", { className: "live-logo-monogram", text: channelMonogram(channel.name) }));
    });
    logoNode = frame;
  } else {
    logoNode = el("div", { className: "live-logo-monogram", text: channelMonogram(channel.name) });
  }

  return el(
    "button",
    {
      type: "button",
      className: `live-card ${themeClass}`,
      style: `--tile-delay:${delayMs}ms`,
      onClick: () => onPlayLive(channel),
    },
    [
      el("div", { className: `live-card-stage ${themeClass}` }, [
        el("div", { className: "live-card-top" }, [
          el("span", { className: "live-pulse-pill" }, [
            el("span", { className: "live-pulse-dot" }),
            "LIVE",
          ]),
          el("span", {
            className: "live-format-pill",
            text: `HD • ${String(channel.streamFormat || "LIVE").toUpperCase()}`,
          }),
        ]),
        el("div", { className: "live-logo-center-wrap" }, [logoNode]),
      ]),
      el("div", { className: "live-card-body" }, [
        el("div", { style: "min-width:0;" }, [
          el("div", { className: "live-card-name", text: channel.name }),
          el("div", {
            className: "live-card-meta",
            text: channel.category || "Live Broadcast",
          }),
        ]),
        el("span", { className: "live-play-chip", "aria-hidden": "true" }, [svgIcon("play", 15)]),
      ]),
    ]
  );
}

function buildHorizontalShelf(title, items, renderCard, { badgeText = "", onSeeAll } = {}) {
  if (!items || items.length === 0) return null;

  const row = el(
    "div",
    { className: "poster-row" },
    items.map((item, idx) => renderCard(item, idx))
  );

  const scrollByAmount = (dir) => {
    row.scrollBy({ left: dir * 720, behavior: "smooth" });
  };

  return el("section", { className: "shelf-section" }, [
    el("div", { className: "shelf-header" }, [
      el("div", { className: "shelf-title-group" }, [
        el("h2", { className: "shelf-title", text: title }),
        badgeText ? el("span", { className: "badge muted", text: badgeText }) : null,
      ]),
      el("div", { className: "shelf-controls" }, [
        onSeeAll
          ? el("button", {
              type: "button",
              className: "shelf-more-link",
              text: "See all ›",
              onClick: onSeeAll,
            })
          : null,
        el(
          "button",
          {
            type: "button",
            className: "row-scroll-btn",
            "aria-label": `Scroll ${title} left`,
            onClick: () => scrollByAmount(-1),
          },
          [svgIcon("chevron_left", 16)]
        ),
        el(
          "button",
          {
            type: "button",
            className: "row-scroll-btn",
            "aria-label": `Scroll ${title} right`,
            onClick: () => scrollByAmount(1),
          },
          [svgIcon("chevron_right", 16)]
        ),
      ]),
    ]),
    row,
  ]);
}

export function renderHomePage({
  shelves,
  heroIndex,
  isLoading,
  isOffline = false,
  error,
  onSelectHeroIndex,
  onOpenDetails,
  onPlayItem,
  onPlayLive,
  onNavigate,
  onRetry,
}) {
  const wrapper = el("div");

  if (isOffline) {
    wrapper.appendChild(
      el("div", { className: "offline-banner" }, [
        el("div", { className: "offline-banner-copy" }, [
          el("span", { className: "offline-dot large" }),
          el("div", {}, [
            el("div", { className: "offline-banner-title", text: "You are in Offline Mode" }),
            el("div", {
              className: "offline-banner-sub",
              text: "Browse cached titles or switch to Library → Downloads to watch saved videos offline.",
            }),
          ]),
        ]),
        el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;" }, [
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Open Offline Downloads",
            onClick: () => onNavigate("library"),
          }),
          el("button", {
            type: "button",
            className: "btn btn-primary btn-sm",
            text: "Retry Connection",
            onClick: onRetry,
          }),
        ]),
      ])
    );
  }

  if (isLoading && (!shelves || !shelves.featured?.length)) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("h3", { text: "Loading NeliPlay Catalog" }),
        el("p", { text: "Syncing HD movies, multi-season series, Short TV, and Live TV channels..." }),
      ])
    );
    return wrapper;
  }

  if (error && (!shelves || !shelves.movies?.length)) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: "Unable to load content" }),
        el("p", { text: error }),
        el("button", {
          type: "button",
          className: "btn btn-primary",
          text: "Retry Sync",
          onClick: onRetry,
        }),
      ])
    );
    return wrapper;
  }

  const featuredList = shelves?.featured || [];
  const activeIdx = heroIndex % Math.max(1, featuredList.length);
  const activeHero = featuredList[activeIdx] || null;

  if (activeHero) {
    const heroImg = safeImageUrl(activeHero.backdropUrl || activeHero.posterUrl);
    wrapper.appendChild(
      el("section", { className: "hero-banner" }, [
        heroImg
          ? el("img", { src: heroImg, alt: activeHero.title, className: "hero-bg-img" })
          : null,
        el("div", { className: "hero-scrim" }),
        el("div", { className: "hero-inner" }, [
          el("div", { className: "hero-content" }, [
            el("div", { className: "hero-badges" }, [
              el("span", { className: "badge pink", text: "FEATURED ON NELIPLAY" }),
              activeHero.rating
                ? el("span", { className: "badge gold", text: `★ ${activeHero.rating}` })
                : null,
              el("span", { className: "badge", text: activeHero.genre || "Cinema" }),
            ]),
            el("h1", { className: "hero-title", text: activeHero.title }),
            el("div", {
              className: "hero-meta",
              text: [
                activeHero.releaseYear,
                activeHero.duration,
                activeHero.isSeries && activeHero.episodes?.length
                  ? `${activeHero.episodes.length} Episodes`
                  : null,
                activeHero.language,
              ]
                .filter(Boolean)
                .join("  •  "),
            }),
            el("p", {
              className: "hero-synopsis",
              text:
                activeHero.synopsis ||
                "Stream HD movies, multi-season series, Short TV, and live channels on NeliPlay for Windows.",
            }),
            el("div", { className: "hero-actions" }, [
              el(
                "button",
                {
                  type: "button",
                  className: "btn btn-primary btn-lg",
                  onClick: () => onPlayItem(activeHero),
                },
                [svgIcon("play", 17), "Watch Now"]
              ),
              el(
                "button",
                {
                  type: "button",
                  className: "btn btn-glass btn-lg",
                  onClick: () => onOpenDetails(activeHero),
                },
                [svgIcon("info", 17), "Details"]
              ),
            ]),
          ]),
          featuredList.length > 1
            ? el(
                "div",
                { className: "hero-thumb-strip", role: "tablist", "aria-label": "Featured titles" },
                featuredList.map((feat, idx) => {
                  const thumb = safeImageUrl(feat.backdropUrl || feat.posterUrl);
                  return el(
                    "button",
                    {
                      type: "button",
                      className: `hero-thumb-btn${idx === activeIdx ? " active" : ""}`,
                      title: feat.title,
                      "aria-label": `Feature ${feat.title}`,
                      onClick: () => onSelectHeroIndex(idx),
                    },
                    [thumb ? el("img", { src: thumb, alt: feat.title }) : null]
                  );
                })
              )
            : null,
        ]),
      ])
    );
  }

  // Continue Watching — strictly excludes Midnight content
  if (shelves?.continueWatching?.length > 0) {
    wrapper.appendChild(
      buildHorizontalShelf(
        "Continue Watching",
        shelves.continueWatching,
        (entry) =>
          createPosterCard(entry, {
            onOpenDetails,
            onPlay: onPlayItem,
            progressPercent: entry.progressPercent || 10,
            isContinue: true,
          }),
        { badgeText: "Resume on PC", onSeeAll: () => onNavigate("library") }
      )
    );
  }

  const createRankedCard = (item, rankIndex) =>
    el("div", { className: "top10-card-wrap" }, [
      el("span", { className: "top10-rank-num", text: String(rankIndex + 1) }),
      createPosterCard(item, { onOpenDetails }),
    ]);

  const sections = [
    shelves?.topTenTrending?.length > 0
      ? buildHorizontalShelf(
          "Top 10 Trending on NeliPlay",
          shelves.topTenTrending,
          (item, idx) => createRankedCard(item, idx),
          { badgeText: "Most Popular" }
        )
      : null,
    buildHorizontalShelf(
      "Recommended for You",
      shelves?.recommended,
      (item) => createPosterCard(item, { onOpenDetails }),
      { badgeText: "Top Rated" }
    ),
    buildHorizontalShelf(
      "Live TV Now",
      shelves?.liveTvPreview,
      (ch, idx) => createLiveChannelCard(ch, { onPlayLive, staggerIndex: idx }),
      { badgeText: "Sports & Live Broadcasts", onSeeAll: () => onNavigate("live_tv") }
    ),
    buildHorizontalShelf(
      "Action & Thriller",
      shelves?.actionAndThriller,
      (item) => createPosterCard(item, { onOpenDetails }),
      { badgeText: "High Energy" }
    ),
    buildHorizontalShelf(
      "Recently Added",
      shelves?.recentlyAdded,
      (item) => createPosterCard(item, { onOpenDetails })
    ),
    buildHorizontalShelf(
      "Movies",
      shelves?.movies,
      (item) => createPosterCard(item, { onOpenDetails }),
      { onSeeAll: () => onNavigate("movies") }
    ),
    buildHorizontalShelf(
      "Series",
      shelves?.series,
      (item) => createPosterCard(item, { onOpenDetails }),
      { onSeeAll: () => onNavigate("series") }
    ),
    buildHorizontalShelf(
      "Short TV",
      shelves?.shortTv,
      (item) => createPosterCard(item, { onOpenDetails, isShortCard: true }),
      { badgeText: "Mini Dramas", onSeeAll: () => onNavigate("short_tv") }
    ),
    buildHorizontalShelf(
      "Midnight",
      shelves?.midnight,
      (item) => createPosterCard(item, { onOpenDetails }),
      { badgeText: "18+ Mature", onSeeAll: () => onNavigate("midnight") }
    ),
  ];

  for (const s of sections) {
    if (s) wrapper.appendChild(s);
  }

  return wrapper;
}

export function renderCategoryPage({
  title,
  subtitle,
  items,
  selectedGenre,
  selectedYear = "All",
  selectedRegion = "All",
  selectedSort = "popularity",
  filtersCollapsed = false,
  onSelectGenre,
  onUpdateFilters,
  onOpenDetails,
  onRefresh,
  isMidnight = false,
  isShortTv = false,
}) {
  const wrapper = el("div");
  const baseItems = items || [];

  const genreSet = new Set();
  for (const item of baseItems) {
    const raw = String(item.genre || "").trim();
    if (!raw) continue;
    raw.split(/[,/|•]/).forEach((part) => {
      const clean = part.trim();
      if (clean && clean.length <= 22) genreSet.add(clean);
    });
  }
  const genres = ["All", ...Array.from(genreSet).slice(0, 14)];
  const years = ["All", "2026", "2025", "2024", "2023", "2022", "2021", "2020", "2010s", "Classic"];
  const regions = ["All", "America", "Korea", "China", "Africa", "Europe"];
  const sorts = [
    { id: "popularity", label: "Popularity" },
    { id: "latest", label: "Latest" },
    { id: "rating", label: "Top Rated" },
  ];

  const updateFilter = (patch) => {
    if (onUpdateFilters) {
      onUpdateFilters(patch);
    } else if (patch.genre && onSelectGenre) {
      onSelectGenre(patch.genre);
    }
  };

  let filtered = baseItems.filter((item) => {
    if (selectedGenre && selectedGenre !== "All") {
      const g = String(item.genre || "").toLowerCase();
      if (!g.includes(selectedGenre.toLowerCase())) return false;
    }
    if (selectedYear && selectedYear !== "All") {
      const yr = Number(String(item.releaseYear || "").slice(0, 4)) || 0;
      if (selectedYear === "2010s") {
        if (yr < 2010 || yr > 2019) return false;
      } else if (selectedYear === "Classic") {
        if (yr === 0 || yr >= 2010) return false;
      } else if (yr !== Number(selectedYear)) {
        return false;
      }
    }
    if (selectedRegion && selectedRegion !== "All") {
      const r = selectedRegion.toLowerCase();
      const country = String(item.country || "").toLowerCase();
      const lang = String(item.language || "").toLowerCase();
      const titleAndGenre = `${item.title || ""} ${item.genre || ""}`.toLowerCase();
      if (r === "america") {
        if (!country.includes("united states") && !country.includes("usa") && !country.includes("america") && !lang.includes("english")) return false;
      } else if (r === "korea") {
        if (!country.includes("korea") && !lang.includes("korean") && !titleAndGenre.includes("k-drama")) return false;
      } else if (r === "china") {
        if (!country.includes("china") && !lang.includes("chinese") && !lang.includes("mandarin") && !titleAndGenre.includes("c-drama")) return false;
      } else if (r === "africa") {
        if (!country.includes("tanzania") && !country.includes("nigeria") && !country.includes("kenya") && !country.includes("south africa") && !country.includes("africa")) return false;
      } else if (r === "europe") {
        if (!country.includes("united kingdom") && !country.includes("uk") && !country.includes("france") && !country.includes("spain") && !country.includes("germany") && !country.includes("italy")) return false;
      }
    }
    return true;
  });

  if (selectedSort === "latest") {
    filtered = [...filtered].sort((a, b) => (Number(b.releaseYear) || 0) - (Number(a.releaseYear) || 0));
  } else if (selectedSort === "rating") {
    filtered = [...filtered].sort((a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0));
  }

  wrapper.appendChild(
    el("div", { className: "page-header compact-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: title }),
        el("p", { className: "page-subtitle", text: subtitle }),
      ]),
      el("div", { style: "display:flex;align-items:center;gap:10px;" }, [
        el("span", { className: "badge muted", text: `${filtered.length} titles` }),
        el("button", {
          type: "button",
          className: "mb-filter-toggle-btn",
          text: filtersCollapsed ? "Expand options ▾" : "Collapse options ▴",
          onClick: () => updateFilter({ collapsed: !filtersCollapsed }),
        }),
        onRefresh
          ? el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary btn-sm",
                onClick: onRefresh,
              },
              [svgIcon("refresh", 14), "Refresh"]
            )
          : null,
      ]),
    ])
  );

  if (isMidnight) {
    wrapper.appendChild(
      el("div", {
        className: "alert-box info",
        text: "Midnight Rule Active: Midnight titles are strictly excluded from Continue Watching only. Watch History behavior is preserved.",
      })
    );
  }

  if (!filtersCollapsed) {
    const buildFilterRow = (label, options, activeVal, onPick) =>
      el("div", { className: "mb-filter-row" }, [
        el("span", { className: "mb-filter-row-label", text: label }),
        el(
          "div",
          { className: "mb-filter-row-items" },
          options.map((opt) => {
            const val = typeof opt === "string" ? opt : opt.id;
            const text = typeof opt === "string" ? opt : opt.label;
            return el("button", {
              type: "button",
              className: `mb-filter-chip${activeVal === val ? " active" : ""}`,
              text,
              onClick: () => onPick(val),
            });
          })
        ),
      ]);

    wrapper.appendChild(
      el("section", { className: "mb-filter-matrix", "aria-label": `${title} filters` }, [
        genres.length > 2
          ? buildFilterRow("Genre", genres, selectedGenre || "All", (val) => updateFilter({ genre: val }))
          : null,
        buildFilterRow("Year", years, selectedYear || "All", (val) => updateFilter({ year: val })),
        buildFilterRow("Region", regions, selectedRegion || "All", (val) => updateFilter({ region: val })),
        buildFilterRow("Sort", sorts, selectedSort || "popularity", (val) => updateFilter({ sort: val })),
      ])
    );
  }

  if (filtered.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: `No ${title} titles match these filters` }),
        el("p", {
          text: "Reset your Genre, Year, or Region filters or click Refresh to sync the latest NeliPlay catalog.",
        }),
        el("div", { style: "display:flex;gap:10px;justify-content:center;flex-wrap:wrap;" }, [
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Reset Filters",
            onClick: () => updateFilter({ genre: "All", year: "All", region: "All", sort: "popularity" }),
          }),
          onRefresh
            ? el(
                "button",
                {
                  type: "button",
                  className: "btn btn-primary btn-sm",
                  onClick: onRefresh,
                },
                [svgIcon("refresh", 14), "Sync Latest Catalog"]
              )
            : null,
        ]),
      ])
    );
  } else {
    wrapper.appendChild(
      el(
        "div",
        { className: `poster-grid${isShortTv ? " short-grid" : ""}` },
        filtered.map((item) => createPosterCard(item, { onOpenDetails, isShortCard: isShortTv }))
      )
    );
  }

  return wrapper;
}

export function renderLiveTvPage({
  channels,
  selectedCategory,
  subTab = "channels",
  footballState,
  onSelectSubTab,
  onSelectCategory,
  onPlayLive,
  onRefresh,
  onSelectFootballLeague,
  onSelectFootballTab,
  onRefreshFootball,
  onOpenMatchAnalytics,
}) {
  const wrapper = el("div");
  const categories = [
    "All",
    ...Array.from(new Set((channels || []).map((c) => c.category || "News & Entertainment"))),
  ];
  const filtered =
    !selectedCategory || selectedCategory === "All"
      ? channels || []
      : (channels || []).filter((c) => c.category === selectedCategory);

  const liveMatchCount = footballState?.scoreboard?.live?.length || 0;

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: subTab === "football" ? "Football Center & Live Analytics" : "Live TV" }),
        el("p", {
          className: "page-subtitle",
          text:
            subTab === "football"
              ? "Real-time football scores, match clocks, standings, scorers, cards, and lineups."
              : "All NeliPlay Live TV channels — Sports, entertainment, movies, kids, music, and news.",
        }),
      ]),
      el("div", { className: "live-header-controls" }, [
        el("div", { className: "segmented-switch", role: "tablist" }, [
          el(
            "button",
            {
              type: "button",
              className: `segmented-btn${subTab !== "football" ? " active" : ""}`,
              onClick: () => (onSelectSubTab ? onSelectSubTab("channels") : null),
            },
            [svgIcon("live", 14), el("span", { text: `Live Channels (${(channels || []).length})` })]
          ),
          el(
            "button",
            {
              type: "button",
              className: `segmented-btn${subTab === "football" ? " active" : ""}`,
              onClick: () => (onSelectSubTab ? onSelectSubTab("football") : null),
            },
            [
              el("span", { className: "live-pulse-dot" }),
              el("span", { text: liveMatchCount > 0 ? `Football Center (${liveMatchCount} Live)` : "Football Center" }),
            ]
          ),
        ]),
        subTab !== "football" && onRefresh
          ? el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary btn-sm",
                onClick: onRefresh,
              },
              [svgIcon("refresh", 14), "Refresh"]
            )
          : null,
      ]),
    ])
  );

  if (subTab === "football") {
    wrapper.appendChild(
      renderFootballDashboard({
        footballState,
        onSelectLeague: onSelectFootballLeague,
        onSelectSubTab: onSelectFootballTab,
        onRefresh: onRefreshFootball,
        onOpenMatchAnalytics,
      })
    );
    return wrapper;
  }

  wrapper.appendChild(
    el(
      "div",
      { className: "chip-bar" },
      categories.map((cat) =>
        el("button", {
          type: "button",
          className: `chip${(selectedCategory || "All") === cat ? " active" : ""}`,
          text: cat,
          onClick: () => onSelectCategory(cat),
        })
      )
    )
  );

  if (filtered.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: "No live channels in this category" }),
        el("p", { text: "Switch to All or check your region settings in Me & Settings." }),
      ])
    );
  } else {
    wrapper.appendChild(
      el(
        "div",
        { className: "live-grid" },
        filtered.map((ch, idx) => createLiveChannelCard(ch, { onPlayLive, staggerIndex: idx }))
      )
    );
  }
  return wrapper;
}

/**
 * Redesigned Editorial Movie & Series Details Modal (inspired by Watch It):
 * - Crisp split-column hero with large poster + ambient backdrop, full metadata (year, runtime, rating, genres, languages)
 * - Real TMDB overview & cast list
 * - Watch Now, Favorite, Save to Library, and Download (with clear DRM note when unavailable)
 * - Seasons & Episodes grid with per-episode progress
 * - Real Similar Titles & Recommended For You carousels (strictly hidden when loading or empty — zero fake fillers)
 */
export function renderContentDetailsModal({
  item,
  isDetailsLoading = false,
  isFavorite = false,
  isSaved = false,
  episodeProgress,
  onPlay,
  onPlayEpisode,
  onDownload,
  onDownloadBatch,
  onToggleFavorite,
  onToggleSaved,
  onOpenRelated,
  onClose,
}) {
  const backdropSrc = safeImageUrl(item.backdropUrl || item.posterUrl);
  const posterSrc = safeImageUrl(item.posterUrl);
  let selectedSeasonIdx = 0;
  let selectedSourceIdx = 0;

  const sources = Array.isArray(item.playbackSources) ? item.playbackSources : [];
  const seasons =
    Array.isArray(item.seasons) && item.seasons.length > 0
      ? item.seasons
      : Array.isArray(item.episodes) && item.episodes.length > 0
      ? [{ seasonNumber: 1, title: "Season 1", episodes: item.episodes }]
      : [];

  const genresList = Array.isArray(item.genresList) && item.genresList.length > 0
    ? item.genresList
    : String(item.genre || "")
        .split(/[,/|•]/)
        .map((g) => g.trim())
        .filter(Boolean);

  const availableLanguages = Array.isArray(item.availableLanguages) && item.availableLanguages.length > 0
    ? item.availableLanguages
    : item.language
    ? [item.language]
    : [];

  const castList = Array.isArray(item.cast) ? item.cast.slice(0, 8) : [];
  const similarItems = Array.isArray(item.similarItems) ? item.similarItems : [];
  const recommendedItems = Array.isArray(item.recommendedItems) ? item.recommendedItems : [];

  const isDrmProtected = Boolean(
    item.drmLicenseUrl ||
      item.drmClearKey ||
      /\.mpd(\?|$)/i.test(String(item.streamUrl || ""))
  );
  const canDownloadMovie = Boolean(item.downloadEnabled && !item.isAdult && !seasons.length && !isDrmProtected);

  const episodesContainer = el("div");
  const sourceChipBar = el("div");

  function renderSourceSwitcher() {
    while (sourceChipBar.firstChild) sourceChipBar.removeChild(sourceChipBar.firstChild);
    if (sources.length <= 1) return;
    sourceChipBar.appendChild(
      el("div", { style: "margin-bottom:14px;" }, [
        el("div", {
          className: "details-meta-label",
          text: "AUDIO / STREAM VERSION",
        }),
        el(
          "div",
          { className: "chip-bar", style: "margin-bottom:0;" },
          sources.map((src, idx) =>
            el("button", {
              type: "button",
              className: `chip${idx === selectedSourceIdx ? " active" : ""}`,
              text: src.label || src.language || `Source ${idx + 1}`,
              onClick: () => {
                selectedSourceIdx = idx;
                renderSourceSwitcher();
              },
            })
          )
        ),
      ])
    );
  }

  function renderSeasonEpisodes() {
    while (episodesContainer.firstChild) episodesContainer.removeChild(episodesContainer.firstChild);
    const activeSeason = seasons[selectedSeasonIdx];
    if (!activeSeason) return;

    const seasonHeaderRow = el("div", {
      style: "display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;margin-bottom:14px;",
    });

    if (seasons.length > 1) {
      seasonHeaderRow.appendChild(
        el(
          "div",
          { className: "chip-bar", style: "margin-bottom:0;" },
          seasons.map((s, idx) =>
            el("button", {
              type: "button",
              className: `chip${idx === selectedSeasonIdx ? " active" : ""}`,
              text: `${s.title || `Season ${s.seasonNumber}`} (${s.episodes?.length || 0})`,
              onClick: () => {
                selectedSeasonIdx = idx;
                renderSeasonEpisodes();
              },
            })
          )
        )
      );
    } else {
      seasonHeaderRow.appendChild(
        el("span", {
          className: "badge muted",
          text: `${activeSeason.title || "Season 1"} • ${(activeSeason.episodes || []).length} episodes`,
        })
      );
    }

    const downloadableEps = (activeSeason.episodes || []).filter(
      (ep) => Boolean(ep?.streamUrl) && !/\.mpd(\?|$)/i.test(String(ep.streamUrl || ""))
    );
    if (item.downloadEnabled && !item.isAdult && downloadableEps.length > 1 && onDownloadBatch) {
      seasonHeaderRow.appendChild(
        el(
          "button",
          {
            type: "button",
            className: "btn btn-secondary btn-sm",
            onClick: () => {
              const batchPayloads = downloadableEps.map((ep) => ({
                ...item,
                downloadId: `${item.id}_${ep.id}`,
                episodeId: ep.id,
                episodeLabel: `S${ep.seasonNumber || 1}E${ep.episodeNumber || 1}`,
                streamUrl: ep.streamUrl,
              }));
              onDownloadBatch(batchPayloads, activeSeason.title || `Season ${activeSeason.seasonNumber || 1}`);
            },
          },
          [
            svgIcon("download", 14),
            `Download ${activeSeason.title || "Season"} (${downloadableEps.length} eps)`,
          ]
        )
      );
    }

    episodesContainer.appendChild(seasonHeaderRow);

    episodesContainer.appendChild(
      el(
        "div",
        { className: "episode-grid" },
        (activeSeason.episodes || []).map((ep) => {
          const epProg = episodeProgress?.[ep.id];
          const pct = epProg?.completed ? 100 : Number(epProg?.progressPercent || 0);
          return el("div", { className: "episode-card" }, [
            el("div", { className: "episode-card-head" }, [
              el("span", {
                className: "episode-num-pill",
                text: `S${ep.seasonNumber || 1} • E${ep.episodeNumber || 1}`,
              }),
              el("span", {
                style: "font-size:11px;color:var(--text-muted);font-weight:600;",
                text: epProg?.completed
                  ? "Watched"
                  : pct > 0
                  ? `${pct}%`
                  : ep.language || "HD",
              }),
            ]),
            el("div", {
              style: "font-weight:700;font-size:13.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;",
              text: ep.title || `Episode ${ep.episodeNumber}`,
            }),
            pct > 0
              ? el("div", { className: "episode-progress-mini" }, [
                  el("div", {
                    className: "episode-progress-mini-fill",
                    style: `width:${Math.min(100, pct)}%`,
                  }),
                ])
              : null,
            el("div", { style: "display:flex;gap:6px;margin-top:4px;" }, [
              el(
                "button",
                {
                  type: "button",
                  className: "btn btn-primary btn-sm",
                  style: "flex:1;",
                  onClick: () => onPlayEpisode(item, ep),
                },
                [svgIcon("play", 13), pct > 0 && !epProg?.completed ? "Resume" : "Play"]
              ),
              item.downloadEnabled && !item.isAdult && !/\.mpd(\?|$)/i.test(String(ep.streamUrl || ""))
                ? el(
                    "button",
                    {
                      type: "button",
                      className: "btn btn-secondary btn-sm",
                      title: "Download episode for offline in-app playback",
                      "aria-label": `Download ${ep.title}`,
                      onClick: () =>
                        onDownload({
                          ...item,
                          downloadId: `${item.id}_${ep.id}`,
                          episodeId: ep.id,
                          episodeLabel: `S${ep.seasonNumber}E${ep.episodeNumber}`,
                          streamUrl: ep.streamUrl,
                        }),
                    },
                    [svgIcon("download", 14)]
                  )
                : null,
            ]),
          ]);
        })
      )
    );
  }

  renderSourceSwitcher();
  renderSeasonEpisodes();

  const allEpisodes = seasons.flatMap((s) => s.episodes || []);
  const resumeEp =
    allEpisodes.find((ep) => {
      const p = episodeProgress?.[ep.id];
      return p && !p.completed && Number(p.positionSec || 0) > 5;
    }) || allEpisodes[0];

  const playSelectedItem = () => {
    if (resumeEp) {
      onPlayEpisode(item, resumeEp);
      return;
    }
    const chosenSource = sources[selectedSourceIdx];
    if (chosenSource && chosenSource.streamUrl) {
      const reordered = [chosenSource, ...sources.filter((_, i) => i !== selectedSourceIdx)];
      onPlay({ ...item, streamUrl: chosenSource.streamUrl, playbackSources: reordered });
    } else {
      onPlay(item);
    }
  };

  const metaLineParts = [
    item.country,
    item.releaseYear,
    item.runtime || (item.duration && item.duration !== "HD" ? item.duration : ""),
    seasons.length > 0 ? `${seasons.length} Season${seasons.length === 1 ? "" : "s"}` : "",
  ].filter(Boolean);

  return el(
    "div",
    {
      className: "modal-backdrop",
      onClick: (e) => {
        if (e.target === e.currentTarget) onClose();
      },
    },
    [
      el("div", { className: "modal-card details-modal" }, [
        el("div", { className: "details-scroll" }, [
          el("div", { className: "details-hero" }, [
            backdropSrc
              ? el("img", { src: backdropSrc, alt: item.title, className: "details-hero-bg" })
              : null,
            el("div", { className: "details-hero-scrim" }),
            el(
              "button",
              {
                type: "button",
                className: "details-close-btn",
                "aria-label": "Close details",
                onClick: onClose,
              },
              [svgIcon("close", 18)]
            ),
            el("div", { className: "details-hero-inner editorial" }, [
              posterSrc || backdropSrc
                ? el("img", {
                    src: posterSrc || backdropSrc,
                    alt: item.title,
                    className: "details-poster editorial",
                  })
                : null,
              el("div", { className: "details-info" }, [
                el("div", { className: "details-title-row" }, [
                  el("h2", { className: "details-title", text: item.title }),
                  item.isAdult ? el("span", { className: "badge live", text: "18+" }) : null,
                ]),
                metaLineParts.length > 0
                  ? el("div", { className: "details-meta-line", text: metaLineParts.join("  •  ") })
                  : null,
                el("div", { className: "hero-badges" }, [
                  ...genresList.slice(0, 4).map((g) => el("span", { className: "badge", text: g })),
                  item.isShortTv ? el("span", { className: "badge cyan", text: "SHORT TV" }) : null,
                  item.rating ? el("span", { className: "badge gold", text: `★ ${item.rating}` }) : null,
                ]),
                item.synopsis
                  ? el("p", { className: "details-synopsis", text: item.synopsis })
                  : isDetailsLoading
                  ? el("p", { className: "details-synopsis muted", text: "Loading full overview & cast details..." })
                  : null,

                availableLanguages.length > 0
                  ? el("div", { className: "details-meta-block" }, [
                      el("div", { className: "details-meta-label", text: "LANGUAGES" }),
                      el("div", { className: "details-meta-value", text: availableLanguages.join(", ") }),
                    ])
                  : null,

                castList.length > 0
                  ? el("div", { className: "details-meta-block" }, [
                      el("div", { className: "details-meta-label", text: "CAST" }),
                      el("div", {
                        className: "details-meta-value",
                        text: castList.map((c) => (typeof c === "string" ? c : c.name)).filter(Boolean).join(", "),
                      }),
                    ])
                  : null,

                sourceChipBar,

                el("div", { className: "details-action-bar" }, [
                  el(
                    "button",
                    {
                      type: "button",
                      className: "btn btn-primary btn-lg",
                      onClick: playSelectedItem,
                    },
                    [
                      svgIcon("play", 16),
                      resumeEp
                        ? `Watch S${resumeEp.seasonNumber || 1} E${resumeEp.episodeNumber || 1}`
                        : "Watch Now",
                    ]
                  ),
                  el(
                    "button",
                    {
                      type: "button",
                      className: `btn ${isFavorite ? "btn-accent-outline" : "btn-secondary"}`,
                      onClick: () => onToggleFavorite && onToggleFavorite(item),
                    },
                    [svgIcon("heart", 16), isFavorite ? "Favorited" : "Favorite"]
                  ),
                  el(
                    "button",
                    {
                      type: "button",
                      className: `btn ${isSaved ? "btn-accent-outline" : "btn-secondary"}`,
                      onClick: () => (onToggleSaved ? onToggleSaved(item) : onToggleFavorite && onToggleFavorite(item)),
                    },
                    [svgIcon("bookmark", 16), isSaved ? "Saved" : "Save to Library"]
                  ),
                  canDownloadMovie
                    ? el(
                        "button",
                        {
                          type: "button",
                          className: "btn btn-secondary",
                          onClick: () => onDownload(item),
                        },
                        [svgIcon("download", 16), "Download"]
                      )
                    : isDrmProtected && !seasons.length
                    ? el("span", {
                        className: "badge muted",
                        title: "DRM-protected streams can only be streamed online.",
                        text: "Stream Only (DRM)",
                      })
                    : null,
                ]),
              ]),
            ]),
          ]),

          el("div", { className: "details-body" }, [
            seasons.length > 0
              ? el("div", { style: "margin-bottom:26px;" }, [
                  el("h3", {
                    className: "details-section-title",
                    text: `Seasons & Episodes (${allEpisodes.length} available)`,
                  }),
                  episodesContainer,
                ])
              : null,

            isDetailsLoading && similarItems.length === 0 && recommendedItems.length === 0
              ? el("div", { className: "details-loading-row" }, [
                  el("div", { className: "spinner small" }),
                  el("span", { text: "Loading related & recommended titles..." }),
                ])
              : null,

            similarItems.length > 0
              ? el("div", { style: "margin-bottom:24px;" }, [
                  el("h3", { className: "details-section-title", text: "People Also Watch" }),
                  el(
                    "div",
                    { className: "related-row" },
                    similarItems.slice(0, 8).map((rel) =>
                      createPosterCard(rel, {
                        onOpenDetails: (chosen) => (onOpenRelated ? onOpenRelated(chosen) : null),
                      })
                    )
                  ),
                ])
              : null,

            recommendedItems.length > 0
              ? el("div", {}, [
                  el("h3", { className: "details-section-title", text: "Recommended For You" }),
                  el(
                    "div",
                    { className: "related-row" },
                    recommendedItems.slice(0, 8).map((rel) =>
                      createPosterCard(rel, {
                        onOpenDetails: (chosen) => (onOpenRelated ? onOpenRelated(chosen) : null),
                      })
                    )
                  ),
                ])
              : null,
          ]),
        ]),
      ]),
    ]
  );
}
