import { el, formatBytes, safeImageUrl } from "../utils/dom.js";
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
        el("div", {}, [
          el("div", {
            style: "font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:4px;",
            text: "ACTIVE DOWNLOAD FOLDER",
          }),
          el("div", { className: "folder-path", text: downloadFolder || "Default Downloads/NeliPlay" }),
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
          el("h3", { text: "No downloads yet" }),
          el("p", {
            text: "Open any downloadable movie or episode and click Download to save it for offline viewing on your PC.",
          }),
        ])
      );
      return wrapper;
    }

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

          return el("div", { className: "download-card" }, [
            posterSrc
              ? el("img", { src: posterSrc, alt: d.title, className: "download-poster" })
              : el("div", { className: "download-poster" }),
            el("div", { className: "download-info" }, [
              el("div", { style: "font-weight:800;font-size:15px;", text: d.title }),
              el("div", {
                style: "font-size:12px;color:var(--text-muted);margin-top:2px;",
                text: `${d.subtitle || "Video"} • ${String(d.status || "").toUpperCase()} • ${sizeText}${speedText}`,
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
                ? el("button", {
                    type: "button",
                    className: "btn btn-primary btn-sm",
                    text: "Play Offline",
                    onClick: () => onPlayLocalDownload(d),
                  })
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
          el("p", { text: "Movies and episodes you finish watching will appear here." }),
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
      el("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:14px;" }, [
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
          el("p", { text: "Start watching Movies, Series, Short TV, or Midnight titles to see them here." }),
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
