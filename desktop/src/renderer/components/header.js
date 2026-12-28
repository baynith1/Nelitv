import { el, clearChildren, safeImageUrl, svgIcon, formatBytes } from "../utils/dom.js";
import { createDynamicLogoNode } from "./celebrationUi.js";

/**
 * Renders the NeliPlay PC Header:
 * Left: Official NeliPlay wordmark logo + tagline.
 * Center: Quick-search desktop trigger (Ctrl+K).
 * Right: Windows Update badge (independent), "Install Mobile App" QR button (strictly Android APK),
 *        Notifications bell, and User profile chip.
 */
export function createHeader(
  mountEl,
  {
    onLogoClick,
    onQuickSearch,
    onSubmitSearch,
    onOpenWatchHistory,
    onOpenQrPopup,
    onOpenWindowsUpdate,
    onOpenNotifications,
    onOpenMe,
  }
) {
  let state = {
    appInfo: { appName: "NeliPlay", tagline: "Your Home of Swahili Entertainment.", wordmarkDataUrl: "" },
    user: null,
    notifications: [],
    unreadNotifications: 0,
    windowsUpdate: null,
    celebrationState: null,
    searchQuery: "",
  };

  function render() {
    clearChildren(mountEl);

    const logoSrc = safeImageUrl(state.appInfo?.wordmarkDataUrl);
    const leftGroup = el("div", { className: "header-left" }, [
      el(
        "button",
        {
          type: "button",
          className: "header-logo-btn",
          title: "Go to Home",
          onClick: onLogoClick,
        },
        [
          state.appInfo?.brandLogoDataUrl
            ? createDynamicLogoNode({
                logoUrl: state.appInfo.brandLogoDataUrl,
                themeId: state.celebrationState?.effectiveLogoId || "default",
                sizePx: 26,
              })
            : null,
          logoSrc
            ? el("img", {
                src: logoSrc,
                alt: "NeliPlay",
                className: "header-wordmark",
              })
            : el("span", { className: "header-wordmark-fallback", text: "NeliPlay" }),
        ]
      ),
    ]);

    // MovieBox-style live inline search bar
    const searchInput = el("input", {
      type: "search",
      className: "header-search-input",
      placeholder: "Search movies, TV shows, Live TV...",
      value: state.searchQuery || "",
      "aria-label": "Search movies, series, and Live TV",
    });

    const searchForm = el(
      "form",
      {
        className: "header-search-form",
        onSubmit: (e) => {
          e.preventDefault();
          const q = searchInput.value.trim();
          if (onSubmitSearch) onSubmitSearch(q);
          else if (onQuickSearch) onQuickSearch();
        },
      },
      [
        el("span", { className: "header-search-icon", "aria-hidden": "true" }, [svgIcon("search", 15)]),
        searchInput,
        el("kbd", { className: "kbd-hint", text: "Ctrl K" }),
      ]
    );

    const initials = (state.user?.displayName || "G")
      .split(/\s+/)
      .map((s) => s[0])
      .join("")
      .slice(0, 2)
      .toUpperCase();

    const userAvatarSrc = safeImageUrl(state.user?.photoUrl);

    const rightGroup = el("div", { className: "header-right" }, [
      state.windowsUpdate?.updateAvailable
        ? el(
            "button",
            {
              type: "button",
              className: "header-pill-btn accent",
              title: "New NeliPlay Windows update available",
              onClick: onOpenWindowsUpdate,
            },
            [
              svgIcon("update", 14),
              el("span", { text: `Update v${state.windowsUpdate.latestVersion}` }),
            ]
          )
        : null,

      // MovieBox-style vibrant Download Mobile App button
      el(
        "button",
        {
          type: "button",
          className: "header-pill-btn download-cta",
          title: "Scan QR code to download the NeliPlay Android Mobile App",
          onClick: onOpenQrPopup,
        },
        [
          svgIcon("qr", 15),
          el("span", { text: "Download App" }),
        ]
      ),

      // MovieBox-style Watch History quick button
      el(
        "button",
        {
          type: "button",
          className: "header-pill-btn",
          title: "Open Watch History",
          onClick: () => (onOpenWatchHistory ? onOpenWatchHistory() : null),
        },
        [
          svgIcon("history", 15),
          el("span", { text: "Watch history" }),
        ]
      ),

      el(
        "button",
        {
          type: "button",
          className: "header-icon-btn",
          title: "Notifications",
          "aria-label": "Notifications",
          onClick: onOpenNotifications,
        },
        [
          svgIcon("bell", 16),
          state.unreadNotifications > 0
            ? el("span", {
                className: "notif-count",
                text: state.unreadNotifications > 9 ? "9+" : String(state.unreadNotifications),
              })
            : null,
        ]
      ),

      el(
        "button",
        {
          type: "button",
          className: "avatar-chip",
          title: state.user ? `Signed in as ${state.user.displayName}` : "Sign in to NeliPlay",
          onClick: onOpenMe,
        },
        [
          el("span", { className: "avatar-circle" }, [
            userAvatarSrc
              ? el("img", { src: userAvatarSrc, alt: state.user.displayName })
              : initials,
          ]),
          el("span", {
            className: "avatar-name",
            text: state.user ? state.user.displayName.split(" ")[0] : "Sign In",
          }),
        ]
      ),
    ]);

    mountEl.appendChild(leftGroup);
    mountEl.appendChild(searchForm);
    mountEl.appendChild(rightGroup);
  }

  return {
    update(patch) {
      state = { ...state, ...patch };
      render();
    },
    render,
  };
}

/**
 * Builds the "Install NeliPlay Mobile App" QR popup modal.
 * Strictly for Android Mobile APK installation — completely independent of Windows PC updates.
 */
export function renderAndroidInstallQrModal({ qrInfo, isLoading, onRetry, onOpenLink, onClose }) {
  const cardChildren = [
    el("div", { className: "modal-header" }, [
      el("div", {}, [
        el("h2", { className: "modal-title", text: "Install NeliPlay Mobile App" }),
        el("div", {
          className: "modal-subtitle",
          text: "Android APK Download via Official GitHub Releases",
        }),
      ]),
      el(
        "button",
        {
          type: "button",
          className: "header-icon-btn",
          "aria-label": "Close popup",
          onClick: onClose,
        },
        [svgIcon("close", 18)]
      ),
    ]),
  ];

  if (isLoading) {
    cardChildren.push(
      el("div", { className: "state-card compact" }, [
        el("div", { className: "spinner" }),
        el("div", { text: "Verifying latest official NeliPlay Android APK from GitHub Releases..." }),
      ])
    );
  } else if (qrInfo && qrInfo.verified && qrInfo.apkDownloadUrl) {
    const qrSrc = safeImageUrl(qrInfo.qrDataUrl);
    cardChildren.push(
      el("p", {
        className: "modal-desc",
        text: "Download NeliPlay on your Android phone to watch Swahili entertainment anywhere.",
      }),
      el("div", { className: "qr-box" }, [
        qrSrc
          ? el("img", {
              src: qrSrc,
              alt: "Scan to Download NeliPlay Mobile App",
              className: "qr-img",
            })
          : el("div", {
              className: "alert-box info",
              text: "QR image generator unavailable in this runtime; use the verified direct APK link below.",
            }),
        el("div", {
          className: "qr-caption",
          text: qrInfo.qrLabel || "Scan to Download NeliPlay Mobile App",
        }),
        el("div", {
          className: "qr-meta",
          text: `${qrInfo.versionTag || "Latest"} • ${qrInfo.apkFileName || "NeliPlay.apk"}${
            qrInfo.apkSizeBytes ? ` (${formatBytes(qrInfo.apkSizeBytes)})` : ""
          }`,
        }),
      ]),
      el(
        "ol",
        { className: "modal-steps" },
        (qrInfo.instructions || []).map((step) => el("li", { text: step }))
      ),
      el("div", {
        className: "compat-pill",
        text: `Compatibility: ${qrInfo.compatibility || "Android 7.0+ (Phones & Tablets)"}`,
      }),
      el("div", { className: "modal-actions" }, [
        el(
          "button",
          {
            type: "button",
            className: "btn btn-primary",
            style: "flex:1;",
            onClick: () => onOpenLink(qrInfo.apkDownloadUrl),
          },
          [svgIcon("download", 16), "Direct APK Download Link"]
        ),
        qrInfo.releasePageUrl
          ? el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary",
                onClick: () => onOpenLink(qrInfo.releasePageUrl),
              },
              ["View GitHub Release"]
            )
          : null,
      ])
    );
  } else {
    cardChildren.push(
      el("div", {
        className: "alert-box error",
        text:
          qrInfo?.error ||
          "Could not verify the latest Android APK URL from GitHub Releases. A QR code will only be shown once a real APK release asset is verified.",
      }),
      el("div", {
        className: "compat-pill",
        text: `Compatibility: ${qrInfo?.compatibility || "Android 7.0+ (Phones & Tablets)"}`,
      }),
      el("div", { className: "modal-actions" }, [
        el("button", { type: "button", className: "btn btn-primary", onClick: onRetry }, [
          "Retry Verification",
        ]),
        qrInfo?.releasePageUrl
          ? el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary",
                onClick: () => onOpenLink(qrInfo.releasePageUrl),
              },
              ["Open Official GitHub Releases"]
            )
          : null,
      ])
    );
  }

  return el(
    "div",
    {
      className: "modal-backdrop",
      onClick: (e) => {
        if (e.target === e.currentTarget) onClose();
      },
    },
    [el("div", { className: "modal-card" }, cardChildren)]
  );
}
