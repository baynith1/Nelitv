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

export function safeImageUrl(url) {
  const s = String(url || "").trim();
  if (/^https?:\/\//i.test(s) || /^data:image\/(png|jpeg|webp|svg\+xml);base64,/i.test(s)) {
    return s;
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
      "M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z",
      "M7 6v12",
      "M17 6v12",
      "M3 10h4",
      "M17 10h4",
      "M3 14h4",
      "M17 14h4",
    ],
    series: [
      "M3 7h18v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z",
      "M8 3l4 4 4-4",
    ],
    short_tv: [
      "M13 2L4 14h7l-1 8 9-12h-7l1-8z",
    ],
    midnight: [
      "M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z",
    ],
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
