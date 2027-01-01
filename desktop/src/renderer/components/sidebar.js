import { el, clearChildren, svgIcon } from "../utils/dom.js";
import { createDynamicLogoNode } from "./celebrationUi.js";

/**
 * Exact 9 Sidebar Destinations required for NeliPlay PC.
 * Downloads and Watched belong strictly inside Library (NOT separate sidebar destinations).
 */
export const SIDEBAR_DESTINATIONS = Object.freeze([
  { id: "home", label: "Home", icon: "home" },
  { id: "live_tv", label: "Live TV", icon: "live", badge: "LIVE" },
  { id: "movies", label: "Movies", icon: "movies" },
  { id: "series", label: "Series", icon: "series" },
  { id: "short_tv", label: "Short TV", icon: "short_tv" },
  { id: "midnight", label: "Midnight", icon: "midnight", badge: "18+" },
  { id: "search", label: "Search", icon: "search" },
  { id: "library", label: "Library", icon: "library" },
  { id: "me", label: "Me", icon: "me" },
]);

export function createSidebar(mountEl, { onNavigate, onOpenQrPopup, onCollapseChange }) {
  let activeRoute = "home";
  let downloadActiveCount = 0;
  let brandLogoUrl = "";
  let logoThemeId = "default";
  let isCollapsed = window.innerWidth < 1100;

  function syncSidebarWidth(notify = true) {
    mountEl.classList.toggle("collapsed", isCollapsed);
    mountEl.classList.toggle("expanded", !isCollapsed);
    if (notify && typeof onCollapseChange === "function") {
      onCollapseChange(isCollapsed);
    }
  }

  syncSidebarWidth(false);

  function render() {
    clearChildren(mountEl);

    const brandHeader = el("div", { className: "sidebar-top" }, [
      el(
        "button",
        {
          type: "button",
          className: "sidebar-brand-mark",
          title: "NeliPlay Home",
          onClick: () => onNavigate("home"),
        },
        [
          createDynamicLogoNode({ logoUrl: brandLogoUrl, themeId: logoThemeId, sizePx: 34 }),
          el("div", { className: "sidebar-brand-copy" }, [
            el("div", { className: "sidebar-brand-text", text: "NeliPlay" }),
            el("div", { className: "sidebar-brand-sub", text: "Desktop Cinema" }),
          ]),
        ]
      ),
      el(
        "button",
        {
          type: "button",
          className: "sidebar-collapse-btn",
          title: isCollapsed ? "Expand sidebar" : "Collapse sidebar",
          "aria-label": isCollapsed ? "Expand sidebar" : "Collapse sidebar",
          onClick: () => {
            isCollapsed = !isCollapsed;
            syncSidebarWidth();
            render();
          },
        },
        [svgIcon("sidebar_toggle", 16)]
      ),
    ]);

    const mainSectionLabel = el("div", { className: "sidebar-section-label", text: "MENU" });
    const personalSectionLabel = el("div", { className: "sidebar-section-label", text: "MY SPACE" });

    const navNodes = [];
    SIDEBAR_DESTINATIONS.forEach((dest, idx) => {
      if (idx === 0) navNodes.push(mainSectionLabel);
      if (idx === 6) navNodes.push(personalSectionLabel);

      const isActive = activeRoute === dest.id;
      const badgeText =
        dest.id === "library" && downloadActiveCount > 0
          ? `${downloadActiveCount}`
          : dest.badge || "";
      const badgeClass =
        dest.id === "live_tv"
          ? "nav-badge live"
          : dest.id === "midnight"
          ? "nav-badge mature"
          : "nav-badge";

      navNodes.push(
        el(
          "button",
          {
            type: "button",
            className: `nav-item${isActive ? " active" : ""}`,
            title: dest.label,
            "aria-current": isActive ? "page" : undefined,
            onClick: () => onNavigate(dest.id),
          },
          [
            el("span", { className: "nav-active-rail", "aria-hidden": "true" }),
            el("span", { className: "nav-icon" }, [svgIcon(dest.icon, 18)]),
            el("span", { className: "nav-label", text: dest.label }),
            badgeText ? el("span", { className: badgeClass, text: badgeText }) : null,
          ]
        )
      );
    });

    const nav = el(
      "nav",
      { className: "sidebar-nav", "aria-label": "NeliPlay Sections" },
      navNodes
    );

    const qrPromoCard = el(
      "button",
      {
        type: "button",
        className: "sidebar-qr-card",
        title: "Scan QR code to install NeliPlay Android App",
        onClick: () => (onOpenQrPopup ? onOpenQrPopup() : null),
      },
      [
        el("div", { className: "sidebar-qr-icon-frame" }, [svgIcon("qr", 20)]),
        el("div", { className: "sidebar-qr-meta" }, [
          el("div", { className: "sidebar-qr-title", text: "Mobile App" }),
          el("span", { className: "sidebar-qr-pill", text: "Android APK" }),
        ]),
      ]
    );

    const footerPill = el("div", { className: "sidebar-footer" }, [
      qrPromoCard,
      el("div", { className: "sidebar-footer-badge" }, [
        el("span", { className: "sidebar-live-dot" }),
        el("span", { className: "sidebar-footer-text", text: "Ad-Free Windows" }),
      ]),
    ]);

    mountEl.appendChild(brandHeader);
    mountEl.appendChild(nav);
    mountEl.appendChild(footerPill);
  }

  return {
    setActive(routeId) {
      activeRoute = routeId;
      render();
    },
    setActiveDownloadCount(count) {
      downloadActiveCount = Number(count || 0);
      render();
    },
    setBrandBranding({ logoUrl = "", themeId = "default" } = {}) {
      brandLogoUrl = logoUrl || brandLogoUrl;
      logoThemeId = themeId || "default";
      render();
    },
    isCollapsed: () => isCollapsed,
    render,
  };
}
