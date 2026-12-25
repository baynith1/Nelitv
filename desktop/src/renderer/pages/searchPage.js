import { el, svgIcon } from "../utils/dom.js";
import { createPosterCard, createLiveChannelCard } from "./homeAndCatalog.js";

const SEARCH_FILTERS = [
  { id: "all", label: "All" },
  { id: "movies", label: "Movies" },
  { id: "series", label: "Series" },
  { id: "short_tv", label: "Short TV" },
  { id: "live_tv", label: "Live TV" },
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
  "Spider-Man",
  "Swahili",
  "Action",
  "Drama",
  "Azam",
  "2026",
  "Comedy",
  "Short Drama",
];

/**
 * Keyboard-first Desktop Search Page (NO on-screen TV keyboard):
 * - Direct typing in search input with instant debounce & Enter support
 * - Category, Genre, Release Year, and Sort filters
 * - Live suggestions, trending quick-search pills, & recent searches
 */
export function renderSearchPage({
  query,
  filter,
  genre = "All",
  year = "all",
  sortBy = "relevance",
  availableGenres = ["All"],
  results,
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
}) {
  const wrapper = el("div");

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Search" }),
        el("p", {
          className: "page-subtitle",
          text: "Search Swahili movies, series, Short TV, and live channels with genre, year, and rating filters.",
        }),
      ]),
    ])
  );

  const inputEl = el("input", {
    type: "search",
    className: "search-input",
    placeholder: "Search movies, series, Short TV, or Live TV channels...",
    value: query || "",
    autocomplete: "off",
    "aria-label": "Search NeliPlay catalog",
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

  // Secondary Refinement Controls (Genre, Year, Sort) when searching non-live results
  if (query && filter !== "live_tv") {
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
        el("h3", { text: "Start typing to search" }),
        el("p", {
          text: "Search across Swahili narrated movies, multi-season series, Short TV dramas, and Tanzania Live TV channels.",
        }),
      ])
    );
    return wrapper;
  }

  if (isSearching) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("h3", { text: `Searching for "${query}"...` }),
        el("p", { text: "Checking local catalog, Swahili library, and remote NeliPlay index." }),
      ])
    );
    return wrapper;
  }

  if (!results || results.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: `No matches found for "${query}"` }),
        el("p", {
          text: "Try a shorter partial word, reset your genre/year filters, or switch to the All filter.",
        }),
      ])
    );
    return wrapper;
  }

  const liveResults = results.filter((r) => r.isLive);
  const mediaResults = results.filter((r) => !r.isLive);

  wrapper.appendChild(
    el("div", { style: "margin-bottom:14px;display:flex;align-items:center;gap:10px;" }, [
      el("span", { className: "badge pink", text: `${results.length} results` }),
      el("span", { style: "font-size:13px;color:var(--text-muted);", text: `Showing matches for "${query}"` }),
    ])
  );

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
