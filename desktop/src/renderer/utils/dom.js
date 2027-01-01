/**
 * Safe DOM creation helpers — never interpolates untrusted catalog/user strings into innerHTML.
 */

export function el(tag, attrs = {}, children = []) {
  const node = document.createElement(tag);
  for (const [key, val] of Object.entries(attrs || {})) {
    if (val === undefined || val === null || val === false) continue;
    if (key === "className") {
      node.className = String(val);
    } else if (key === "text") {
      node.textContent = String(val);
    } else if (key === "dataset" && typeof val === "object") {
      for (const [dk, dv] of Object.entries(val)) {
        node.dataset[dk] = String(dv);
      }
    } else if (key.startsWith("on") && typeof val === "function") {
      node.addEventListener(key.slice(2).toLowerCase(), val);
    } else if (key === "checked" || key === "disabled" || key === "selected" || key === "value") {
      node[key] = val;
    } else {
      node.setAttribute(key, String(val));
    }
  }
  const childList = Array.isArray(children) ? children : [children];
  for (const child of childList) {
    if (child === null || child === undefined || child === false) continue;
    if (typeof child === "string" || typeof child === "number") {
      node.appendChild(document.createTextNode(String(child)));
    } else if (child instanceof Node) {
      node.appendChild(child);
    }
  }
  return node;
}

export function clearChildren(node) {
  while (node && node.firstChild) {
    node.removeChild(node.firstChild);
  }
}

/**
 * Optimizes image URLs to avoid wasting desktop bandwidth on oversized multi-MB originals.
 * - TMDB posters default to w342 (crisp on desktop cards, ~70% smaller than original/w780)
 * - Backdrops / Hero banners use w780 or w1280
 * - Thumbnails use w185
 */
export function optimizeImageUrl(url, variant = "poster") {
  const s = String(url || "").trim();
  if (!s) return "";
  if (/^https?:\/\/image\.tmdb\.org\/t\/p\/(original|w\d+)\//i.test(s)) {
    const targetSize =
      variant === "hero"
        ? "w1280"
        : variant === "backdrop"
        ? "w780"
        : variant === "detail"
        ? "w500"
        : variant === "thumb"
        ? "w185"
        : "w342";
    return s.replace(
      /^(https?:\/\/image\.tmdb\.org\/t\/p\/)(original|w\d+)(\/)/i,
      `$1${targetSize}$3`
    );
  }
  return s;
}

export function safeImageUrl(url, variant = "poster") {
  const s = String(url || "").trim();
  if (
    /^https?:\/\//i.test(s) ||
    /^data:image\/(png|jpeg|webp|svg\+xml);base64,/i.test(s) ||
    /^\.\.\/\.\.\/assets\/[a-zA-Z0-9._-]+\.(?:png|jpe?g|webp)$/i.test(s)
  ) {
    return optimizeImageUrl(s, variant);
  }
  return "";
}

export function formatBytes(bytes) {
  const n = Number(bytes || 0);
  if (n <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  let idx = 0;
  let val = n;
  while (val >= 1024 && idx < units.length - 1) {
    val /= 1024;
    idx += 1;
  }
  return `${val >= 10 || idx === 0 ? val.toFixed(0) : val.toFixed(1)} ${units[idx]}`;
}

export function formatDuration(seconds) {
  const total = Math.max(0, Math.floor(Number(seconds || 0)));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  }
  return `${m}:${String(s).padStart(2, "0")}`;
}

const SVG_NS = "http://www.w3.org/2000/svg";

/**
 * Creates a crisp inline SVG icon strictly from static trusted path definitions.
 */
export function svgIcon(name, size = 20) {
  const icons = {
    home: ["M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"],
    live: [
      "M4.9 19.1C1 15.2 1 8.8 4.9 4.9",
      "M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5",
      "M19.1 4.9c3.9 3.9 3.9 10.3 0 14.2",
      "M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5",
      "M12 12m-2 0a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
    ],
    movies: [
      "M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
      "M7 5v14",
      "M17 5v14",
      "M3 9.5h4",
      "M17 9.5h4",
      "M3 14.5h4",
      "M17 14.5h4",
    ],
    series: [
      "M3 7h18v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z",
      "M8 3l4 4 4-4",
    ],
    short_tv: ["M13 2L4 14h7l-1 8 9-12h-7l1-8z"],
    midnight: ["M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"],
    search: [
      "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z",
      "M21 21l-4.35-4.35",
    ],
    library: [
      "M4 19.5A2.5 2.5 0 0 1 6.5 17H20",
      "M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z",
    ],
    me: [
      "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2",
      "M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z",
    ],
    qr: [
      "M3 3h7v7H3z",
      "M14 3h7v7h-7z",
      "M3 14h7v7H3z",
      "M14 14h3v3h-3z",
      "M18 18h3v3h-3z",
      "M18 14h3",
      "M14 20h3",
    ],
    bell: [
      "M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9",
      "M13.73 21a2 2 0 0 1-3.46 0",
    ],
    play: ["M6 4l15 8-15 8V4z"],
    pause: ["M6 4h4v16H6z", "M14 4h4v16h-4z"],
    skip_prev: ["M19 20L9 12l10-8v16z", "M5 19V5"],
    skip_next: ["M5 4l10 8-10 8V4z", "M19 5v14"],
    rewind_10: [
      "M11 17l-5-5 5-5",
      "M18 17l-5-5 5-5",
    ],
    forward_10: [
      "M13 17l5-5-5-5",
      "M6 17l5-5-5-5",
    ],
    replay: [
      "M3 12a9 9 0 1 0 3-6.7L3 8",
      "M3 3v5h5",
    ],
    episodes: [
      "M8 6h13",
      "M8 12h13",
      "M8 18h13",
      "M3 6h.01",
      "M3 12h.01",
      "M3 18h.01",
    ],
    settings: [
      "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
      "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z",
    ],
    cc: [
      "M3 6h18a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z",
      "M10 10.5a2 2 0 1 0 0 3",
      "M16.5 10.5a2 2 0 1 0 0 3",
    ],
    volume: [
      "M11 5L6 9H2v6h4l5 4V5z",
      "M15.54 8.46a5 5 0 0 1 0 7.07",
      "M19.07 4.93a10 10 0 0 1 0 14.14",
    ],
    volume_mute: [
      "M11 5L6 9H2v6h4l5 4V5z",
      "M23 9l-6 6",
      "M17 9l6 6",
    ],
    fullscreen: [
      "M8 3H5a2 2 0 0 0-2 2v3",
      "M21 8V5a2 2 0 0 0-2-2h-3",
      "M3 16v3a2 2 0 0 0 2 2h3",
      "M16 21h3a2 2 0 0 0 2-2v-3",
    ],
    exit_fullscreen: [
      "M8 3v3a2 2 0 0 1-2 2H3",
      "M21 8h-3a2 2 0 0 1-2-2V3",
      "M3 16h3a2 2 0 0 1 2 2v3",
      "M16 21v-3a2 2 0 0 1 2-2h3",
    ],
    back: ["M19 12H5", "M12 19l-7-7 7-7"],
    chevron_left: ["M15 18l-6-6 6-6"],
    chevron_right: ["M9 18l6-6-6-6"],
    sidebar_toggle: [
      "M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
      "M9 5v14",
    ],
    check: ["M20 6L9 17l-5-5"],
    info: [
      "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z",
      "M12 16v-4",
      "M12 8h.01",
    ],
    star: ["M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z"],
    download: [
      "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
      "M7 10l5 5 5-5",
      "M12 15V3",
    ],
    heart: [
      "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z",
    ],
    close: ["M18 6L6 18", "M6 6l12 12"],
    update: [
      "M21 12a9 9 0 1 1-2.64-6.36",
      "M21 3v6h-6",
    ],
    refresh: [
      "M23 4v6h-6",
      "M1 20v-6h6",
      "M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15",
    ],
    eye: [
      "M1 12s4-7 11-7 11 7 11 7-4 7-11 7S1 12 1 12z",
      "M12 12m-3 0a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
    ],
    eye_off: [
      "M17.94 17.94A10.94 10.94 0 0 1 12 19c-7 0-11-7-11-7a21.77 21.77 0 0 1 5.06-5.94",
      "M9.9 4.24A10.94 10.94 0 0 1 12 5c7 0 11 7 11 7a21.8 21.8 0 0 1-3.17 4.35",
      "M1 1l22 22",
    ],
    pip: [
      "M3 5h18a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z",
      "M12 12h7v5h-7z",
    ],
    folder: [
      "M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z",
    ],
    globe: [
      "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z",
      "M2 12h20",
      "M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z",
    ],
    sparkles: [
      "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z",
      "M19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8L19 16z",
    ],
    mail: [
      "M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
      "M22 6l-10 7L2 6",
    ],
    bookmark: [
      "M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z",
    ],
    history: [
      "M3 12a9 9 0 1 0 3-6.7L3 8",
      "M3 3v5h5",
      "M12 7v5l3 2",
    ],
    crown: [
      "M2 18h20l-2-11-5 4-3-6-3 6-5-4-2 11z",
      "M4 21h16",
    ],
  };

  const svg = document.createElementNS(SVG_NS, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("width", String(size));
  svg.setAttribute("height", String(size));
  svg.setAttribute("fill", "none");
  svg.setAttribute("stroke", "currentColor");
  svg.setAttribute("stroke-width", "2");
  svg.setAttribute("stroke-linecap", "round");
  svg.setAttribute("stroke-linejoin", "round");
  svg.setAttribute("aria-hidden", "true");

  for (const d of icons[name] || icons.home) {
    const p = document.createElementNS(SVG_NS, "path");
    p.setAttribute("d", d);
    svg.appendChild(p);
  }
  return svg;
}
