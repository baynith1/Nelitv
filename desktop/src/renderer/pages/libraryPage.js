import { el, formatBytes, safeImageUrl, svgIcon } from "../utils/dom.js";
import { createPosterCard } from "./homeAndCatalog.js";

const LIBRARY_TABS = [
  { id: "downloads", label: "Downloads" },
  { id: "favorites", label: "Favorites" },
  { id: "saved", label: "Saved" },
  { id: "watched", label: "Watched" },
  { id: "history", label: "Watch History" },
];

function createRemovableLibraryCard(item, { onOpenDetails, onRemove, removeLabel }) {
  return el("div", { className: "library-card-wrap" }, [
    createPosterCard(item, { onOpenDetails }),
    el(
      "button",
      {
        type: "button",
        className: "library-remove-btn",
        title: removeLabel,
        "aria-label": `${removeLabel} ${item.title || ""}`.trim(),
        onClick: (e) => {
          e.stopPropagation();
          if (onRemove) onRemove(item.id);
        },
      },
      [svgIcon("close", 13), el("span", { text: "Remove" })]
    ),
  ]);
}

function createBrandedEmptyState({ icon, title, subtitle, primaryAction, secondaryAction }) {
  const actions = [];
  if (primaryAction) {
    actions.push(
      el(
        "button",
        {
          type: "button",
          className: "btn btn-primary btn-sm",
          onClick: primaryAction.onClick,
        },
        [primaryAction.icon ? svgIcon(primaryAction.icon, 15) : null, primaryAction.label]
      )
    );
  }
  if (secondaryAction) {
    actions.push(
      el(
        "button",
        {
          type: "button",
          className: "btn btn-secondary btn-sm",
          onClick: secondaryAction.onClick,
        },
        [secondaryAction.icon ? svgIcon(secondaryAction.icon, 15) : null, secondaryAction.label]
      )
    );
  }
  return el("div", { className: "state-card empty-state-rich" }, [
    el("div", { className: "empty-state-medallion" }, [svgIcon(icon || "library", 30)]),
    el("h3", { className: "empty-state-title", text: title }),
    el("p", { className: "empty-state-sub", text: subtitle }),
    actions.length > 0 ? el("div", { className: "empty-state-actions" }, actions) : null,
  ]);
}

export function renderLibraryPage({
  activeTab,
  library,
  downloads,
  downloadFolder,
  isOffline = false,
  onRetryConnection,
  onSelectTab,
  onNavigate,
  onChooseDownloadFolder,
  onPauseDownload,
  onResumeDownload,
  onRetryDownload,
  onCancelDownload,
  onRemoveDownload,
  onPauseAllDownloads,
  onResumeAllDownloads,
  onRetryAllDownloads,
  onClearCompletedDownloads,
  onPlayLocalDownload,
  onOpenDetails,
  onPlayItem,
  onRemoveFavorite,
  onRemoveSaved,
  onClearHistory,
}) {
  const wrapper = el("div");

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Library" }),
        el("p", {
          className: "page-subtitle",
          text: "Your in-app Offline Downloads, Favorites, Saved titles, Watched history, and Watch History.",
        }),
      ]),
    ])
  );

  if (isOffline) {
    wrapper.appendChild(
      el("div", { className: "offline-banner" }, [
        el("div", { className: "offline-banner-copy" }, [
          el("span", { className: "offline-dot large" }),
          el("div", {}, [
            el("div", { className: "offline-banner-title", text: "Offline Mode — Playing from Private In-App Storage" }),
            el("div", {
              className: "offline-banner-sub",
              text: "Your downloaded movies and episodes are ready to play inside NeliPlay without an internet connection.",
            }),
          ]),
        ]),
        el(
          "button",
          {
            type: "button",
            className: "btn btn-primary btn-sm",
            onClick: () => (onRetryConnection ? onRetryConnection() : null),
          },
          [svgIcon("refresh", 14), "Retry Connection"]
        ),
      ])
    );
  }

  // Internal tabs (Downloads, Favorites, Saved, Watched, Watch History)
  wrapper.appendChild(
    el(
      "div",
      { className: "chip-bar" },
      LIBRARY_TABS.map((t) => {
        const count =
          t.id === "downloads"
            ? (downloads || []).length
            : t.id === "favorites"
            ? (library?.favorites || []).length
            : t.id === "saved"
            ? (library?.saved || []).length
            : t.id === "watched"
            ? (library?.watched || []).length
            : (library?.watchHistory || []).length;
        return el("button", {
          type: "button",
          className: `chip${(activeTab || "downloads") === t.id ? " active" : ""}`,
          text: `${t.label} (${count})`,
          onClick: () => onSelectTab(t.id),
        });
      })
    )
  );

  const tab = activeTab || "downloads";

  if (tab === "downloads") {
    wrapper.appendChild(
      el("div", { className: "folder-banner" }, [
        el("div", { style: "display:flex;align-items:center;gap:12px;min-width:0;" }, [
          svgIcon("folder", 20),
          el("div", { style: "min-width:0;" }, [
            el("div", {
              style: "font-size:11px;font-weight:800;letter-spacing:0.06em;color:var(--text-muted);margin-bottom:3px;",
              text: "PRIVATE IN-APP OFFLINE STORAGE (PLAYS DIRECTLY INSIDE NELIPLAY)",
            }),
            el("div", { className: "folder-path", text: downloadFolder || "App Private Storage / offline_media" }),
          ]),
        ]),
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          text: "Change Storage Folder",
          onClick: onChooseDownloadFolder,
        }),
      ])
    );

    if (!downloads || downloads.length === 0) {
      wrapper.appendChild(
        createBrandedEmptyState({
          icon: "download",
          title: "No Offline Downloads Yet",
          subtitle:
            "Save movies and episodes privately inside NeliPlay so you can watch them smoothly even when you have no internet connection.",
          primaryAction: onNavigate
            ? { label: "Explore Movies", icon: "movies", onClick: () => onNavigate("movies") }
            : null,
          secondaryAction: onNavigate
            ? { label: "Browse Series", icon: "series", onClick: () => onNavigate("series") }
            : null,
        })
      );
      return wrapper;
    }

    const activeCount = downloads.filter((d) => d.status === "downloading" || d.status === "queued").length;
    const pausedCount = downloads.filter((d) => d.status === "paused").length;
    const failedCount = downloads.filter(
      (d) => d.status === "failed" || d.status === "cancelled" || d.status === "missing"
    ).length;
    const completedCount = downloads.filter((d) => d.status === "completed").length;
    const totalBytes = downloads.reduce((sum, d) => sum + Number(d.bytesDownloaded || 0), 0);

    wrapper.appendChild(
      el("div", { className: "download-queue-bar" }, [
        el("div", { className: "download-queue-stats" }, [
          activeCount > 0 ? el("span", { className: "badge pink", text: `${activeCount} Active` }) : null,
          el("span", { className: "badge cyan", text: `${completedCount} Ready Offline` }),
          pausedCount > 0 ? el("span", { className: "badge gold", text: `${pausedCount} Paused` }) : null,
          failedCount > 0 ? el("span", { className: "badge live", text: `${failedCount} Failed` }) : null,
          el("span", {
            style: "font-size:12.5px;color:var(--text-muted);margin-left:4px;",
            text: `Offline storage: ${formatBytes(totalBytes)}`,
          }),
        ]),
        el("div", { className: "download-queue-actions" }, [
          activeCount > 0 && onPauseAllDownloads
            ? el("button", {
                type: "button",
                className: "btn btn-secondary btn-sm",
                text: "Pause All",
                onClick: onPauseAllDownloads,
              })
            : null,
          pausedCount > 0 && onResumeAllDownloads
            ? el("button", {
                type: "button",
                className: "btn btn-primary btn-sm",
                text: "Resume All",
                onClick: onResumeAllDownloads,
              })
            : null,
          failedCount > 0 && onRetryAllDownloads
            ? el("button", {
                type: "button",
                className: "btn btn-secondary btn-sm",
                text: "Retry Failed",
                onClick: onRetryAllDownloads,
              })
            : null,
          completedCount > 0 && onClearCompletedDownloads
            ? el("button", {
                type: "button",
                className: "btn btn-secondary btn-sm",
                text: "Clear Completed",
                onClick: onClearCompletedDownloads,
              })
            : null,
        ]),
      ])
    );

    wrapper.appendChild(
      el(
        "div",
        { className: "download-list" },
        downloads.map((d) => {
          const posterSrc = safeImageUrl(d.posterUrl, "thumb");
          const speedText = d.speedBps > 0 ? ` • ${formatBytes(d.speedBps)}/s` : "";
          const sizeText =
            d.totalBytes > 0
              ? `${formatBytes(d.bytesDownloaded)} / ${formatBytes(d.totalBytes)}`
              : formatBytes(d.bytesDownloaded);
          const statusClass =
            d.status === "completed"
              ? "badge cyan"
              : d.status === "failed" || d.status === "missing"
              ? "badge live"
              : "badge pink";

          return el("div", { className: "download-card" }, [
            posterSrc
              ? el("img", { src: posterSrc, alt: d.title, className: "download-poster", loading: "lazy", decoding: "async" })
              : el("div", { className: "download-poster" }),
            el("div", { className: "download-info" }, [
              el("div", { style: "display:flex;align-items:center;gap:10px;flex-wrap:wrap;" }, [
                el("div", { style: "font-weight:800;font-size:15.5px;", text: d.title }),
                el("span", { className: statusClass, text: String(d.status || "queued").toUpperCase() }),
              ]),
              el("div", {
                style: "font-size:12px;color:var(--text-muted);margin-top:4px;",
                text: `${d.subtitle || "Video"} • ${sizeText}${speedText}`,
              }),
              el("div", { className: "download-progress-bar" }, [
                el("div", {
                  className: "download-progress-fill",
                  style: `width:${Math.min(100, Math.max(0, Number(d.percent || 0)))}%`,
                }),
              ]),
              el("div", {
                style: "font-size:12px;color:var(--text-secondary);",
                text: d.statusNote || `${d.percent || 0}%`,
              }),
            ]),
            el("div", { className: "download-actions" }, [
              d.status === "downloading" || d.status === "queued"
                ? el("button", {
                    type: "button",
                    className: "btn btn-secondary btn-sm",
                    text: "Pause",
                    onClick: () => onPauseDownload(d.id),
                  })
                : null,
              d.status === "paused"
                ? el("button", {
                    type: "button",
                    className: "btn btn-primary btn-sm",
                    text: "Resume",
                    onClick: () => onResumeDownload(d.id),
                  })
                : null,
              d.status === "failed" || d.status === "missing"
                ? el("button", {
                    type: "button",
                    className: "btn btn-primary btn-sm",
                    text: "Retry",
                    onClick: () => onRetryDownload(d.id),
                  })
                : null,
              d.status === "completed"
                ? el(
                    "button",
                    {
                      type: "button",
                      className: "btn btn-primary btn-sm",
                      onClick: () => onPlayLocalDownload(d),
                    },
                    [svgIcon("play", 14), "Play in NeliPlay"]
                  )
                : null,
              d.status === "downloading" || d.status === "queued" || d.status === "paused"
                ? el("button", {
                    type: "button",
                    className: "btn btn-danger btn-sm",
                    text: "Cancel",
                    onClick: () => onCancelDownload(d.id),
                  })
                : el("button", {
                    type: "button",
                    className: "btn btn-danger btn-sm",
                    text: "Delete",
                    onClick: () => onRemoveDownload(d.id),
                  }),
            ]),
          ]);
        })
      )
    );
    return wrapper;
  }

  if (tab === "favorites") {
    const favs = library?.favorites || [];
    if (favs.length === 0) {
      wrapper.appendChild(
        createBrandedEmptyState({
          icon: "heart",
          title: "Your Favorites List Is Empty",
          subtitle:
            "Tap Favorite on any movie or series you love to keep it one click away. You can add or remove titles anytime.",
          primaryAction: onNavigate
            ? { label: "Discover Movies", icon: "movies", onClick: () => onNavigate("movies") }
            : null,
          secondaryAction: onNavigate
            ? { label: "Search Catalog", icon: "search", onClick: () => onNavigate("search") }
            : null,
        })
      );
      return wrapper;
    }
    wrapper.appendChild(
      el(
        "div",
        { className: "poster-grid" },
        favs.map((item) =>
          createRemovableLibraryCard(item, {
            onOpenDetails,
            onRemove: onRemoveFavorite,
            removeLabel: "Remove from Favorites",
          })
        )
      )
    );
    return wrapper;
  }

  if (tab === "saved") {
    const savedItems = library?.saved || [];
    if (savedItems.length === 0) {
      wrapper.appendChild(
        createBrandedEmptyState({
          icon: "bookmark",
          title: "No Saved Titles Yet",
          subtitle:
            "Click Save to Library on movies and series you want to watch later — your personal desktop watchlist lives here.",
          primaryAction: onNavigate
            ? { label: "Browse Home", icon: "home", onClick: () => onNavigate("home") }
            : null,
          secondaryAction: onNavigate
            ? { label: "Explore Series", icon: "series", onClick: () => onNavigate("series") }
            : null,
        })
      );
      return wrapper;
    }
    wrapper.appendChild(
      el(
        "div",
        { className: "poster-grid" },
        savedItems.map((item) =>
          createRemovableLibraryCard(item, {
            onOpenDetails,
            onRemove: onRemoveSaved,
            removeLabel: "Remove from Saved",
          })
        )
      )
    );
    return wrapper;
  }

  if (tab === "watched") {
    const items = library?.watched || [];
    if (items.length === 0) {
      wrapper.appendChild(
        createBrandedEmptyState({
          icon: "check",
          title: "No Completed Titles Yet",
          subtitle:
            "Movies and episodes you finish watching appear here automatically so you can always revisit your favorites.",
          primaryAction: onNavigate
            ? { label: "Start Watching", icon: "play", onClick: () => onNavigate("home") }
            : null,
        })
      );
      return wrapper;
    }
    wrapper.appendChild(
      el(
        "div",
        { className: "poster-grid" },
        items.map((item) => createPosterCard(item, { onOpenDetails, onPlay: onPlayItem }))
      )
    );
    return wrapper;
  }

  // Watch History
  const items = library?.watchHistory || [];
  wrapper.appendChild(
    el("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:16px;gap:12px;flex-wrap:wrap;" }, [
      el("span", {
        style: "font-size:13px;color:var(--text-muted);",
        text: "Your watched titles on this PC. Midnight titles are excluded from Continue Watching only.",
      }),
      items.length > 0
        ? el("button", {
            type: "button",
            className: "btn btn-danger btn-sm",
            text: "Clear Watch History",
            onClick: onClearHistory,
          })
        : null,
    ])
  );

  if (items.length === 0) {
    wrapper.appendChild(
      createBrandedEmptyState({
        icon: "history",
        title: "Your Watch History Is Empty",
        subtitle:
          "Start watching Movies, Series, Short TV, or Live TV and your viewing progress will automatically continue where you left off.",
        primaryAction: onNavigate
          ? { label: "Explore Home", icon: "home", onClick: () => onNavigate("home") }
          : null,
        secondaryAction: onNavigate
          ? { label: "Watch Live TV", icon: "live", onClick: () => onNavigate("live_tv") }
          : null,
      })
    );
    return wrapper;
  }

  wrapper.appendChild(
    el(
      "div",
      { className: "poster-grid" },
      items.map((item) =>
        createPosterCard(item, {
          onOpenDetails,
          onPlay: onPlayItem,
          progressPercent: item.isAdult ? 0 : item.progressPercent || 0,
          isContinue: !item.isAdult,
        })
      )
    )
  );
  return wrapper;
}
