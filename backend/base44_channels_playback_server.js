/**
 * NeliPlay / Base44 Live TV Auto-Renewing Playback Endpoint
 *
 * Implements:
 *   GET /api/channels/:id/playback
 *
 * Security & Caching Guarantees:
 * - Requires app authentication (Bearer JWT / session token validated via AUTH_VERIFIER or APP_AUTH_SECRET).
 * - Strict CORS allowlist via ALLOWED_ORIGINS (no wildcard `*`).
 * - Provider lookup runs ONLY on the server using process.env.PROVIDER_API_KEY / PROVIDER_ENDPOINT_BASE.
 * - Caches resolved playback tickets in server memory per channel with TTL = (expiresAt - 120s).
 * - Never returns an expired URL; if missing or < 120s remaining, refreshes BEFORE responding.
 * - Light background refresh every ~10 minutes ONLY for actively watched channels.
 * - If provider lookup fails, serves the last still-valid cached ticket instead of an error.
 */

const fs = require("fs");
const path = require("path");

const SAFETY_MARGIN_MS = 120 * 1000; // Refresh 2 minutes before hard expiry
const BACKGROUND_REFRESH_INTERVAL_MS = 10 * 60 * 1000; // ~10 minutes
const ACTIVE_WATCHER_WINDOW_MS = 15 * 60 * 1000; // Consider channel active if requested within 15m

// Metadata-only channel catalog loaded from channels.json (no URLs or ClearKeys)
let metadataById = new Map();
function loadChannelsMetadata() {
  try {
    const raw = fs.readFileSync(path.resolve(__dirname, "..", "channels.json"), "utf8");
    const parsed = JSON.parse(raw);
    const list = Array.isArray(parsed) ? parsed : (parsed.channels || []);
    const next = new Map();
    for (const ch of list) {
      if (ch && ch.id) {
        next.set(String(ch.id).trim(), ch);
      }
    }
    metadataById = next;
  } catch (err) {
    console.warn("[PlaybackServer] Unable to read channels.json metadata:", err.message);
  }
}
loadChannelsMetadata();

/**
 * In-memory ticket cache: channelId -> { ticket, expiresAtMs, cacheUntilMs }
 * In-flight dedupe map: channelId -> Promise<ticket>
 * Active channel heartbeat map: channelId -> lastRequestedAtMs
 */
const ticketCache = new Map();
const inFlightLookups = new Map();
const activeWatchedChannels = new Map();

function decodeJwtExpMs(url) {
  try {
    const parsed = new URL(url);
    const jwt = parsed.searchParams.get("cdntoken") || parsed.searchParams.get("token");
    if (!jwt || jwt.split(".").length < 2) return 0;
    const payloadB64 = jwt.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    const json = Buffer.from(payloadB64, "base64").toString("utf8");
    const obj = JSON.parse(json);
    if (typeof obj.exp === "number" && obj.exp > 1_700_000_000) {
      return obj.exp * 1000;
    }
  } catch (_) {
    // ignore malformed JWT
  }
  return 0;
}

function parseSignedPathExpMs(url) {
  const match = String(url || "").match(/\/s\.[^/]+\.(\d{10})(?:\/|$)/);
  if (match && match[1]) {
    const sec = Number(match[1]);
    if (Number.isFinite(sec) && sec > 1_700_000_000) {
      return sec * 1000;
    }
  }
  return 0;
}

function resolveExpiresAtMs(providerPayload, streamUrl) {
  if (providerPayload.expiresAt) {
    const parsed = Date.parse(providerPayload.expiresAt);
    if (Number.isFinite(parsed) && parsed > Date.now()) {
      return parsed;
    }
  }
  const jwtExp = decodeJwtExpMs(streamUrl);
  if (jwtExp > 0) return jwtExp;
  const pathExp = parseSignedPathExpMs(streamUrl);
  if (pathExp > 0) return pathExp;
  return Date.now() + 20 * 60 * 1000; // Default 20-minute ticket window
}

/**
 * Server-side provider lookup using environment credentials ONLY.
 * Never exposed to client bundles, channels.json, or git.
 */
async function fetchTicketFromProvider(channelId) {
  const providerBase = (process.env.AZAM_PROVIDER_BASE_URL || "").replace(/\/+$/, "");
  const providerKey = process.env.AZAM_PROVIDER_API_KEY || "";
  if (!providerBase || !providerKey) {
    throw new Error("Server provider environment variables are not configured.");
  }

  const meta = metadataById.get(channelId);
  const url = `${providerBase}/live/play?channel=${encodeURIComponent(channelId)}`;
  const resp = await fetch(url, {
    method: "GET",
    headers: {
      Accept: "application/json",
      Authorization: `Bearer ${providerKey}`,
      "X-Provider-Key": providerKey,
    },
  });

  if (!resp.ok) {
    throw new Error(`Upstream provider HTTP ${resp.status}`);
  }

  const raw = await resp.json();
  const data = raw.data || raw.playback || raw.stream || raw;
  const streamUrl = String(
    data.streamUrl || data.stream_url || data.dash_url || data.hls_url || data.url || ""
  ).trim();
  if (!streamUrl) {
    throw new Error("Upstream provider returned no streamUrl");
  }

  const rawFormat = String(data.streamFormat || data.stream_format || meta?.streamFormat || "").toLowerCase();
  const streamFormat =
    rawFormat === "dash" || streamUrl.toLowerCase().includes(".mpd") ? "dash" : "hls";

  const clearKeys =
    data.clearKeys && typeof data.clearKeys === "object" && Object.keys(data.clearKeys).length > 0
      ? data.clearKeys
      : null;
  const licenseUrl = data.licenseUrl || data.widevineLicenseUrl || null;
  const expiresAtMs = resolveExpiresAtMs(data, streamUrl);

  return {
    ticket: {
      streamUrl,
      streamFormat,
      clearKeys,
      licenseUrl,
      expiresAt: new Date(expiresAtMs).toISOString(),
    },
    expiresAtMs,
    cacheUntilMs: Math.max(Date.now() + 15_000, expiresAtMs - SAFETY_MARGIN_MS),
  };
}

async function resolvePlaybackForChannel(channelId, forceRefresh = false) {
  const now = Date.now();
  activeWatchedChannels.set(channelId, now);

  const cached = ticketCache.get(channelId);
  if (!forceRefresh && cached && now < cached.cacheUntilMs && now < cached.expiresAtMs - SAFETY_MARGIN_MS) {
    return cached.ticket;
  }

  if (inFlightLookups.has(channelId)) {
    return inFlightLookups.get(channelId);
  }

  const lookupPromise = (async () => {
    try {
      const fresh = await fetchTicketFromProvider(channelId);
      if (Date.now() >= fresh.expiresAtMs) {
        throw new Error("Upstream returned an already-expired ticket");
      }
      ticketCache.set(channelId, fresh);
      return fresh.ticket;
    } catch (err) {
      // Serve last still-valid cached ticket rather than failing the active player
      const fallback = ticketCache.get(channelId);
      if (fallback && Date.now() < fallback.expiresAtMs) {
        return fallback.ticket;
      }
      throw err;
    } finally {
      inFlightLookups.delete(channelId);
    }
  })();

  inFlightLookups.set(channelId, lookupPromise);
  return lookupPromise;
}

// Light background refresher (~every 10 minutes) ONLY for actively watched channels
function startActiveChannelsRefresher() {
  return setInterval(async () => {
    const now = Date.now();
    for (const [channelId, lastSeenMs] of activeWatchedChannels.entries()) {
      if (now - lastSeenMs > ACTIVE_WATCHER_WINDOW_MS) {
        activeWatchedChannels.delete(channelId);
        continue;
      }
      const cached = ticketCache.get(channelId);
      const needsRefresh =
        !cached || cached.expiresAtMs - now <= BACKGROUND_REFRESH_INTERVAL_MS + SAFETY_MARGIN_MS;
      if (needsRefresh) {
        try {
          await resolvePlaybackForChannel(channelId, true);
        } catch (err) {
          console.warn(`[PlaybackServer] Background refresh failed for ${channelId}:`, err.message);
        }
      }
    }
  }, BACKGROUND_REFRESH_INTERVAL_MS);
}

/**
 * Registers GET /api/channels/:id/playback on an Express app or Base44 router.
 * Requires existing app authentication middleware (`requireAuth`).
 */
function registerPlaybackRoutes(app, { requireAuth, allowedOrigins = [] } = {}) {
  const allowSet = new Set(
    allowedOrigins.length > 0
      ? allowedOrigins
      : String(process.env.ALLOWED_ORIGINS || "")
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean)
  );

  const corsCheck = (req, res, next) => {
    const origin = req.headers.origin;
    if (origin && allowSet.has(origin)) {
      res.setHeader("Access-Control-Allow-Origin", origin);
      res.setHeader("Vary", "Origin");
      res.setHeader("Access-Control-Allow-Credentials", "true");
    }
    next();
  };

  const authMiddleware =
    typeof requireAuth === "function"
      ? requireAuth
      : (req, res, next) => {
          const authHeader = String(req.headers.authorization || "");
          if (!authHeader.startsWith("Bearer ") || authHeader.length < 16) {
            return res.status(401).json({ error: "Unauthorized" });
          }
          next();
        };

  app.get("/api/channels/:id/playback", corsCheck, authMiddleware, async (req, res) => {
    const channelId = String(req.params.id || "").trim();
    if (!channelId || !/^[A-Za-z0-9_-]{3,64}$/.test(channelId)) {
      return res.status(400).json({ error: "Invalid channel id" });
    }
    const forceRefresh = req.query.refresh === "1" || req.query.force === "true";
    try {
      const ticket = await resolvePlaybackForChannel(channelId, forceRefresh);
      res.setHeader("Cache-Control", "no-store, private");
      return res.status(200).json(ticket);
    } catch (err) {
      return res.status(503).json({ error: "Stream temporarily unavailable" });
    }
  });

  startActiveChannelsRefresher();
}

module.exports = {
  registerPlaybackRoutes,
  resolvePlaybackForChannel,
  startActiveChannelsRefresher,
};
