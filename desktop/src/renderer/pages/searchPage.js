import { el, safeImageUrl, svgIcon } from "../utils/dom.js";
import { createPosterCard, createLiveChannelCard } from "./homeAndCatalog.js";
import { createFootballMatchCard } from "./footballPage.js";

const SEARCH_FILTERS = [
  { id: "all", label: "All" },
  { id: "movies", label: "Movies" },
  { id: "series", label: "Series" },
  { id: "short_tv", label: "Short TV" },
  { id: "midnight", label: "Midnight 18+" },
  { id: "live_tv", label: "Live TV" },
  { id: "football", label: "Teams, Matches & Players" },
];

const YEAR_OPTIONS = [
  { id: "all", label: "Any Year" },
  { id: "2026", label: "2026" },
  { id: "2025", label: "2025" },
  { id: "2024", label: "2024" },
  { id: "older", label: "2023 & Older" },
];

const SORT_OPTIONS = [
  { id: "relevance", label: "Best Match" },
  { id: "rating", label: "Top Rated" },
  { id: "newest", label: "Newest" },
];

const TRENDING_QUICK_SEARCHES = [
  "Arsenal",
  "Real Madrid",
  "Haaland",
  "Spider-Man",
  "Action",
  "Drama",
  "Azam",
  "Short Drama",
];

/**
 * Keyboard-first Universal Desktop Search Page:
 * Searches Movies, Series, Short TV, Midnight 18+ (Adult/Mature Drama),
 * Live TV channels, and Football Teams, Matches (Live & Ended), and Players.
 */
export function renderSearchPage({
  query,
  filter,
  genre = "All",
  year = "all",
  sortBy = "relevance",
  availableGenres = ["All"],
  results,
  footballResults = { matches: [], teams: [], players: [] },
  suggestions,
  history,
  isSearching,
  onQueryChange,
  onSubmitSearch,
  onClearSearch,
  onSelectFilter,
  onSelectGenre,
  onSelectYear,
  onSelectSort,
  onSelectHistory,
  onClearHistory,
  onOpenDetails,
  onPlayLive,
  onOpenMatchAnalytics,
}) {
  const wrapper = el("div");

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Search" }),
        el("p", {
          className: "page-subtitle",
          text: "Search movies, series, Short TV, Midnight 18+ dramas, Live TV channels, football teams, matches, and players.",
        }),
      ]),
    ])
  );

  const inputEl = el("input", {
    type: "search",
    className: "search-input",
    placeholder: "Search movies, teams, matches, players, Midnight 18+, or Live TV...",
    value: query || "",
    autocomplete: "off",
    "aria-label": "Search NeliPlay catalog, teams, matches, and players",
  });

  inputEl.addEventListener("input", (e) => {
    if (onQueryChange) onQueryChange(e.target.value);
  });

  inputEl.addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      if (onSubmitSearch) onSubmitSearch(inputEl.value);
    } else if (e.key === "Escape") {
      if (onClearSearch) onClearSearch();
    }
  });

  wrapper.appendChild(
    el("div", { className: "search-bar-wrap" }, [
      svgIcon("search", 19),
      inputEl,
      query
        ? el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Clear",
            onClick: onClearSearch,
          })
        : null,
      el("button", {
        type: "button",
        className: "btn btn-primary btn-sm",
        text: "Search",
        onClick: () => onSubmitSearch && onSubmitSearch(inputEl.value),
      }),
    ])
  );

  // Category Filters
  wrapper.appendChild(
    el(
      "div",
      { className: "chip-bar" },
      SEARCH_FILTERS.map((f) =>
        el("button", {
          type: "button",
          className: `chip${(filter || "all") === f.id ? " active" : ""}`,
          text: f.label,
          onClick: () => onSelectFilter && onSelectFilter(f.id),
        })
      )
    )
  );

  // Secondary Refinement Controls (Genre, Year, Sort) when searching VOD results
  if (query && filter !== "live_tv" && filter !== "football") {
    const genreList =
      Array.isArray(availableGenres) && availableGenres.length > 0 ? availableGenres : ["All"];
    const genreSelect = el(
      "select",
      {
        className: "search-filter-select",
        "aria-label": "Filter by genre",
        onChange: (e) => onSelectGenre && onSelectGenre(e.target.value),
      },
      genreList.map((g) => {
        const opt = el("option", { value: g, text: g === "All" ? "All Genres" : g });
        if (g === genre) opt.selected = true;
        return opt;
      })
    );

    const yearSelect = el(
      "select",
      {
        className: "search-filter-select",
        "aria-label": "Filter by release year",
        onChange: (e) => onSelectYear && onSelectYear(e.target.value),
      },
      YEAR_OPTIONS.map((yOpt) => {
        const opt = el("option", { value: yOpt.id, text: yOpt.label });
        if (yOpt.id === year) opt.selected = true;
        return opt;
      })
    );

    const sortSelect = el(
      "select",
      {
        className: "search-filter-select",
        "aria-label": "Sort search results",
        onChange: (e) => onSelectSort && onSelectSort(e.target.value),
      },
      SORT_OPTIONS.map((sOpt) => {
        const opt = el("option", { value: sOpt.id, text: `Sort: ${sOpt.label}` });
        if (sOpt.id === sortBy) opt.selected = true;
        return opt;
      })
    );

    const hasActiveRefinement = genre !== "All" || year !== "all" || sortBy !== "relevance";

    wrapper.appendChild(
      el("div", { className: "search-secondary-filters" }, [
        genreSelect,
        yearSelect,
        sortSelect,
        hasActiveRefinement
          ? el("button", {
              type: "button",
              className: "btn btn-secondary btn-sm",
              text: "Reset Filters",
              onClick: () => {
                if (onSelectGenre) onSelectGenre("All");
                if (onSelectYear) onSelectYear("all");
                if (onSelectSort) onSelectSort("relevance");
              },
            })
          : null,
      ])
    );
  }

  // Live Suggestions
  if (query && Array.isArray(suggestions) && suggestions.length > 0) {
    wrapper.appendChild(
      el("div", { className: "chip-bar", style: "margin-top:-6px;" }, [
        el("span", {
          style: "font-size:12px;color:var(--text-muted);margin-right:4px;",
          text: "Suggestions:",
        }),
        ...suggestions.slice(0, 6).map((s) =>
          el("button", {
            type: "button",
            className: "chip",
            style: "height:28px;font-size:12px;",
            text: s,
            onClick: () => onSubmitSearch && onSubmitSearch(s),
          })
        ),
      ])
    );
  }

  // Idle state: Recent Searches + Trending Quick Searches
  if (!query) {
    if (Array.isArray(history) && history.length > 0) {
      wrapper.appendChild(
        el("div", { style: "margin-bottom:22px;" }, [
          el("div", { className: "shelf-header" }, [
            el("h2", { className: "shelf-title", text: "Recent Searches" }),
            el("button", {
              type: "button",
              className: "btn btn-secondary btn-sm",
              text: "Clear History",
              onClick: onClearHistory,
            }),
          ]),
          el(
            "div",
            { className: "chip-bar" },
            history.map((q) =>
              el("button", {
                type: "button",
                className: "chip",
                text: q,
                onClick: () => (onSelectHistory ? onSelectHistory(q) : onSubmitSearch(q)),
              })
            )
          ),
        ])
      );
    }

    wrapper.appendChild(
      el("div", { style: "margin-bottom:22px;" }, [
        el("div", { className: "shelf-header" }, [
          el("h2", { className: "shelf-title", text: "Trending Quick Searches" }),
          el("span", { className: "badge muted", text: "Popular on NeliPlay" }),
        ]),
        el(
          "div",
          { className: "chip-bar" },
          TRENDING_QUICK_SEARCHES.map((term) =>
            el("button", {
              type: "button",
              className: "chip",
              text: term,
              onClick: () => onSubmitSearch && onSubmitSearch(term),
            })
          )
        ),
      ])
    );

    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: "Universal Search Ready" }),
        el("p", {
          text: "Find movies, multi-season series, Short TV, Midnight 18+ dramas, Live TV channels, football teams, live or ended matches, and players.",
        }),
      ])
    );
    return wrapper;
  }

  const fbMatches = filter === "all" || filter === "football" ? footballResults?.matches || [] : [];
  const fbTeams = filter === "all" || filter === "football" ? footballResults?.teams || [] : [];
  const fbPlayers = filter === "all" || filter === "football" ? footballResults?.players || [] : [];
  const catalogList = filter === "football" ? [] : results || [];
  const totalCount = catalogList.length + fbMatches.length + fbTeams.length + fbPlayers.length;

  if (isSearching && totalCount === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("h3", { text: `Searching for "${query}"...` }),
        el("p", { text: "Checking Movies, Series, Midnight 18+, Live TV, and Live Football feeds..." }),
      ])
    );
    return wrapper;
  }

  if (totalCount === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: `No matches found for "${query}"` }),
        el("p", {
          text: "Try another movie title, team name, player name, or reset your filters.",
        }),
      ])
    );
    return wrapper;
  }

  const liveResults = catalogList.filter((r) => r.isLive);
  const mediaResults = catalogList.filter((r) => !r.isLive);

  wrapper.appendChild(
    el("div", { style: "margin-bottom:16px;display:flex;align-items:center;gap:10px;flex-wrap:wrap;" }, [
      el("span", { className: "badge pink", text: `${totalCount} results` }),
      el("span", { style: "font-size:13px;color:var(--text-muted);", text: `Showing matches for "${query}"` }),
    ])
  );

  // Football Matches (Live, Upcoming & Ended — tappable for Analytics)
  if (fbMatches.length > 0) {
    wrapper.appendChild(
      el("div", { style: "margin-bottom:24px;" }, [
        el("h2", { className: "shelf-title", style: "margin-bottom:12px;", text: "Football Matches" }),
        el(
          "div",
          { className: "fb-match-grid" },
          fbMatches.map((m) => createFootballMatchCard(m, { onOpenMatchAnalytics }))
        ),
      ])
    );
  }

  // Football Teams & Players
  if (fbTeams.length > 0 || fbPlayers.length > 0) {
    const entityCards = [
      ...fbTeams.map((t) => {
        const logo = safeImageUrl(t.logoUrl);
        return el(
          "button",
          {
            type: "button",
            className: "fb-entity-card",
            onClick: () => onSubmitSearch && onSubmitSearch(t.name),
          },
          [
            logo
              ? el("img", { src: logo, alt: t.name, className: "fb-entity-avatar" })
              : el("div", { className: "fb-entity-avatar-fallback", text: (t.abbreviation || t.name || "FC").slice(0, 3) }),
            el("div", { className: "fb-entity-copy" }, [
              el("div", { className: "fb-entity-name", text: t.name }),
              el("div", { className: "fb-entity-sub", text: `Team • ${t.league || "Football"}` }),
            ]),
          ]
        );
      }),
      ...fbPlayers.map((p) => {
        const photo = safeImageUrl(p.imageUrl);
        return el(
          "button",
          {
            type: "button",
            className: "fb-entity-card",
            onClick: () => onSubmitSearch && onSubmitSearch(p.team || p.name),
          },
          [
            photo
              ? el("img", { src: photo, alt: p.name, className: "fb-entity-avatar round" })
              : el("div", { className: "fb-entity-avatar-fallback round", text: (p.name || "PL").slice(0, 2).toUpperCase() }),
            el("div", { className: "fb-entity-copy" }, [
              el("div", { className: "fb-entity-name", text: p.name }),
              el("div", {
                className: "fb-entity-sub",
                text: ["Player", p.position, p.team].filter(Boolean).join(" • "),
              }),
            ]),
          ]
        );
      }),
    ];

    wrapper.appendChild(
      el("div", { style: "margin-bottom:24px;" }, [
        el("h2", { className: "shelf-title", style: "margin-bottom:12px;", text: "Teams & Players" }),
        el("div", { className: "fb-entity-grid" }, entityCards),
      ])
    );
  }

  if (liveResults.length > 0) {
    wrapper.appendChild(
      el("div", { style: "margin-bottom:24px;" }, [
        el("h2", { className: "shelf-title", style: "margin-bottom:12px;", text: "Live TV Channels" }),
        el(
          "div",
          { className: "live-grid" },
          liveResults.map((ch) => createLiveChannelCard(ch, { onPlayLive }))
        ),
      ])
    );
  }

  if (mediaResults.length > 0) {
    wrapper.appendChild(
      el(
        "div",
        { className: "poster-grid" },
        mediaResults.map((item) => createPosterCard(item, { onOpenDetails }))
      )
    );
  }

  return wrapper;
}
