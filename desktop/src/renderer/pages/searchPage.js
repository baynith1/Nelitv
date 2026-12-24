import { el, svgIcon } from "../utils/dom.js";
import { createPosterCard, createLiveChannelCard } from "./homeAndCatalog.js";

const SEARCH_FILTERS = [
  { id: "all", label: "All" },
  { id: "movies", label: "Movies" },
  { id: "series", label: "Series" },
  { id: "short_tv", label: "Short TV" },
  { id: "live_tv", label: "Live TV" },
];

export function renderSearchPage({
  query,
  filter,
  results,
  suggestions,
  history,
  isSearching,
  onQueryChange,
  onSubmitSearch,
  onClearSearch,
  onSelectFilter,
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
          text: "Type with your keyboard to find Swahili movies, series, Short TV, and live channels.",
        }),
      ]),
    ])
  );

  // Desktop physical keyboard search bar (no TV on-screen keyboard)
  const input = el("input", {
    type: "text",
    className: "search-input",
    placeholder: "Search movies, series, genres, or Live TV channels...",
    value: query || "",
    autocomplete: "off",
    spellcheck: "false",
    "aria-label": "Search NeliPlay catalog",
    onInput: (e) => onQueryChange(e.target.value),
    onKeydown: (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        onSubmitSearch(input.value);
      } else if (e.key === "Escape" && input.value) {
        e.preventDefault();
        onClearSearch();
      }
    },
  });

  const searchForm = el("div", { className: "search-bar-wrap" }, [
    svgIcon("search", 19),
    input,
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
      onClick: () => onSubmitSearch(input.value),
    }),
  ]);
  wrapper.appendChild(searchForm);

  // Focus input when entering Search page cleanly
  queueMicrotask(() => {
    if (document.activeElement !== input) {
      input.focus();
      input.setSelectionRange(input.value.length, input.value.length);
    }
  });

  // Content type filters
  wrapper.appendChild(
    el(
      "div",
      { className: "chip-bar" },
      SEARCH_FILTERS.map((f) =>
        el("button", {
          type: "button",
          className: `chip${(filter || "all") === f.id ? " active" : ""}`,
          text: f.label,
          onClick: () => onSelectFilter(f.id),
        })
      )
    )
  );

  // Live suggestions while typing
  if (query && suggestions && suggestions.length > 0) {
    wrapper.appendChild(
      el("div", { className: "suggestions-row" }, [
        el("span", {
          style: "font-size:12px;color:var(--text-muted);font-weight:700;",
          text: "Suggestions:",
        }),
        ...suggestions.map((s) =>
          el("button", {
            type: "button",
            className: "chip",
            text: s,
            onClick: () => onSelectHistory(s),
          })
        ),
      ])
    );
  }

  // Empty query -> show persistent Search History
  if (!String(query || "").trim()) {
    if (history && history.length > 0) {
      wrapper.appendChild(
        el("section", { className: "shelf-section" }, [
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
            history.map((term) =>
              el("button", {
                type: "button",
                className: "chip",
                text: term,
                onClick: () => onSelectHistory(term),
              })
            )
          ),
        ])
      );
    } else {
      wrapper.appendChild(
        el("div", { className: "state-card" }, [
          el("h3", { text: "Search NeliPlay" }),
          el("p", {
            text: "Start typing any title, partial word, or channel name (e.g. Spider, Squid, Azam Sports).",
          }),
        ])
      );
    }
    return wrapper;
  }

  if (isSearching && (!results || results.length === 0)) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("div", { text: `Searching NeliPlay for "${query}"...` }),
      ])
    );
    return wrapper;
  }

  if (!results || results.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: `No matches found for "${query}"` }),
        el("p", {
          text: "Try a shorter partial word, check spelling, or switch to the All filter.",
        }),
      ])
    );
    return wrapper;
  }

  wrapper.appendChild(
    el("div", {
      style: "font-size:13px;color:var(--text-muted);margin-bottom:14px;",
      text: `${results.length} result${results.length === 1 ? "" : "s"} for "${query}"${
        isSearching ? " (updating live catalog...)" : ""
      }`,
    })
  );

  const liveResults = results.filter((r) => r.isLive || r.type === "live_tv");
  const vodResults = results.filter((r) => !(r.isLive || r.type === "live_tv"));

  if (liveResults.length > 0) {
    wrapper.appendChild(
      el("section", { className: "shelf-section" }, [
        el("h2", { className: "shelf-title", style: "margin-bottom:12px;", text: "Live Channels" }),
        el(
          "div",
          { className: "live-grid" },
          liveResults.map((ch) => createLiveChannelCard(ch, { onPlayLive }))
        ),
      ])
    );
  }

  if (vodResults.length > 0) {
    wrapper.appendChild(
      el("section", { className: "shelf-section" }, [
        el(
          "div",
          { className: "poster-grid" },
          vodResults.map((item) => createPosterCard(item, { onOpenDetails }))
        ),
      ])
    );
  }

  return wrapper;
}
