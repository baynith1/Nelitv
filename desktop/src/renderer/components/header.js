import { el, clearChildren, safeImageUrl, svgIcon, formatBytes } from "../utils/dom.js";

/**
 * Renders the NeliPlay PC Header:
 * Left: Official NeliPlay wordmark logo + tagline.
 * Right: "Install Mobile App" QR button (strictly for Android APK download),
 *        Windows Update badge (independent), Notifications bell, and User profile button.
 */
export function createHeader(
  mountEl,
  {
    onLogoClick,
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
          logoSrc
            ? el("img", {
                src: logoSrc,
                alt: "NeliPlay",
                className: "header-wordmark",
              })
            : el("span", {
                style: "font-size:21px;font-weight:900;letter-spacing:-0.4px;",
                text: "NeliPlay",
              }),
        ]
      ),
      el("span", {
        className: "header-tagline",
        text: state.appInfo?.tagline || "Your Home of Swahili Entertainment.",
      }),
    ]);

    const initials = (state.user?.displayName || "G")
      .split(/\s+/)
      .map((s) => s[0])
      .join("")
      .slice(0, 2)
      .toUpperCase();

    const userAvatarSrc = safeImageUrl(state.user?.photoUrl);

    const rightGroup = el("div", { className: "header-right" }, [
      // Independent Windows PC Update indicator (only shown when a Windows .exe release is newer)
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
              svgIcon("update", 16),
              el("span", { text: `Update v${state.windowsUpdate.latestVersion}` }),
            ]
          )
        : null,

      // Required Header Button: Install Mobile App (opens QR popup strictly for Android APK download)
      el(
        "button",
        {
          type: "button",
          className: "header-pill-btn",
          title: "Scan QR code to download the NeliPlay Android Mobile App",
          onClick: onOpenQrPopup,
        },
        [
          svgIcon("qr", 17),
          el("span", { text: "Install Mobile App" }),
        ]
      ),

      // Notifications bell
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
          svgIcon("bell", 18),
          state.unreadNotifications > 0 ? el("span", { className: "notif-dot" }) : null,
        ]
      ),

      // User profile shortcut -> navigates to Me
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
            text: state.user ? state.user.displayName.split(" ")[0] : "Sign In",
          }),
        ]
      ),
    ]);

    mountEl.appendChild(leftGroup);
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
      el("h2", { className: "modal-title", text: "Install NeliPlay Mobile App" }),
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
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("div", { text: "Verifying latest official NeliPlay Android APK from GitHub Releases..." }),
      ])
    );
  } else if (qrInfo && qrInfo.verified && qrInfo.apkDownloadUrl) {
    const qrSrc = safeImageUrl(qrInfo.qrDataUrl);
    cardChildren.push(
      el("p", {
        style: "margin:0 0 8px;color:var(--text-secondary);font-size:13.5px;line-height:1.5;",
        text: "Download NeliPlay on your Android phone to watch Swahili entertainment on the go.",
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
          style: "margin-top:6px;font-size:12px;color:var(--text-muted);",
          text: `${qrInfo.versionTag || "Latest"} • ${qrInfo.apkFileName || "NeliPlay.apk"}${
            qrInfo.apkSizeBytes ? ` (${formatBytes(qrInfo.apkSizeBytes)})` : ""
          }`,
        }),
      ]),
      el(
        "ol",
        {
          style:
            "margin:0 0 16px;padding-left:20px;color:var(--text-secondary);font-size:13px;line-height:1.6;",
        },
        (qrInfo.instructions || []).map((step) => el("li", { text: step }))
      ),
      el("div", {
        style:
          "font-size:12px;color:var(--text-muted);margin-bottom:16px;padding:10px 12px;background:#060b19;border-radius:10px;border:1px solid var(--border-subtle);",
        text: `Compatibility: ${qrInfo.compatibility || "Android 7.0+ (Phones & Tablets)"}`,
      }),
      el("div", { style: "display:flex;gap:10px;flex-wrap:wrap;" }, [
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
    // Verified URL missing / offline — show honest configuration/verification notice (never a fake QR!)
    cardChildren.push(
      el("div", {
        className: "alert-box error",
        text:
          qrInfo?.error ||
          "Could not verify the latest Android APK URL from GitHub Releases. A QR code will only be shown once a real APK release asset is verified.",
      }),
      el("div", {
        style: "font-size:12.5px;color:var(--text-muted);margin-bottom:16px;",
        text: `Compatibility: ${qrInfo?.compatibility || "Android 7.0+ (Phones & Tablets)"}`,
      }),
      el("div", { style: "display:flex;gap:10px;flex-wrap:wrap;" }, [
        el(
          "button",
          {
            type: "button",
            className: "btn btn-primary",
            onClick: onRetry,
          },
          ["Retry Verification"]
        ),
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
