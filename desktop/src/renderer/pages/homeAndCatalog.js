import { el, safeImageUrl, svgIcon } from "../utils/dom.js";

export function createPosterCard(item, { onOpenDetails, onPlay, progressPercent = 0, isContinue = false }) {
  const thumbSrc = safeImageUrl(isContinue ? item.backdropUrl || item.posterUrl : item.posterUrl);
  const tagText = item.isAdult
    ? "18+ MIDNIGHT"
    : item.narrated
    ? "SWAHILI"
    : item.isShortTv
    ? "SHORT TV"
    : item.isSeries
    ? "SERIES"
    : item.releaseYear || "HD";

  return el(
    "button",
    {
      type: "button",
      className: "poster-card",
      onClick: () => (isContinue && onPlay ? onPlay(item) : onOpenDetails(item)),
    },
    [
      el(
        "div",
        { className: `poster-thumb-wrap${isContinue ? " landscape" : ""}` },
        [
          thumbSrc
            ? el("img", {
                src: thumbSrc,
                alt: item.title,
                className: "poster-thumb",
                loading: "lazy",
              })
            : el("div", { className: "poster-fallback", text: item.title }),
          el("span", {
            className: `poster-top-tag${item.narrated ? " swahili" : ""}`,
            text: tagText,
          }),
          progressPercent > 0
            ? el("div", { className: "poster-progress-track" }, [
                el("div", {
                  className: "poster-progress-fill",
                  style: `width:${Math.min(100, Math.max(3, progressPercent))}%`,
                }),
              ])
            : null,
        ]
      ),
      el("div", { className: "poster-body" }, [
        el("div", { className: "poster-title", text: item.title }),
        el("div", {
          className: "poster-sub",
          text: isContinue
            ? `${progressPercent}% watched • Resume`
            : [item.genre, item.releaseYear, item.rating ? `★ ${item.rating}` : ""]
                .filter(Boolean)
                .join(" • "),
        }),
      ]),
    ]
  );
}

export function createLiveChannelCard(channel, { onPlayLive }) {
  return el(
    "button",
    {
      type: "button",
      className: "live-card",
      onClick: () => onPlayLive(channel),
    },
    [
      el("div", { className: "live-card-top" }, [
        el("span", { className: "badge live", text: "● LIVE" }),
        el("span", {
          className: "badge muted",
          text: String(channel.streamFormat || "LIVE").toUpperCase(),
        }),
      ]),
      el("div", { className: "live-card-name", text: channel.name }),
      el("div", {
        className: "live-card-meta",
        text: `${channel.category || "Live Broadcast"} • Click to watch`,
      }),
    ]
  );
}

function buildHorizontalShelf(title, items, renderCard, { badgeText = "", onSeeAll } = {}) {
  if (!items || items.length === 0) return null;

  const row = el(
    "div",
    { className: "poster-row" },
    items.map((item) => renderCard(item))
  );

  const scrollByAmount = (dir) => {
    row.scrollBy({ left: dir * 640, behavior: "smooth" });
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
              className: "btn btn-secondary btn-sm",
              text: "See All",
              onClick: onSeeAll,
            })
          : null,
        el("button", {
          type: "button",
          className: "row-scroll-btn",
          "aria-label": `Scroll ${title} left`,
          text: "‹",
          onClick: () => scrollByAmount(-1),
        }),
        el("button", {
          type: "button",
          className: "row-scroll-btn",
          "aria-label": `Scroll ${title} right`,
          text: "›",
          onClick: () => scrollByAmount(1),
        }),
      ]),
    ]),
    row,
  ]);
}

export function renderHomePage({
  shelves,
  heroIndex,
  isLoading,
  error,
  onSelectHeroIndex,
  onOpenDetails,
  onPlayItem,
  onPlayLive,
  onNavigate,
  onRetry,
}) {
  const wrapper = el("div");

  if (isLoading && (!shelves || !shelves.featured?.length)) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("div", { text: "Loading NeliPlay cinematic catalog..." }),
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
          text: "Retry",
          onClick: onRetry,
        }),
      ])
    );
    return wrapper;
  }

  const featuredList = shelves?.featured || [];
  const activeHero = featuredList[heroIndex % Math.max(1, featuredList.length)] || null;

  if (activeHero) {
    const heroImg = safeImageUrl(activeHero.backdropUrl || activeHero.posterUrl);
    wrapper.appendChild(
      el("section", { className: "hero-banner" }, [
        heroImg
          ? el("img", { src: heroImg, alt: activeHero.title, className: "hero-bg-img" })
          : null,
        el("div", { className: "hero-scrim" }),
        el("div", { className: "hero-content" }, [
          el("div", { className: "hero-badges" }, [
            el("span", { className: "badge pink", text: "FEATURED ON NELIPLAY" }),
            activeHero.narrated
              ? el("span", { className: "badge", text: "SWAHILI NARRATED" })
              : null,
            el("span", { className: "badge", text: activeHero.genre || "Cinema" }),
          ]),
          el("h1", { className: "hero-title", text: activeHero.title }),
          el("div", {
            className: "hero-meta",
            text: [
              activeHero.releaseYear,
              activeHero.duration,
              activeHero.rating ? `★ ${activeHero.rating}` : "",
              activeHero.language,
            ]
              .filter(Boolean)
              .join("  •  "),
          }),
          el("p", {
            className: "hero-synopsis",
            text: activeHero.synopsis || "Stream premium Swahili cinema and series on NeliPlay.",
          }),
          el("div", { className: "hero-actions" }, [
            el(
              "button",
              {
                type: "button",
                className: "btn btn-primary",
                onClick: () => onPlayItem(activeHero),
              },
              [svgIcon("play", 16), "Watch Now"]
            ),
            el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary",
                onClick: () => onOpenDetails(activeHero),
              },
              ["More Details"]
            ),
          ]),
        ]),
        featuredList.length > 1
          ? el(
              "div",
              { className: "hero-dots" },
              featuredList.map((_, idx) =>
                el("button", {
                  type: "button",
                  className: `hero-dot${idx === heroIndex % featuredList.length ? " active" : ""}`,
                  "aria-label": `Show featured item ${idx + 1}`,
                  onClick: () => onSelectHeroIndex(idx),
                })
              )
            )
          : null,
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
        { badgeText: "Resume on PC" }
      )
    );
  }

  const sections = [
    buildHorizontalShelf(
      "Recommended for You",
      shelves?.recommended,
      (item) => createPosterCard(item, { onOpenDetails }),
      { badgeText: "Top Rated" }
    ),
    buildHorizontalShelf(
      "Recently Added",
      shelves?.recentlyAdded,
      (item) => createPosterCard(item, { onOpenDetails })
    ),
    buildHorizontalShelf(
      "Live TV Preview",
      shelves?.liveTvPreview,
      (ch) => createLiveChannelCard(ch, { onPlayLive }),
      { badgeText: "Azam & Tanzania Live", onSeeAll: () => onNavigate("live_tv") }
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
      (item) => createPosterCard(item, { onOpenDetails }),
      { onSeeAll: () => onNavigate("short_tv") }
    ),
    buildHorizontalShelf(
      "Midnight",
      shelves?.midnight,
      (item) => createPosterCard(item, { onOpenDetails }),
      { badgeText: "18+ • Private", onSeeAll: () => onNavigate("midnight") }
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
  onSelectGenre,
  onOpenDetails,
  isMidnight = false,
}) {
  const wrapper = el("div");
  const genres = [
    "All",
    ...Array.from(
      new Set(
        (items || [])
          .map((i) => String(i.genre || "").trim())
          .filter(Boolean)
      )
    ).slice(0, 12),
  ];

  const filtered =
    !selectedGenre || selectedGenre === "All"
      ? items || []
      : (items || []).filter(
          (i) => String(i.genre || "").toLowerCase() === selectedGenre.toLowerCase()
        );

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: title }),
        el("p", { className: "page-subtitle", text: subtitle }),
      ]),
      el("span", { className: "badge muted", text: `${filtered.length} titles` }),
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

  if (genres.length > 2) {
    wrapper.appendChild(
      el(
        "div",
        { className: "chip-bar" },
        genres.map((g) =>
          el("button", {
            type: "button",
            className: `chip${(selectedGenre || "All") === g ? " active" : ""}`,
            text: g,
            onClick: () => onSelectGenre(g),
          })
        )
      )
    );
  }

  if (filtered.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: `No ${title} titles available right now` }),
        el("p", { text: "Check your connection or try another category filter." }),
      ])
    );
  } else {
    wrapper.appendChild(
      el(
        "div",
        { className: "poster-grid" },
        filtered.map((item) => createPosterCard(item, { onOpenDetails }))
      )
    );
  }

  return wrapper;
}

export function renderLiveTvPage({ channels, selectedCategory, onSelectCategory, onPlayLive }) {
  const wrapper = el("div");
  const categories = [
    "All",
    ...Array.from(new Set((channels || []).map((c) => c.category || "Entertainment"))),
  ];
  const filtered =
    !selectedCategory || selectedCategory === "All"
      ? channels || []
      : (channels || []).filter((c) => c.category === selectedCategory);

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Live TV" }),
        el("p", {
          className: "page-subtitle",
          text: "Real-time Tanzania & East African sports, cinema, and news channels with MPEG-DASH ClearKey & HLS playback.",
        }),
      ]),
      el("span", { className: "badge live", text: `${filtered.length} LIVE CHANNELS` }),
    ])
  );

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
      el("div", { className: "state-card", text: "No live channels available in this category." })
    );
  } else {
    wrapper.appendChild(
      el(
        "div",
        { className: "live-grid" },
        filtered.map((ch) => createLiveChannelCard(ch, { onPlayLive }))
      )
    );
  }
  return wrapper;
}

/**
 * Content Details Modal (opened before playback): shows poster, metadata, language sources,
 * Seasons & Episodes for Series/Short TV, Favorite toggle, and Download when permitted.
 */
export function renderContentDetailsModal({
  item,
  isFavorite,
  episodeProgress,
  onPlay,
  onPlayEpisode,
  onDownload,
  onToggleFavorite,
  onClose,
}) {
  const backdropSrc = safeImageUrl(item.backdropUrl || item.posterUrl);
  const posterSrc = safeImageUrl(item.posterUrl);
  let selectedSeasonIdx = 0;

  const seasons =
    Array.isArray(item.seasons) && item.seasons.length > 0
      ? item.seasons
      : Array.isArray(item.episodes) && item.episodes.length > 0
      ? [{ seasonNumber: 1, title: "Season 1", episodes: item.episodes }]
      : [];

  const episodesContainer = el("div");

  function renderSeasonEpisodes() {
    while (episodesContainer.firstChild) episodesContainer.removeChild(episodesContainer.firstChild);
    const activeSeason = seasons[selectedSeasonIdx];
    if (!activeSeason) return;

    if (seasons.length > 1) {
      episodesContainer.appendChild(
        el(
          "div",
          { className: "chip-bar", style: "margin-top:16px;margin-bottom:10px;" },
          seasons.map((s, idx) =>
            el("button", {
              type: "button",
              className: `chip${idx === selectedSeasonIdx ? " active" : ""}`,
              text: s.title || `Season ${s.seasonNumber}`,
              onClick: () => {
                selectedSeasonIdx = idx;
                renderSeasonEpisodes();
              },
            })
          )
        )
      );
    }

    episodesContainer.appendChild(
      el(
        "div",
        { className: "episode-grid" },
        (activeSeason.episodes || []).map((ep) => {
          const epProg = episodeProgress?.[ep.id];
          return el("div", { className: "episode-btn" }, [
            el("div", {
              style: "font-weight:700;font-size:13px;margin-bottom:4px;",
              text: ep.title || `Episode ${ep.episodeNumber}`,
            }),
            el("div", {
              style: "font-size:11px;color:var(--text-muted);margin-bottom:8px;",
              text: epProg?.completed
                ? "Watched"
                : epProg?.progressPercent
                ? `${epProg.progressPercent}% watched`
                : ep.language || "Play HD",
            }),
            el("div", { style: "display:flex;gap:6px;" }, [
              el("button", {
                type: "button",
                className: "btn btn-primary btn-sm",
                style: "flex:1;",
                text: "Play",
                onClick: () => onPlayEpisode(item, ep),
              }),
              item.downloadEnabled && !item.isAdult
                ? el(
                    "button",
                    {
                      type: "button",
                      className: "btn btn-secondary btn-sm",
                      title: "Download episode",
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

  renderSeasonEpisodes();

  return el(
    "div",
    {
      className: "modal-backdrop",
      onClick: (e) => {
        if (e.target === e.currentTarget) onClose();
      },
    },
    [
      el("div", { className: "modal-card wide" }, [
        el("div", { className: "modal-header" }, [
          el("h2", { className: "modal-title", text: item.title }),
          el(
            "button",
            {
              type: "button",
              className: "header-icon-btn",
              "aria-label": "Close details",
              onClick: onClose,
            },
            [svgIcon("close", 18)]
          ),
        ]),
        el("div", { style: "display:flex;gap:22px;flex-wrap:wrap;margin-bottom:16px;" }, [
          posterSrc || backdropSrc
            ? el("img", {
                src: posterSrc || backdropSrc,
                alt: item.title,
                style: "width:170px;height:250px;object-fit:cover;border-radius:12px;border:1px solid var(--border-subtle);",
              })
            : null,
          el("div", { style: "flex:1;min-width:260px;" }, [
            el("div", { className: "hero-badges" }, [
              item.narrated ? el("span", { className: "badge pink", text: "SWAHILI" }) : null,
              item.isAdult ? el("span", { className: "badge live", text: "MIDNIGHT 18+" }) : null,
              el("span", { className: "badge muted", text: item.genre || "Entertainment" }),
              item.releaseYear
                ? el("span", { className: "badge muted", text: item.releaseYear })
                : null,
              item.rating ? el("span", { className: "badge muted", text: `★ ${item.rating}` }) : null,
            ]),
            el("p", {
              style: "color:var(--text-secondary);font-size:14px;line-height:1.6;margin:12px 0 18px;",
              text: item.synopsis || "Watch now on NeliPlay for Windows.",
            }),
            item.playbackSources?.length > 1
              ? el("div", {
                  style: "font-size:12.5px;color:var(--text-muted);margin-bottom:14px;",
                  text: `Available Audio / Sources: ${item.playbackSources
                    .map((s) => s.label)
                    .join(" • ")}`,
                })
              : null,
            el("div", { style: "display:flex;gap:10px;flex-wrap:wrap;" }, [
              el(
                "button",
                {
                  type: "button",
                  className: "btn btn-primary",
                  onClick: () =>
                    seasons[0]?.episodes?.[0]
                      ? onPlayEpisode(item, seasons[0].episodes[0])
                      : onPlay(item),
                },
                [svgIcon("play", 16), seasons.length > 0 ? "Play Episode 1" : "Play Now"]
              ),
              item.downloadEnabled && !item.isAdult && !seasons.length
                ? el(
                    "button",
                    {
                      type: "button",
                      className: "btn btn-secondary",
                      onClick: () => onDownload(item),
                    },
                    [svgIcon("download", 16), "Download"]
                  )
                : null,
              el(
                "button",
                {
                  type: "button",
                  className: "btn btn-secondary",
                  onClick: () => onToggleFavorite(item),
                },
                [svgIcon("heart", 16), isFavorite ? "Saved in Library" : "Save to Library"]
              ),
            ]),
          ]),
        ]),
        seasons.length > 0
          ? el("div", { style: "margin-top:12px;border-top:1px solid var(--border-subtle);padding-top:14px;" }, [
              el("h3", { style: "margin:0 0 8px;font-size:16px;", text: "Seasons & Episodes" }),
              episodesContainer,
            ])
          : null,
      ]),
    ]
  );
}
