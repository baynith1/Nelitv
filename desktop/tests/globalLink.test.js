const test = require("node:test");
const assert = require("node:assert/strict");
const { APP_IDENTITY } = require("../src/main/platformConfig");
const {
  GLOBAL_LINK_ENDPOINTS,
  NELI_AI_PERSONALITY_MODES,
  SERVICE_OWNERSHIP_MAP,
  scrubSecrets,
  createGlobalLinkService,
} = require("../src/main/globalLinkService");

test("1. Desktop GLOBAL LINK config, verified OpenAPI paths & secret scrubbing", () => {
  assert.equal(APP_IDENTITY.globalLinkBaseUrl, "https://global-link-ai-driver.ai.studio");
  assert.equal(
    APP_IDENTITY.globalLinkOpenApiUrl,
    "https://global-link-ai-driver.ai.studio/api/v1/openapi.json"
  );
  assert.equal(GLOBAL_LINK_ENDPOINTS.HEALTH, "/api/v1/health");
  assert.equal(GLOBAL_LINK_ENDPOINTS.AI_COMMAND, "/api/v1/ai/command");
  assert.equal(GLOBAL_LINK_ENDPOINTS.DEVICES_PAIR_ISSUE, "/api/v1/devices/pair/issue");

  const raw = "Failed with Authorization: Bearer glc_supersecret123 and glc_othersecret";
  const scrubbed = scrubSecrets(raw);
  assert.ok(!scrubbed.includes("glc_supersecret123"));
  assert.ok(!scrubbed.includes("glc_othersecret"));
  assert.ok(scrubbed.includes("[REDACTED]"));

  // Existing Firebase, Cloudflare Catalog, and Downloads responsibilities are explicitly preserved
  assert.ok(SERVICE_OWNERSHIP_MAP.some((e) => e.primaryProvider.includes("Firebase")));
  assert.ok(SERVICE_OWNERSHIP_MAP.some((e) => e.primaryProvider.includes("Cloudflare")));
});

test("2. Desktop Neli AI personality modes, auth headers, safe WS URL & device pairing", async () => {
  const seenCalls = [];
  const token = "glc_desktop_test_token_12345";

  const mockFetch = async (url, init = {}) => {
    seenCalls.push({ url, method: init.method, headers: init.headers, body: init.body });
    const pathname = new URL(url).pathname;

    if (pathname === GLOBAL_LINK_ENDPOINTS.HEALTH) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ ok: true, service: "global-link-ai-driver", protocol: "glp/1.0" }),
      };
    }
    if (init.headers?.Authorization !== `Bearer ${token}`) {
      return {
        ok: false,
        status: 401,
        text: async () => JSON.stringify({ detail: "Unauthorized" }),
      };
    }
    if (pathname === GLOBAL_LINK_ENDPOINTS.AI_COMMAND) {
      const parsed = JSON.parse(init.body || "{}");
      return {
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            ok: true,
            conversation_id: "conv_pc_001",
            reply: `[${parsed.personality_mode}] Desktop reply for: ${parsed.text}`,
          }),
      };
    }
    if (pathname === GLOBAL_LINK_ENDPOINTS.DEVICES_REGISTER) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ device: { id: "neliplay_win_abc", platform: "windows" } }),
      };
    }
    if (pathname === GLOBAL_LINK_ENDPOINTS.DEVICES_PAIR_ISSUE) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ pairing_code: "654321", qr_payload: "globallink://pair?code=654321" }),
      };
    }
    if (pathname.endsWith("/unpair")) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ unpaired: true }),
      };
    }
    return { ok: false, status: 404, text: async () => JSON.stringify({ detail: "Not found" }) };
  };

  const svc = createGlobalLinkService({
    baseUrl: "https://global-link-ai-driver.ai.studio",
    clientToken: token,
    fetchImpl: mockFetch,
  });

  const wsUrl = svc.buildWebSocketUrl("neliplay_win_abc");
  assert.equal(wsUrl, "wss://global-link-ai-driver.ai.studio/ws?device_id=neliplay_win_abc");
  assert.ok(!wsUrl.includes(token), "Client token must NEVER appear in WebSocket URL");

  const health = await svc.getHealth();
  assert.equal(health.ok, true);
  assert.equal(health.data.service, "global-link-ai-driver");

  // All 3 personality modes
  for (const modeId of Object.keys(NELI_AI_PERSONALITY_MODES)) {
    const res = await svc.sendAiCommand({ text: "Recommend a Swahili thriller", personalityMode: modeId });
    assert.equal(res.ok, true);
    assert.ok(res.data.reply.includes(`[${modeId}]`));
  }

  const reg = await svc.registerDesktopDevice();
  assert.equal(reg.ok, true);

  const qr = await svc.issuePairingQr();
  assert.equal(qr.ok, true);
  assert.equal(qr.data.pairing_code, "654321");

  const unpair = await svc.unpairDevice("neliplay_win_abc");
  assert.equal(unpair.ok, true);
  assert.ok(seenCalls.some((c) => c.method === "POST" && c.url.endsWith("/api/v1/devices/neliplay_win_abc/unpair")));
});

test("3. Desktop progressive MovieService gateway routes to GLOBAL LINK when active and falls back safely otherwise", async () => {
  const token = "glc_desktop_prog_token";
  let advertiseTmdb = false;

  const mockFetch = async (url) => {
    const pathname = new URL(url).pathname;
    if (pathname === GLOBAL_LINK_ENDPOINTS.DISCOVERY) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ protocol: "glp/1.0", integrations: advertiseTmdb ? [{ id: "tmdb" }] : [] }),
      };
    }
    if (pathname === GLOBAL_LINK_ENDPOINTS.TOOLS_REGISTRY) {
      return {
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            tools: advertiseTmdb
              ? [{ integration_id: "tmdb", action_id: "search_movies", name: "tmdb.search_movies" }]
              : [],
          }),
      };
    }
    if (pathname === GLOBAL_LINK_ENDPOINTS.TOOLS_EXECUTE) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ results: [{ id: "gl_1", title: "Zanzibar (GLOBAL LINK)" }] }),
      };
    }
    return { ok: false, status: 404, text: async () => "{}" };
  };

  const svc = createGlobalLinkService({
    baseUrl: "https://global-link-ai-driver.ai.studio",
    clientToken: token,
    fetchImpl: mockFetch,
  });

  // Case A: GLOBAL LINK does not advertise TMDB yet -> transparently falls back to existing NeliPlay catalog
  const fallbackRes = await svc.searchMoviesProgressive({
    query: "Zanzibar",
    fallbackSearchFn: async () => [{ id: "local_1", title: "Mission Zanzibar (Existing Catalog)" }],
  });
  assert.equal(fallbackRes.ok, true);
  assert.equal(fallbackRes.provider, "existing_catalog_fallback");
  assert.equal(fallbackRes.items[0].id, "local_1");

  // Case B: GLOBAL LINK advertises active TMDB integration -> routes through GLOBAL LINK primary
  advertiseTmdb = true;
  await svc.discoverCapabilities({ forceRefresh: true });
  const glRes = await svc.searchMoviesProgressive({
    query: "Zanzibar",
    fallbackSearchFn: async () => [{ id: "local_1", title: "Mission Zanzibar (Existing Catalog)" }],
  });
  assert.equal(glRes.ok, true);
  assert.equal(glRes.provider, "global_link");
  assert.equal(glRes.items[0].id, "gl_1");

  // Case C: Missing token returns honest 401 without crashing or leaking anything
  const unconfiguredSvc = createGlobalLinkService({
    baseUrl: "https://global-link-ai-driver.ai.studio",
    clientToken: "",
    fetchImpl: mockFetch,
  });
  const unauthRes = await unconfiguredSvc.sendAiCommand({ text: "Hello" });
  assert.equal(unauthRes.ok, false);
  assert.equal(unauthRes.status, 401);
});
