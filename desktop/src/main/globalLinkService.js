const crypto = require("crypto");
const os = require("os");
const { APP_IDENTITY } = require("./platformConfig");

/**
 * Live-verified GLOBAL LINK AI DRIVER OpenAPI 3.1.0 endpoints
 * (verified from https://global-link-ai-driver.ai.studio/api/v1/openapi.json).
 */
const GLOBAL_LINK_ENDPOINTS = Object.freeze({
  HEALTH: "/api/v1/health",
  AUTH_ME: "/api/v1/auth/me",
  PERMISSIONS: "/api/v1/permissions",
  DISCOVERY: "/api/v1/discovery",
  TOOLS_REGISTRY: "/api/v1/tools/registry",
  TOOLS_EXECUTE: "/api/v1/tools/execute",
  AI_PROVIDERS: "/api/v1/ai/providers",
  AI_SETTINGS: "/api/v1/ai/settings",
  AI_COMMAND: "/api/v1/ai/command",
  CONVERSATIONS: "/api/v1/conversations",
  MEMORY: "/api/v1/memory",
  DEVICES: "/api/v1/devices",
  DEVICES_REGISTER: "/api/v1/devices/register",
  DEVICES_HEARTBEAT: "/api/v1/devices/heartbeat",
  DEVICES_PAIR_ISSUE: "/api/v1/devices/pair/issue",
  DEVICES_PAIR_CONFIRM: "/api/v1/devices/pair/confirm",
  NELIPLAY_COMMANDS: "/api/v1/neliplay/commands",
  COMMANDS_PREFIX: "/api/v1/commands",
});

const NELI_AI_PERSONALITY_MODES = Object.freeze({
  friendly: {
    id: "friendly",
    label: "Friendly",
    instruction:
      "Respond as Neli AI in Friendly mode: warm, conversational, encouraging, and helpful for NeliPlay movies, series, Live TV, and everyday questions.",
  },
  business_focus: {
    id: "business_focus",
    label: "Business & Focus",
    instruction:
      "Respond as Neli AI in Business & Focus mode: concise, structured, productivity-oriented, and action-first with clear bullet points and zero fluff.",
  },
  study_notebook: {
    id: "study_notebook",
    label: "Study / Notebook",
    instruction:
      "Respond as Neli AI in Study / Notebook mode: clear educational breakdowns, numbered steps, key takeaways, and follow-up review prompts.",
  },
});

const SERVICE_OWNERSHIP_MAP = Object.freeze([
  {
    capability: "AI Reasoning, Shared Memory & Tool Orchestration",
    primaryProvider: "GLOBAL LINK AI DRIVER",
    fallbackProvider: "None (explicit error state)",
    status: "migrated",
  },
  {
    capability: "Cross-Device Pairing & Remote Commands (GLP v1.0)",
    primaryProvider: "GLOBAL LINK AI DRIVER",
    fallbackProvider: "None",
    status: "migrated",
  },
  {
    capability: "User Accounts, Auth & Subscriptions",
    primaryProvider: "Firebase Auth & Realtime Database (Existing)",
    fallbackProvider: "Existing NeliPlay Payment Backend",
    status: "preserved_existing",
  },
  {
    capability: "Catalog & Live TV Streams",
    primaryProvider: "Cloudflare catalog.json & GitHub channels.json (Existing)",
    fallbackProvider: "Bundled offline catalog (Progressive GLOBAL LINK ready)",
    status: "progressive_dual_ready",
  },
  {
    capability: "Movies & Series Discovery / Search",
    primaryProvider: "GLOBAL LINK Integration Action (when active) -> Existing Catalog/TMDB",
    fallbackProvider: "Existing NeliPlay Catalog & TMDB API",
    status: "progressive_dual_ready",
  },
  {
    capability: "Offline Downloads & Watch History",
    primaryProvider: "Local Desktop DownloadManager & SecureStore (Existing)",
    fallbackProvider: "Local filesystem",
    status: "preserved_existing",
  },
]);

function scrubSecrets(raw) {
  if (raw == null) return "";
  return String(raw)
    .replace(/Bearer\s+[A-Za-z0-9._-]+/gi, "Bearer [REDACTED]")
    .replace(/glc_[A-Za-z0-9._-]+/gi, "glc_[REDACTED]");
}

function normalizeBaseUrl(rawUrl) {
  const trimmed = String(rawUrl || "").trim().replace(/\/+$/, "");
  if (!trimmed) return APP_IDENTITY.globalLinkBaseUrl;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== "https:" && parsed.hostname !== "localhost" && parsed.hostname !== "127.0.0.1") {
      return APP_IDENTITY.globalLinkBaseUrl;
    }
    return trimmed;
  } catch {
    return APP_IDENTITY.globalLinkBaseUrl;
  }
}

function resolveClientToken(explicitToken) {
  const candidate = String(
    explicitToken !== undefined ? explicitToken : process.env.GLOBAL_LINK_CLIENT_TOKEN || ""
  ).trim();
  if (!candidate || candidate === "YOUR_GLOBAL_LINK_CLIENT_TOKEN" || candidate.includes("YOUR_")) {
    return "";
  }
  return candidate;
}

function createGlobalLinkService({
  store = null,
  catalogService = null,
  fetchImpl = globalThis.fetch,
  baseUrl,
  clientToken,
} = {}) {
  const resolvedBaseUrl = normalizeBaseUrl(baseUrl || process.env.GLOBAL_LINK_BASE_URL || APP_IDENTITY.globalLinkBaseUrl);
  let cachedCapabilities = null;

  function getToken() {
    return resolveClientToken(clientToken);
  }

  function isConfigured() {
    return getToken().length > 0;
  }

  function getOrCreateDesktopDeviceId() {
    try {
      const settings = store?.getSettings?.() || {};
      if (settings.globalLinkDeviceId && typeof settings.globalLinkDeviceId === "string") {
        return settings.globalLinkDeviceId;
      }
      const created = `neliplay_win_${crypto.randomBytes(6).toString("hex")}`;
      store?.updateSettings?.({ globalLinkDeviceId: created });
      return created;
    } catch {
      return `neliplay_win_${os.hostname().replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 16) || "pc"}`;
    }
  }

  function buildWebSocketUrl(deviceId = getOrCreateDesktopDeviceId()) {
    const wsBase = resolvedBaseUrl.startsWith("https://")
      ? `wss://${resolvedBaseUrl.slice("https://".length)}`
      : resolvedBaseUrl.startsWith("http://")
        ? `ws://${resolvedBaseUrl.slice("http://".length)}`
        : `wss://${resolvedBaseUrl}`;
    return `${wsBase}/ws?device_id=${encodeURIComponent(deviceId)}`;
  }

  async function request(method, routePath, { body = undefined, requireAuth = true } = {}) {
    if (typeof fetchImpl !== "function") {
      return { ok: false, status: 0, error: "Fetch runtime is unavailable." };
    }
    const token = getToken();
    if (requireAuth && !token) {
      return {
        ok: false,
        status: 401,
        error: "GLOBAL_LINK_CLIENT_TOKEN is not configured in environment secrets.",
      };
    }

    const headers = {
      Accept: "application/json",
      "X-NeliPlay-Platform": "windows",
      "X-NeliPlay-Version": APP_IDENTITY.version,
    };
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }
    if (body !== undefined) {
      headers["Content-Type"] = "application/json";
    }

    try {
      const res = await fetchImpl(`${resolvedBaseUrl}${routePath}`, {
        method,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined,
      });
      const text = await res.text();
      let parsed = null;
      if (text) {
        try {
          parsed = JSON.parse(text);
        } catch {
          parsed = { raw: scrubSecrets(text.slice(0, 300)) };
        }
      }
      if (!res.ok) {
        const msg = scrubSecrets(
          parsed?.detail || parsed?.error || parsed?.message || `HTTP ${res.status}`
        );
        return { ok: false, status: res.status, error: msg, data: parsed };
      }
      return { ok: true, status: res.status, data: parsed };
    } catch (err) {
      return {
        ok: false,
        status: 0,
        error: scrubSecrets(err?.message || "Could not connect to GLOBAL LINK AI DRIVER."),
      };
    }
  }

  async function getHealth() {
    return request("GET", GLOBAL_LINK_ENDPOINTS.HEALTH, { requireAuth: false });
  }

  async function getAuthMe() {
    return request("GET", GLOBAL_LINK_ENDPOINTS.AUTH_ME, { requireAuth: true });
  }

  async function discoverCapabilities({ forceRefresh = false } = {}) {
    if (cachedCapabilities && !forceRefresh) {
      return { ok: true, status: 200, data: cachedCapabilities };
    }
    const [discRes, toolsRes] = await Promise.all([
      request("GET", GLOBAL_LINK_ENDPOINTS.DISCOVERY, { requireAuth: true }),
      request("GET", GLOBAL_LINK_ENDPOINTS.TOOLS_REGISTRY, { requireAuth: true }),
    ]);
    if (!discRes.ok && !toolsRes.ok) {
      return {
        ok: false,
        status: discRes.status || toolsRes.status,
        error: discRes.error || toolsRes.error || "Discovery failed",
      };
    }
    const rawTools = Array.isArray(toolsRes.data?.tools)
      ? toolsRes.data.tools
      : Array.isArray(toolsRes.data)
        ? toolsRes.data
        : [];
    const rawIntegrations = Array.isArray(discRes.data?.integrations)
      ? discRes.data.integrations
      : [];
    cachedCapabilities = {
      protocol: discRes.data?.protocol || "glp/1.0",
      integrations: rawIntegrations,
      tools: rawTools,
      discoveredAt: Date.now(),
    };
    return { ok: true, status: 200, data: cachedCapabilities };
  }

  function findIntegrationAction(integrationHint, actionHint) {
    if (!cachedCapabilities) return null;
    const iHint = String(integrationHint || "").toLowerCase();
    const aHint = String(actionHint || "").toLowerCase();
    for (const tool of cachedCapabilities.tools || []) {
      const id = String(tool.integration_id || tool.integration || "").toLowerCase();
      const action = String(tool.action_id || tool.name || tool.id || "").toLowerCase();
      if (id.includes(iHint) && (!aHint || action.includes(aHint))) {
        return {
          integration_id: tool.integration_id || tool.integration,
          action_id: tool.action_id || tool.name || tool.id,
        };
      }
    }
    return null;
  }

  async function executeTool({ kind = "integration_action", integrationId, actionId, params = {}, approved = true }) {
    return request("POST", GLOBAL_LINK_ENDPOINTS.TOOLS_EXECUTE, {
      requireAuth: true,
      body: {
        kind,
        integration_id: integrationId,
        action_id: actionId,
        params,
        approved,
      },
    });
  }

  async function sendAiCommand({
    text,
    conversationId = null,
    personalityMode = "friendly",
    context = {},
  }) {
    const cleanText = String(text || "").trim();
    if (!cleanText) {
      return { ok: false, status: 400, error: "Command text cannot be empty." };
    }
    const mode = NELI_AI_PERSONALITY_MODES[personalityMode] || NELI_AI_PERSONALITY_MODES.friendly;
    const payload = {
      command: cleanText,
      text: cleanText,
      conversation_id: conversationId || undefined,
      source: "neliplay_desktop",
      device_id: getOrCreateDesktopDeviceId(),
      personality_mode: mode.id,
      system_hint: mode.instruction,
      context: {
        app: "NeliPlay",
        platform: "windows",
        version: APP_IDENTITY.version,
        personality_mode: mode.id,
        ...context,
      },
    };
    return request("POST", GLOBAL_LINK_ENDPOINTS.AI_COMMAND, {
      requireAuth: true,
      body: payload,
    });
  }

  async function listConversations() {
    return request("GET", GLOBAL_LINK_ENDPOINTS.CONVERSATIONS, { requireAuth: true });
  }

  async function createConversation({ title = "Neli AI Desktop" } = {}) {
    return request("POST", GLOBAL_LINK_ENDPOINTS.CONVERSATIONS, {
      requireAuth: true,
      body: { title, source: "neliplay_desktop" },
    });
  }

  async function getConversation(conversationId) {
    return request(
      "GET",
      `${GLOBAL_LINK_ENDPOINTS.CONVERSATIONS}/${encodeURIComponent(conversationId)}`,
      { requireAuth: true }
    );
  }

  async function registerDesktopDevice() {
    const deviceId = getOrCreateDesktopDeviceId();
    return request("POST", GLOBAL_LINK_ENDPOINTS.DEVICES_REGISTER, {
      requireAuth: true,
      body: {
        device_id: deviceId,
        name: `NeliPlay Desktop (${os.hostname()})`,
        platform: "windows",
        protocol: "glp/1.0",
        capabilities: [
          "playback_control",
          "search_catalog",
          "open_live_tv",
          "get_downloads_status",
          "get_watch_history",
        ],
      },
    });
  }

  async function sendHeartbeat() {
    return request("POST", GLOBAL_LINK_ENDPOINTS.DEVICES_HEARTBEAT, {
      requireAuth: true,
      body: {
        device_id: getOrCreateDesktopDeviceId(),
        status: "online",
        platform: "windows",
      },
    });
  }

  async function issuePairingQr() {
    return request("POST", GLOBAL_LINK_ENDPOINTS.DEVICES_PAIR_ISSUE, {
      requireAuth: true,
      body: {
        device_id: getOrCreateDesktopDeviceId(),
        device_name: `NeliPlay Desktop (${os.hostname()})`,
        platform: "windows",
      },
    });
  }

  async function confirmPairing({ code, pairingToken }) {
    return request("POST", GLOBAL_LINK_ENDPOINTS.DEVICES_PAIR_CONFIRM, {
      requireAuth: true,
      body: {
        code: code || undefined,
        pairing_token: pairingToken || undefined,
        device_id: getOrCreateDesktopDeviceId(),
      },
    });
  }

  async function unpairDevice(deviceId = getOrCreateDesktopDeviceId()) {
    return request(
      "POST",
      `${GLOBAL_LINK_ENDPOINTS.DEVICES}/${encodeURIComponent(deviceId)}/unpair`,
      { requireAuth: true, body: {} }
    );
  }

  async function acknowledgeCommand(commandId) {
    return request(
      "POST",
      `${GLOBAL_LINK_ENDPOINTS.COMMANDS_PREFIX}/${encodeURIComponent(commandId)}/ack`,
      {
        requireAuth: true,
        body: {
          device_id: getOrCreateDesktopDeviceId(),
          status: "acknowledged",
        },
      }
    );
  }

  async function reportCommandResult(commandId, { ok, message = "", data = null }) {
    return request(
      "POST",
      `${GLOBAL_LINK_ENDPOINTS.COMMANDS_PREFIX}/${encodeURIComponent(commandId)}/result`,
      {
        requireAuth: true,
        body: {
          device_id: getOrCreateDesktopDeviceId(),
          ok: Boolean(ok),
          status: ok ? "completed" : "failed",
          message: scrubSecrets(message),
          result: data,
        },
      }
    );
  }

  /**
   * Progressive MovieService gateway for Desktop:
   * - Routes through GLOBAL LINK ONLY when an active TMDB/movie integration action is discovered.
   * - Otherwise falls back cleanly to NeliPlay's existing catalogService with transparent provider tagging.
   */
  async function searchMoviesProgressive({ query, fallbackSearchFn } = {}) {
    const cleanQuery = String(query || "").trim();
    if (!cleanQuery) {
      return { ok: true, provider: "none", items: [] };
    }

    if (isConfigured()) {
      if (!cachedCapabilities) {
        await discoverCapabilities();
      }
      const action = findIntegrationAction("tmdb", "search") || findIntegrationAction("movie", "search");
      if (action) {
        const execRes = await executeTool({
          kind: "integration_action",
          integrationId: action.integration_id,
          actionId: action.action_id,
          params: { query: cleanQuery },
          approved: true,
        });
        const remoteItems = Array.isArray(execRes.data?.results)
          ? execRes.data.results
          : Array.isArray(execRes.data?.items)
            ? execRes.data.items
            : null;
        if (execRes.ok && remoteItems) {
          return {
            ok: true,
            provider: "global_link",
            items: remoteItems,
          };
        }
      }
    }

    const searchFn =
      typeof fallbackSearchFn === "function"
        ? fallbackSearchFn
        : catalogService?.searchCatalog
          ? (q) => catalogService.searchCatalog({ query: q })
          : null;

    if (searchFn) {
      const localRes = await searchFn(cleanQuery);
      const items = Array.isArray(localRes)
        ? localRes
        : Array.isArray(localRes?.items)
          ? localRes.items
          : Array.isArray(localRes?.results)
            ? localRes.results
            : [];
      return {
        ok: true,
        provider: "existing_catalog_fallback",
        items,
      };
    }

    return {
      ok: false,
      provider: "unavailable",
      items: [],
      error: "No movie provider available.",
    };
  }

  function getStatusSummary() {
    return {
      baseUrl: resolvedBaseUrl,
      openApiUrl: APP_IDENTITY.globalLinkOpenApiUrl,
      configured: isConfigured(),
      deviceId: getOrCreateDesktopDeviceId(),
      webSocketUrl: buildWebSocketUrl(),
      personalityModes: Object.values(NELI_AI_PERSONALITY_MODES).map(({ id, label }) => ({ id, label })),
      serviceOwnership: SERVICE_OWNERSHIP_MAP,
    };
  }

  return {
    getStatusSummary,
    getServiceOwnershipMap: () => SERVICE_OWNERSHIP_MAP,
    isConfigured,
    getOrCreateDesktopDeviceId,
    buildWebSocketUrl,
    getHealth,
    getAuthMe,
    discoverCapabilities,
    executeTool,
    sendAiCommand,
    listConversations,
    createConversation,
    getConversation,
    registerDesktopDevice,
    sendHeartbeat,
    issuePairingQr,
    confirmPairing,
    unpairDevice,
    acknowledgeCommand,
    reportCommandResult,
    searchMoviesProgressive,
  };
}

module.exports = {
  GLOBAL_LINK_ENDPOINTS,
  NELI_AI_PERSONALITY_MODES,
  SERVICE_OWNERSHIP_MAP,
  scrubSecrets,
  createGlobalLinkService,
};
