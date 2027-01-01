import { el, clearChildren, safeImageUrl, svgIcon, formatBytes } from "../utils/dom.js";
import { createDynamicLogoNode } from "./celebrationUi.js";

const QUICK_TOP_TABS = [
  { id: "home", label: "All" },
  { id: "movies", label: "Movies" },
  { id: "series", label: "Series" },
  { id: "live_tv", label: "Live TV" },
  { id: "football", label: "Football" },
];

/**
 * Renders the redesigned NeliPlay PC Header (inspired by Palmtreez & Scryer):
 * - No duplicate logo when the sidebar is expanded (shows compact mark only when sidebar is collapsed)
 * - Clean quick-category top tabs (All | Movies | Series | Live TV | Football)
 * - Sleek pill inline search bar (Ctrl+K) searching Movies, Series, Live TV, Teams, Matches, Players & Midnight
 * - Offline Mode status indicator + Retry Connection trigger when offline
 * - Independent Windows Update badge, Download Mobile App QR trigger, Notifications bell, and Profile chip
 */
export function createHeader(
  mountEl,
  {
    onLogoClick,
    onQuickNav,
    onQuickSearch,
    onSubmitSearch,
    onRetryConnection,
    onOpenQrPopup,
    onOpenWindowsUpdate,
    onOpenNotifications,
    onOpenMe,
  }
) {
  let state = {
    appInfo: { appName: "NeliPlay", tagline: "Your Home of Entertainment.", wordmarkDataUrl: "" },
    activeRoute: "home",
    liveTvSubTab: "channels",
    sidebarCollapsed: false,
    isOffline: false,
    user: null,
    notifications: [],
    unreadNotifications: 0,
    windowsUpdate: null,
    celebrationState: null,
    searchQuery: "",
  };

  function render() {
    clearChildren(mountEl);

    const activeTopKey =
      state.activeRoute === "live_tv" && state.liveTvSubTab === "football"
        ? "football"
        : state.activeRoute;

    const leftChildren = [];
    if (state.sidebarCollapsed) {
      leftChildren.push(
        el(
          "button",
          {
            type: "button",
            className: "header-logo-btn compact",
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
            el("span", { className: "header-wordmark-fallback", text: "NeliPlay" }),
          ]
        )
      );
    }

    leftChildren.push(
      el(
        "nav",
        { className: "header-quick-tabs", "aria-label": "Quick sections" },
        QUICK_TOP_TABS.map((tab) =>
          el("button", {
            type: "button",
            className: `header-quick-tab${activeTopKey === tab.id ? " active" : ""}`,
            text: tab.label,
            onClick: () => {
              if (onQuickNav) onQuickNav(tab.id);
            },
          })
        )
      )
    );

    const leftGroup = el("div", { className: "header-left" }, leftChildren);

    // Sleek Palmtreez-inspired pill search bar
    const searchInput = el("input", {
      type: "search",
      className: "header-search-input",
      placeholder: "Search movies, teams, matches, players, Midnight...",
      value: state.searchQuery || "",
      "aria-label": "Search NeliPlay catalog, teams, matches, and players",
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
      state.isOffline
        ? el(
            "button",
            {
              type: "button",
              className: "header-pill-btn offline-pill",
              title: "You are offline. Click to retry internet connection.",
              onClick: () => (onRetryConnection ? onRetryConnection() : null),
            },
            [
              el("span", { className: "offline-dot" }),
              el("span", { text: "Offline • Retry" }),
            ]
          )
        : null,

      state.windowsUpdate?.updateAvailable
        ? el(
            "button",
            {
              type: "button",
              className: "header-pill-btn accent",
              title: "New NeliPlay Windows desktop update available",
              onClick: onOpenWindowsUpdate,
            },
            [
              svgIcon("update", 14),
              el("span", { text: `PC Update v${state.windowsUpdate.latestVersion}` }),
            ]
          )
        : null,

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
          el("span", { text: "Mobile App" }),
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
        text: "Download NeliPlay on your Android phone or tablet to watch entertainment anywhere.",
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
