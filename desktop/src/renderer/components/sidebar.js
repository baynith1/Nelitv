import { el, clearChildren, svgIcon } from "../utils/dom.js";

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

export function createSidebar(mountEl, { onNavigate }) {
  let activeRoute = "home";
  let downloadActiveCount = 0;

  // Hover-expand & collapse behavior; main content adjusts cleanly via flex layout
  mountEl.addEventListener("mouseenter", () => {
    mountEl.classList.add("expanded");
  });
  mountEl.addEventListener("mouseleave", () => {
    mountEl.classList.remove("expanded");
  });

  function render() {
    clearChildren(mountEl);

    const brandMark = el("div", { className: "sidebar-brand-mark" }, [
      el("div", { className: "sidebar-brand-dot", text: "N" }),
      el("div", { className: "sidebar-brand-text", text: "NeliPlay" }),
    ]);

    const nav = el(
      "nav",
      { className: "sidebar-nav", "aria-label": "NeliPlay Sections" },
      SIDEBAR_DESTINATIONS.map((dest) => {
        const isActive = activeRoute === dest.id;
        const badgeText =
          dest.id === "library" && downloadActiveCount > 0
            ? `${downloadActiveCount}`
            : dest.badge || "";

        return el(
          "button",
          {
            type: "button",
            className: `nav-item${isActive ? " active" : ""}`,
            title: dest.label,
            "aria-current": isActive ? "page" : undefined,
            onClick: () => onNavigate(dest.id),
          },
          [
            el("span", { className: "nav-icon" }, [svgIcon(dest.icon, 20)]),
            el("span", { className: "nav-label", text: dest.label }),
            badgeText ? el("span", { className: "nav-badge", text: badgeText }) : null,
          ]
        );
      })
    );

    mountEl.appendChild(brandMark);
    mountEl.appendChild(nav);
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
    render,
  };
}
