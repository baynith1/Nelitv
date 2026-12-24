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
          text: "Instant desktop search across Swahili movies, series, Short TV dramas, and live channels.",
        }),
      ]),
    ])
  );

  const input = el("input", {
    type: "text",
    className: "search-input",
    placeholder: "Search movies, series, Short TV, or Live TV channels (e.g. Spider-Man, Squid Game, Azam)...",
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

  const searchHero = el("div", { className: "search-hero-shell" }, [
    el("div", { className: "search-bar-wrap" }, [
      svgIcon("search", 20),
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
    ]),
    el(
      "div",
      { className: "chip-bar", style: "margin-bottom:8px;" },
      SEARCH_FILTERS.map((f) =>
        el("button", {
          type: "button",
          className: `chip${(filter || "all") === f.id ? " active" : ""}`,
          text: f.label,
          onClick: () => onSelectFilter(f.id),
        })
      )
    ),
    query && suggestions && suggestions.length > 0
      ? el("div", { className: "suggestions-row" }, [
          el("span", { className: "suggestions-label", text: "Suggestions:" }),
          ...suggestions.map((s) =>
            el("button", {
              type: "button",
              className: "chip",
              text: s,
              onClick: () => onSelectHistory(s),
            })
          ),
        ])
      : null,
  ]);
  wrapper.appendChild(searchHero);

  queueMicrotask(() => {
    if (!document.querySelector(".modal-backdrop") && document.activeElement !== input) {
      input.focus();
      input.setSelectionRange(input.value.length, input.value.length);
    }
  });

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
          el("h3", { text: "Discover NeliPlay on Windows" }),
          el("p", {
            text: "Type any title, partial word, actor, genre, or channel name — press Enter or click a suggestion chip to jump straight to results.",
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
        el("h3", { text: `Searching for "${query}"` }),
        el("p", { text: "Checking Swahili catalog, NeliPlay cloud index, and Live TV..." }),
      ])
    );
    return wrapper;
  }

  if (!results || results.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: `No matches found for "${query}"` }),
        el("p", {
          text: "Try clicking one of the suggestions above, using a shorter keyword, or switching to the All filter.",
        }),
      ])
    );
    return wrapper;
  }

  wrapper.appendChild(
    el("div", { className: "search-status-row" }, [
      el("span", {
        text: `${results.length} result${results.length === 1 ? "" : "s"} for "${query}"${
          isSearching ? " • refreshing live sources..." : ""
        }`,
      }),
    ])
  );

  const liveResults = results.filter((r) => r.isLive || r.type === "live_tv");
  const vodResults = results.filter((r) => !(r.isLive || r.type === "live_tv"));

  if (liveResults.length > 0) {
    wrapper.appendChild(
      el("section", { className: "shelf-section" }, [
        el("h2", { className: "shelf-title", style: "margin-bottom:14px;", text: "Live Channels" }),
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
