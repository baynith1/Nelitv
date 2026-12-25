import { el, formatBytes, safeImageUrl, svgIcon } from "../utils/dom.js";
import { createPosterCard } from "./homeAndCatalog.js";

const LIBRARY_TABS = [
  { id: "downloads", label: "Downloads" },
  { id: "watched", label: "Watched" },
  { id: "history", label: "Watch History" },
  { id: "saved", label: "Saved / Favorites" },
];

export function renderLibraryPage({
  activeTab,
  library,
  downloads,
  downloadFolder,
  onSelectTab,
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
  onOpenDownloadedFile,
  onShowInFolder,
  onPlayLocalDownload,
  onOpenDetails,
  onPlayItem,
  onClearHistory,
}) {
  const wrapper = el("div");

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Library" }),
        el("p", {
          className: "page-subtitle",
          text: "Your offline Downloads, Watched titles, Watch History, and Saved Favorites on Windows.",
        }),
      ]),
    ])
  );

  // Internal tabs (Downloads and Watched live inside Library, not as separate sidebar items)
  wrapper.appendChild(
    el(
      "div",
      { className: "chip-bar" },
      LIBRARY_TABS.map((t) => {
        const count =
          t.id === "downloads"
            ? (downloads || []).length
            : t.id === "watched"
            ? (library?.watched || []).length
            : t.id === "history"
            ? (library?.watchHistory || []).length
            : (library?.favorites || []).length;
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
              text: "ACTIVE DOWNLOAD FOLDER",
            }),
            el("div", { className: "folder-path", text: downloadFolder || "Default Downloads/NeliPlay" }),
          ]),
        ]),
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          text: "Change Download Folder",
          onClick: onChooseDownloadFolder,
        }),
      ])
    );

    if (!downloads || downloads.length === 0) {
      wrapper.appendChild(
        el("div", { className: "state-card" }, [
          el("h3", { text: "No offline downloads yet" }),
          el("p", {
            text: "Open any downloadable movie or series and click Download or Download Season to save it for offline playback on your Windows PC.",
          }),
        ])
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
          el("span", { className: "badge cyan", text: `${completedCount} Completed` }),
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
          const posterSrc = safeImageUrl(d.posterUrl);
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
              ? el("img", { src: posterSrc, alt: d.title, className: "download-poster" })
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
                    [svgIcon("play", 14), "Play Offline"]
                  )
                : null,
              d.status === "completed"
                ? el("button", {
                    type: "button",
                    className: "btn btn-secondary btn-sm",
                    text: "Open File",
                    onClick: () => onOpenDownloadedFile(d.id),
                  })
                : null,
              d.status === "completed"
                ? el("button", {
                    type: "button",
                    className: "btn btn-secondary btn-sm",
                    text: "Show in Folder",
                    onClick: () => onShowInFolder(d.id),
                  })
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
                    text: "Remove",
                    onClick: () => onRemoveDownload(d.id),
                  }),
            ]),
          ]);
        })
      )
    );
    return wrapper;
  }

  if (tab === "watched") {
    const items = library?.watched || [];
    if (items.length === 0) {
      wrapper.appendChild(
        el("div", { className: "state-card" }, [
          el("h3", { text: "No completed titles yet" }),
          el("p", { text: "Movies and episodes you finish watching will appear here automatically." }),
        ])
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

  if (tab === "history") {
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
        el("div", { className: "state-card" }, [
          el("h3", { text: "Your watch history is empty" }),
          el("p", { text: "Start watching Movies, Series, Short TV, or Midnight titles to track them here." }),
        ])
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

  // Saved / Favorites
  const favs = library?.favorites || [];
  if (favs.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: "No saved favorites yet" }),
        el("p", { text: "Click Save to Library on any movie or series to bookmark it here." }),
      ])
    );
    return wrapper;
  }
  wrapper.appendChild(
    el(
      "div",
      { className: "poster-grid" },
      favs.map((item) => createPosterCard(item, { onOpenDetails }))
    )
  );
  return wrapper;
}
