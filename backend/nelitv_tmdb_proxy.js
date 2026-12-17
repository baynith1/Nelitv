/**
 * NeliTv / NeliPlay Production Backend Proxy for The Movie Database (TMDB) v3 API (Node.js / Express)
 *
 * Mount on https://nelitv.online or your self-hosted NeliPlay Node.js backend as:
 *   GET /api/v1/tmdb/*
 *
 * Server-side Environment Variables ONLY (NEVER packaged in the Android APK):
 *   TMDB_API_KEY=<TMDB v3 API key or v4 Read Access Token>
 *   NELITV_API_KEY=<optional shared app key verified against X-Neli-Api-Key>
 *
 * Security Safeguards:
 * - Zero TMDB credentials exposed to clients, logs, headers, or error payloads.
 * - Strict read-only TMDB v3 endpoint allowlist (blocks arbitrary path traversal, account/auth routes, and SSRF).
 * - Strict query parameter allowlist (strips client-supplied api_key/session_id, enforces include_adult=false).
 * - Timing-safe X-Neli-Api-Key verification when NELITV_API_KEY is configured.
 * - Bounded in-memory response caching & per-IP sliding-window rate limiting to protect TMDB quota.
 */

const crypto = require("crypto");

const TMDB_API_ORIGIN = "https://api.themoviedb.org";
const TMDB_API_BASE = `${TMDB_API_ORIGIN}/3`;
const UPSTREAM_TIMEOUT_MS = 8_000;
const MAX_CACHE_ENTRIES = 1_500;
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_REQUESTS = 120;

const ALLOWED_TMDB_PATH_PATTERNS = [
  /^movie\/\d+$/,
  /^tv\/\d+$/,
  /^tv\/\d+\/season\/\d+$/,
  /^search\/(movie|tv|multi|person)$/,
  /^trending\/(movie|tv)\/(day|week)$/,
  /^movie\/(now_playing|upcoming|popular|top_rated)$/,
  /^tv\/(popular|top_rated|on_the_air|airing_today)$/,
  /^discover\/(movie|tv)$/,
  /^person\/\d+$/,
];

const ALLOWED_APPEND_VALUES = new Set([
  "credits",
  "aggregate_credits",
  "combined_credits",
  "keywords",
]);

const ALLOWED_SORT_BY_VALUES = new Set([
  "popularity.desc",
  "popularity.asc",
  "vote_average.desc",
  "primary_release_date.desc",
  "first_air_date.desc",
]);

const LANGUAGE_REGEX = /^[a-z]{2}(?:-[A-Z]{2})?$/;
const GENRES_REGEX = /^\d{1,5}(?:[,|]\d{1,5}){0,6}$/;
const YEAR_REGEX = /^(?:19|20)\d{2}$/;

const responseCache = new Map();
const rateLimitStore = new Map();

function isAllowedTmdbEndpoint(rawSubPath) {
  const clean = String(rawSubPath || "").trim().replace(/^\/+/, "").replace(/\/+$/, "");
  if (!clean || clean.length > 120) return false;
  if (
    clean.includes("..") ||
    clean.includes("\\") ||
    clean.includes("@") ||
    clean.includes("://") ||
    /%2e/i.test(clean) ||
    /%2f/i.test(clean) ||
    /[\r\n\0]/.test(clean)
  ) {
    return false;
  }
  return ALLOWED_TMDB_PATH_PATTERNS.some((pattern) => pattern.test(clean));
}

function sanitizeTmdbQueryParams(searchParams) {
  const clean = new URLSearchParams();
  if (!searchParams) {
    clean.set("include_adult", "false");
    return clean;
  }

  const language = String(searchParams.get("language") || "").trim();
  if (LANGUAGE_REGEX.test(language)) {
    clean.set("language", language);
  }

  const query = String(searchParams.get("query") || "").trim();
  if (query.length > 0 && query.length <= 160) {
    clean.set("query", query);
  }

  const pageRaw = Number.parseInt(String(searchParams.get("page") || ""), 10);
  if (Number.isInteger(pageRaw) && pageRaw >= 1 && pageRaw <= 20) {
    clean.set("page", String(pageRaw));
  }

  const year = String(searchParams.get("year") || "").trim();
  if (YEAR_REGEX.test(year)) {
    clean.set("year", year);
  }

  const firstAirDateYear = String(searchParams.get("first_air_date_year") || "").trim();
  if (YEAR_REGEX.test(firstAirDateYear)) {
    clean.set("first_air_date_year", firstAirDateYear);
  }

  const appendRaw = String(searchParams.get("append_to_response") || "").trim();
  if (appendRaw) {
    const tokens = appendRaw
      .split(",")
      .map((t) => t.trim())
      .filter((t) => ALLOWED_APPEND_VALUES.has(t));
    if (tokens.length > 0) {
      clean.set("append_to_response", Array.from(new Set(tokens)).join(","));
    }
  }

  const withGenres = String(searchParams.get("with_genres") || "").trim();
  if (GENRES_REGEX.test(withGenres)) {
    clean.set("with_genres", withGenres);
  }

  const withOriginalLanguage = String(searchParams.get("with_original_language") || "").trim().toLowerCase();
  if (/^[a-z]{2}$/.test(withOriginalLanguage)) {
    clean.set("with_original_language", withOriginalLanguage);
  }

  const sortBy = String(searchParams.get("sort_by") || "").trim();
  if (ALLOWED_SORT_BY_VALUES.has(sortBy)) {
    clean.set("sort_by", sortBy);
  }

  // Always enforce safe non-adult TMDB results
  clean.set("include_adult", "false");
  return clean;
}

function resolveCacheTtlMs(subPath) {
  if (subPath.startsWith("trending/") || subPath.startsWith("discover/") || /^movie\/(now_playing|upcoming|popular|top_rated)$/.test(subPath) || /^tv\/(popular|top_rated|on_the_air|airing_today)$/.test(subPath)) {
    return 60 * 60 * 1000; // 60 minutes for feeds
  }
  if (subPath.startsWith("search/")) {
    return 5 * 60 * 1000; // 5 minutes for search queries
  }
  return 15 * 60 * 1000; // 15 minutes for movie/tv/season/person details
}

function getCachedBody(cacheKey) {
  const entry = responseCache.get(cacheKey);
  if (!entry) return null;
  if (Date.now() - entry.cachedAt >= entry.ttlMs) {
    responseCache.delete(cacheKey);
    return null;
  }
  return entry;
}

function putCachedBody(cacheKey, status, bodyText, ttlMs) {
  if (responseCache.size >= MAX_CACHE_ENTRIES) {
    const oldestKey = responseCache.keys().next().value;
    if (oldestKey !== undefined) {
      responseCache.delete(oldestKey);
    }
  }
  responseCache.set(cacheKey, {
    status,
    bodyText,
    ttlMs,
    cachedAt: Date.now(),
  });
}

function verifyClientApiKey(req) {
  const expectedKey = String(process.env.NELITV_API_KEY || "").trim();
  if (!expectedKey) return true;
  const providedKey = String(req.headers["x-neli-api-key"] || "").trim();
  if (!providedKey) return false;
  const a = Buffer.from(providedKey, "utf8");
  const b = Buffer.from(expectedKey, "utf8");
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

function checkRateLimit(req) {
  const forwarded = String(req.headers["x-forwarded-for"] || "").split(",")[0].trim();
  const ip = forwarded || req.socket?.remoteAddress || "unknown";
  const now = Date.now();
  const entry = rateLimitStore.get(ip);

  if (!entry || now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
    if (rateLimitStore.size > 5_000) {
      rateLimitStore.clear();
    }
    rateLimitStore.set(ip, { windowStart: now, count: 1 });
    return { allowed: true, retryAfterSec: 0 };
  }

  entry.count += 1;
  if (entry.count > RATE_LIMIT_MAX_REQUESTS) {
    const retryAfterSec = Math.max(1, Math.ceil((RATE_LIMIT_WINDOW_MS - (now - entry.windowStart)) / 1000));
    return { allowed: false, retryAfterSec };
  }
  return { allowed: true, retryAfterSec: 0 };
}

function sendProxyResponse(res, status, bodyText, extraHeaders = {}) {
  const headers = {
    "Content-Type": "application/json; charset=utf-8",
    "X-Content-Type-Options": "nosniff",
    ...extraHeaders,
  };
  if (typeof res.writeHead === "function" && typeof res.end === "function" && typeof res.status !== "function") {
    res.writeHead(status, headers);
    res.end(bodyText);
    return;
  }
  Object.entries(headers).forEach(([k, v]) => res.setHeader(k, v));
  res.status(status).send(bodyText);
}

function extractTmdbSubPath(req) {
  const rawUrl = String(req.url || "/");
  if (
    rawUrl.startsWith("//") ||
    rawUrl.includes("..") ||
    rawUrl.includes("\\") ||
    /%2e/i.test(rawUrl) ||
    /[\r\n\0]/.test(rawUrl)
  ) {
    return { subPath: "", searchParams: new URLSearchParams() };
  }
  const parsed = new URL(rawUrl, "http://localhost");
  const pathname = parsed.pathname.replace(/\/+$/, "");
  const prefix = "/api/v1/tmdb/";
  const idx = pathname.indexOf(prefix);
  const subPath = idx >= 0 ? pathname.slice(idx + prefix.length) : pathname.replace(/^\/+/, "");
  return { subPath, searchParams: parsed.searchParams };
}

/**
 * Node.js http & Express-compatible handler for `GET /api/v1/tmdb/*`.
 */
async function handleNeliTmdbProxy(req, res) {
  try {
    if (req.method !== "GET") {
      return sendProxyResponse(res, 405, JSON.stringify({ ok: false, error: "Method not allowed" }), {
        Allow: "GET",
      });
    }

    if (!verifyClientApiKey(req)) {
      return sendProxyResponse(res, 401, JSON.stringify({ ok: false, error: "Unauthorized" }));
    }

    const rate = checkRateLimit(req);
    if (!rate.allowed) {
      return sendProxyResponse(res, 429, JSON.stringify({ ok: false, error: "Rate limit exceeded" }), {
        "Retry-After": String(rate.retryAfterSec),
      });
    }

    const { subPath, searchParams } = extractTmdbSubPath(req);
    if (!isAllowedTmdbEndpoint(subPath)) {
      return sendProxyResponse(res, 403, JSON.stringify({ ok: false, error: "TMDB endpoint not allowed" }));
    }

    const sanitizedParams = sanitizeTmdbQueryParams(searchParams);
    const cacheKey = `${subPath}?${sanitizedParams.toString()}`;
    const cached = getCachedBody(cacheKey);
    if (cached) {
      return sendProxyResponse(res, cached.status, cached.bodyText, {
        "Cache-Control": "public, max-age=300",
        "X-Neli-Cache": "HIT",
      });
    }

    const serverTmdbKey = String(process.env.TMDB_API_KEY || "").trim();
    if (!serverTmdbKey) {
      return sendProxyResponse(res, 503, JSON.stringify({ ok: false, error: "TMDB proxy not configured" }));
    }

    const upstreamUrl = new URL(`${TMDB_API_BASE}/${subPath}`);
    if (upstreamUrl.origin !== TMDB_API_ORIGIN) {
      return sendProxyResponse(res, 403, JSON.stringify({ ok: false, error: "Invalid upstream target" }));
    }
    sanitizedParams.forEach((value, key) => {
      upstreamUrl.searchParams.set(key, value);
    });

    const isBearerV4 = serverTmdbKey.length > 45 && serverTmdbKey.includes(".");
    const upstreamHeaders = {
      Accept: "application/json",
      "User-Agent": "NeliPlay-TMDB-Proxy/1.0",
    };
    if (isBearerV4) {
      upstreamHeaders.Authorization = `Bearer ${serverTmdbKey}`;
    } else {
      upstreamUrl.searchParams.set("api_key", serverTmdbKey);
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), UPSTREAM_TIMEOUT_MS);
    try {
      const upstreamResp = await fetch(upstreamUrl.toString(), {
        method: "GET",
        headers: upstreamHeaders,
        signal: controller.signal,
      });

      const bodyText = await upstreamResp.text();
      if (!upstreamResp.ok) {
        const mappedStatus = upstreamResp.status === 404 ? 404 : upstreamResp.status === 429 ? 429 : 502;
        return sendProxyResponse(
          res,
          mappedStatus,
          JSON.stringify({ ok: false, error: `Upstream TMDB error (${upstreamResp.status})` })
        );
      }

      const ttlMs = resolveCacheTtlMs(subPath);
      putCachedBody(cacheKey, 200, bodyText, ttlMs);
      return sendProxyResponse(res, 200, bodyText, {
        "Cache-Control": `public, max-age=${Math.floor(ttlMs / 1000)}`,
        "X-Neli-Cache": "MISS",
      });
    } finally {
      clearTimeout(timer);
    }
  } catch (err) {
    const isTimeout = err && err.name === "AbortError";
    return sendProxyResponse(
      res,
      isTimeout ? 504 : 502,
      JSON.stringify({ ok: false, error: isTimeout ? "TMDB upstream timeout" : "TMDB proxy request failed" })
    );
  }
}

module.exports = {
  handleNeliTmdbProxy,
  isAllowedTmdbEndpoint,
  sanitizeTmdbQueryParams,
};
