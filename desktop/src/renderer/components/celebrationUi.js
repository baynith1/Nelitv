import { el, svgIcon, safeImageUrl } from "../utils/dom.js";

const THEME_PALETTES = Object.freeze({
  default: { label: "Original NeliPlay", badge: "", accent: "#ff2e7e", secondary: "#ff8a00", particles: [] },
  christmas: { label: "Christmas", badge: "❄", accent: "#dc2626", secondary: "#facc15", particles: ["#ffffff", "#fde047", "#ef4444", "#22c55e"] },
  new_year: { label: "New Year", badge: "✦", accent: "#facc15", secondary: "#a855f7", particles: ["#facc15", "#f472b6", "#38bdf8", "#a855f7"] },
  eid: { label: "Eid Mubarak", badge: "☾", accent: "#10b981", secondary: "#facc15", particles: ["#fde047", "#10b981", "#fef08a"] },
  ramadan: { label: "Ramadan", badge: "☾", accent: "#059669", secondary: "#fbbf24", particles: ["#fbbf24", "#34d399", "#fef3c7"] },
  easter: { label: "Easter", badge: "✿", accent: "#a855f7", secondary: "#f472b6", particles: ["#e9d5ff", "#fbcfe8", "#fef08a"] },
  valentines: { label: "Valentine's", badge: "♥", accent: "#f43f5e", secondary: "#fb7185", particles: ["#fb7185", "#f43f5e", "#fda4af"] },
  tz_national: { label: "Tanzania", badge: "★", accent: "#0ea5e9", secondary: "#22c55e", particles: ["#22c55e", "#facc15", "#0ea5e9"] },
  ke_national: { label: "Kenya", badge: "★", accent: "#dc2626", secondary: "#16a34a", particles: ["#dc2626", "#16a34a", "#ffffff"] },
  ug_national: { label: "Uganda", badge: "★", accent: "#eab308", secondary: "#dc2626", particles: ["#eab308", "#dc2626", "#f8fafc"] },
  africa_day: { label: "Africa Day", badge: "✦", accent: "#f59e0b", secondary: "#16a34a", particles: ["#f59e0b", "#16a34a", "#dc2626"] },
  diwali: { label: "Diwali", badge: "✦", accent: "#f97316", secondary: "#facc15", particles: ["#facc15", "#f97316", "#ec4899"] },
  lunar_ny: { label: "Lunar New Year", badge: "✦", accent: "#dc2626", secondary: "#facc15", particles: ["#ef4444", "#facc15", "#fb923c"] },
  thanksgiving: { label: "Thanksgiving", badge: "✦", accent: "#d97706", secondary: "#f59e0b", particles: ["#f59e0b", "#ea580c", "#fde047"] },
  national_gold: { label: "National Day", badge: "★", accent: "#f59e0b", secondary: "#38bdf8", particles: ["#facc15", "#38bdf8", "#f472b6"] },
});

let activeParticleFrame = null;
let activeParticleTheme = "default";
let activeVisibilityHandler = null;

function stopFestiveParticles() {
  if (activeParticleFrame !== null) {
    cancelAnimationFrame(activeParticleFrame);
    activeParticleFrame = null;
  }
  if (activeVisibilityHandler) {
    document.removeEventListener("visibilitychange", activeVisibilityHandler);
    activeVisibilityHandler = null;
  }
  const existing = document.getElementById("festive-particles-canvas");
  if (existing) existing.remove();
  activeParticleTheme = "default";
}

/**
 * Applies or automatically restores the NeliPlay Desktop festive theme & non-blocking particles.
 * When effectiveThemeId === "default", strips all festive attributes & canvas so 100% original branding is restored.
 */
export function applyFestiveDesktopTheme(celebrationState) {
  const themeId = celebrationState?.effectiveThemeId || "default";
  const animationsAllowed =
    celebrationState?.preferences?.festiveAnimationsEnabled !== false &&
    !(window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches);

  if (themeId === "default") {
    document.documentElement.removeAttribute("data-celebration-theme");
    stopFestiveParticles();
    return;
  }

  document.documentElement.setAttribute("data-celebration-theme", themeId);

  if (!animationsAllowed) {
    stopFestiveParticles();
    return;
  }

  if (activeParticleTheme === themeId && document.getElementById("festive-particles-canvas")) {
    return;
  }

  stopFestiveParticles();
  activeParticleTheme = themeId;
  const palette = THEME_PALETTES[themeId] || THEME_PALETTES.christmas;
  const colors = palette.particles.length > 0 ? palette.particles : ["#fde047", "#ffffff"];

  const canvas = document.createElement("canvas");
  canvas.id = "festive-particles-canvas";
  canvas.className = "festive-particles-canvas";
  canvas.setAttribute("aria-hidden", "true");
  document.body.appendChild(canvas);

  const ctx = canvas.getContext("2d");
  if (!ctx) return;

  function resize() {
    canvas.width = window.innerWidth || 1280;
    canvas.height = window.innerHeight || 720;
  }
  resize();

  const count = 24;
  const particles = Array.from({ length: count }, (_, idx) => ({
    x: Math.random() * canvas.width,
    y: Math.random() * canvas.height,
    r: 1.8 + (idx % 3) * 1.1,
    vy: themeId === "christmas" ? 0.55 + Math.random() * 0.65 : 0.25 + Math.random() * 0.45,
    vx: (Math.random() - 0.5) * 0.45,
    alpha: 0.22 + Math.random() * 0.35,
    color: colors[idx % colors.length],
  }));

  let lastTs = 0;
  function tick(ts) {
    if (activeParticleTheme !== themeId || !document.body.contains(canvas)) return;
    if (document.hidden) {
      activeParticleFrame = null;
      return;
    }
    if (ts - lastTs > 32) {
      lastTs = ts;
      if (canvas.width !== window.innerWidth || canvas.height !== window.innerHeight) resize();
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      for (const p of particles) {
        p.x += p.vx;
        p.y += p.vy;
        if (p.y > canvas.height + 10) {
          p.y = -10;
          p.x = Math.random() * canvas.width;
        }
        if (p.x < -10) p.x = canvas.width + 10;
        if (p.x > canvas.width + 10) p.x = -10;
        ctx.globalAlpha = p.alpha;
        ctx.fillStyle = p.color;
        ctx.beginPath();
        ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.globalAlpha = 1;
    }
    activeParticleFrame = requestAnimationFrame(tick);
  }

  activeVisibilityHandler = () => {
    if (document.hidden) {
      if (activeParticleFrame !== null) {
        cancelAnimationFrame(activeParticleFrame);
        activeParticleFrame = null;
      }
    } else if (activeParticleTheme === themeId && activeParticleFrame === null && document.body.contains(canvas)) {
      lastTs = 0;
      activeParticleFrame = requestAnimationFrame(tick);
    }
  };
  document.addEventListener("visibilitychange", activeVisibilityHandler);

  if (!document.hidden) {
    activeParticleFrame = requestAnimationFrame(tick);
  }
}

/**
 * Renders the EXACT official NeliPlay N logo (`desktop/assets/neliplay-logo.jpg`)
 * with seasonal accents when a celebration is active, and 100% untouched original logo when default.
 */
export function createDynamicLogoNode({ logoUrl, themeId = "default", sizePx = 38 } = {}) {
  const safeSrc = safeImageUrl(logoUrl);
  const palette = THEME_PALETTES[themeId] || THEME_PALETTES.default;
  const isFestive = themeId && themeId !== "default";

  const frame = el("div", {
    className: `neli-dynamic-logo-wrap${isFestive ? ` festive festive-${themeId}` : ""}`,
    style: `width:${sizePx}px;height:${sizePx}px;`,
  }, [
    safeSrc
      ? el("img", {
          src: safeSrc,
          alt: "NeliPlay Official Logo",
          className: "neli-dynamic-logo-img",
        })
      : el("span", { className: "neli-dynamic-logo-fallback", text: "N" }),
    isFestive && palette.badge
      ? el("span", {
          className: "neli-dynamic-logo-badge",
          style: `background:${palette.accent};`,
          text: palette.badge,
        })
      : null,
  ]);
  return frame;
}

/**
 * Windows Desktop Celebration & Welcome Popup:
 * - Centered premium card with clearly visible top-right X close button
 * - Keyboard Escape & mouse click supported
 * - Dynamic seasonal NeliPlay logo, personalized greeting (never email!), FREE TODAY badge, real catalog recommendation
 */
export function renderDesktopCelebrationModal({ state, logoUrl, onWatchNow, onClose }) {
  const themeId = state?.effectiveThemeId || "default";
  const palette = THEME_PALETTES[themeId] || THEME_PALETTES.default;
  const recommended = state?.recommendedItem || null;
  const promo = state?.activeFreePromotion || null;
  const eventName = state?.activeWindow?.event?.name || "NeliPlay Welcome";

  return el(
    "div",
    {
      className: "modal-backdrop celebration-modal-backdrop",
      onClick: (e) => {
        if (e.target === e.currentTarget) onClose();
      },
    },
    [
      el("div", {
        className: `modal-card celebration-modal-card theme-${themeId}`,
        style: `border-color:${palette.accent};`,
      }, [
        // Top-right X close button (strictly visible & keyboard/mouse accessible)
        el("div", { className: "celebration-modal-topbar" }, [
          el("span", {
            className: "celebration-occasion-pill",
            style: `background:${palette.accent}22;color:${palette.secondary};border-color:${palette.accent}66;`,
            text: state?.isSimulationActive ? `SIMULATOR • ${eventName.toUpperCase()}` : eventName.toUpperCase(),
          }),
          el(
            "button",
            {
              type: "button",
              className: "header-icon-btn celebration-close-x-btn",
              title: "Close (Esc)",
              "aria-label": "Close celebration greeting",
              onClick: onClose,
            },
            [svgIcon("close", 18)]
          ),
        ]),

        el("div", { className: "celebration-modal-hero" }, [
          createDynamicLogoNode({ logoUrl, themeId: state?.effectiveLogoId || "default", sizePx: 74 }),
          el("h2", { className: "celebration-modal-title", text: state?.greetingTitle || "Welcome to NeliPlay!" }),
          el("p", { className: "celebration-modal-body", text: state?.greetingBody || "" }),
          el("div", { className: "celebration-modal-tagline", text: "Every Country. Every Celebration. One NeliPlay." }),
        ]),

        promo
          ? el("div", { className: "celebration-promo-strip" }, [
              el("span", { className: "badge", text: "FREE TODAY" }),
              el("span", {
                text: `${promo.title} — temporary access automatically expires when the promotion ends.`,
              }),
            ])
          : null,

        recommended
          ? el("div", { className: "celebration-rec-card" }, [
              safeImageUrl(recommended.posterUrl)
                ? el("img", {
                    src: safeImageUrl(recommended.posterUrl),
                    alt: recommended.title || "Recommended title",
                    className: "celebration-rec-poster",
                  })
                : null,
              el("div", { className: "celebration-rec-copy" }, [
                el("div", { className: "celebration-rec-label", text: "SPECIAL OCCASION PICK" }),
                el("div", { className: "celebration-rec-title", text: recommended.title || "Featured on NeliPlay" }),
                el("div", {
                  className: "celebration-rec-meta",
                  text: [recommended.genre, recommended.releaseYear].filter(Boolean).join(" • ") || "Ready to stream now",
                }),
              ]),
              el("button", {
                type: "button",
                className: "btn btn-primary btn-sm",
                text: "Watch Now",
                onClick: () => {
                  onClose();
                  onWatchNow(recommended);
                },
              }),
            ])
          : null,

        el("div", { className: "celebration-modal-footer" }, [
          el("button", {
            type: "button",
            className: "btn btn-secondary",
            style: "width:100%;",
            text: "Thank You!",
            onClick: onClose,
          }),
        ]),
      ]),
    ]
  );
}

/**
 * Super Thanks Appreciation Popup (no social sharing, no mandatory login, no payment).
 */
export function renderDesktopSuperThanksModal({ milestone, userName, logoUrl, themeId = "default", onClose }) {
  const headline = String(milestone?.headline || "Thank you, {name}!").replace(/\{name\}/g, userName || "Dear NeliPlay User");
  return el(
    "div",
    {
      className: "modal-backdrop celebration-modal-backdrop",
      onClick: (e) => {
        if (e.target === e.currentTarget) onClose();
      },
    },
    [
      el("div", { className: "modal-card celebration-modal-card" }, [
        el("div", { className: "celebration-modal-topbar" }, [
          el("span", { className: "celebration-occasion-pill", text: "NELIPLAY SUPER THANKS" }),
          el(
            "button",
            {
              type: "button",
              className: "header-icon-btn celebration-close-x-btn",
              "aria-label": "Close appreciation card",
              onClick: onClose,
            },
            [svgIcon("close", 18)]
          ),
        ]),
        el("div", { className: "celebration-modal-hero" }, [
          createDynamicLogoNode({ logoUrl, themeId, sizePx: 68 }),
          el("h2", { className: "celebration-modal-title", text: headline }),
          el("p", { className: "celebration-modal-body", text: milestone?.message || "" }),
          el("div", { className: "celebration-modal-tagline", text: "Your Home of Swahili Entertainment." }),
        ]),
        el("button", {
          type: "button",
          className: "btn btn-primary",
          style: "width:100%;margin-top:12px;",
          text: "Thank You!",
          onClick: onClose,
        }),
      ]),
    ]
  );
}

/**
 * User Celebration Settings + Authorized Admin Celebration Studio & Isolated Simulator (Me & Settings page).
 */
export function renderCelebrationSettingsSection({
  state,
  countries = [],
  studioData = null,
  onUpdatePrefs,
  onSetCountry,
  onResetCountry,
  onPreviewTheme,
  onRestoreOriginal,
  onTestNotification,
  onAdminToggleEvent,
  onAdminAddHoliday,
  onAdminPublishPromo,
  onAdminTerminatePromo,
  onAdminSimulate,
  onAdminStopSimulation,
}) {
  const prefs = state?.preferences || {};
  const profile = state?.profile || {};
  const section = el("div", { className: "settings-row celebration-settings-block" });

  const toggleSpecs = [
    { key: "celebrationsEnabled", label: "Enable Celebrations (Master Switch)" },
    { key: "festiveThemesEnabled", label: "Festive Themes & Colors" },
    { key: "festiveAnimationsEnabled", label: "Festive Animations (Respects Reduced Motion)" },
    { key: "seasonalLogoEnabled", label: "Seasonal NeliPlay Logo" },
    { key: "celebrationPopupsEnabled", label: "Celebration & Welcome Popups" },
    { key: "celebrationNotificationsEnabled", label: "Celebration Notifications" },
    { key: "movieRecommendationsEnabled", label: "Occasion Movie & Series Recommendations" },
  ];

  const countrySelect = el(
    "select",
    {
      className: "form-input",
      "aria-label": "Manual Celebration Country Override",
      onChange: (e) => {
        const val = e.target.value;
        if (!val) onResetCountry();
        else onSetCountry(val);
      },
    },
    [
      el("option", { value: "", text: `Auto-Detected (${profile.detectedCountryCode || "TZ"})`, selected: !prefs.manualCountryCode }),
      ...countries.map((c) =>
        el("option", {
          value: c.code,
          text: `${c.name} (${c.code})`,
          selected: prefs.manualCountryCode === c.code,
        })
      ),
    ]
  );

  const previewKeys = [
    "default",
    "christmas",
    "new_year",
    "eid",
    "easter",
    "valentines",
    "tz_national",
    "ke_national",
    "ug_national",
    "diwali",
    "lunar_ny",
  ];

  const inner = el("div", { style: "width:100%;display:flex;flex-direction:column;gap:12px;" }, [
    el("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;" }, [
      el("div", {}, [
        el("div", { style: "font-weight:800;font-size:15px;", text: "Global Celebration Engine" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text: `Country: ${profile.confirmedCountryName || "Tanzania"} (${profile.confirmedCountryCode || "TZ"}) • Local Timezone: ${profile.timeZone || "UTC"} • Local Date: ${state?.localDateYmd || ""}`,
        }),
      ]),
      el("span", {
        className: "badge",
        text: state?.activeWindow
          ? `Active: ${state.activeWindow.event.name}`
          : state?.isOriginalBrandRestored
          ? "Original Branding Active"
          : `Preview: ${state?.effectiveThemeId || "default"}`,
      }),
    ]),

    el("div", { style: "display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:8px;" }, [
      ...toggleSpecs.map((item) =>
        el("label", { className: "celebration-toggle-chip" }, [
          el("span", { text: item.label }),
          el("input", {
            type: "checkbox",
            checked: prefs[item.key] !== false,
            onChange: (e) => onUpdatePrefs({ [item.key]: Boolean(e.target.checked) }),
          }),
        ])
      ),
    ]),

    el("div", { style: "display:flex;gap:10px;align-items:center;flex-wrap:wrap;" }, [
      el("div", { style: "flex:1;min-width:220px;" }, [
        el("div", { style: "font-size:12px;color:var(--text-muted);margin-bottom:4px;", text: "Celebration Country (Separate from Local Timezone — Zero GPS Required)" }),
        countrySelect,
      ]),
      el("button", {
        type: "button",
        className: "btn btn-secondary btn-sm",
        text: "Restore Original",
        onClick: onRestoreOriginal,
      }),
      el("button", {
        type: "button",
        className: "btn btn-secondary btn-sm",
        text: "Test Celebration Alert",
        onClick: onTestNotification,
      }),
    ]),

    el("div", {}, [
      el("div", { style: "font-size:12px;color:var(--text-muted);margin-bottom:6px;", text: "Instant Theme & Logo Preview" }),
      el(
        "div",
        { style: "display:flex;gap:6px;flex-wrap:wrap;" },
        previewKeys.map((k) => {
          const meta = THEME_PALETTES[k] || { label: k };
          const active = (state?.effectiveThemeId || "default") === k;
          return el("button", {
            type: "button",
            className: `btn btn-sm ${active ? "btn-primary" : "btn-secondary"}`,
            text: meta.label,
            onClick: () => onPreviewTheme(k),
          });
        })
      ),
    ]),
  ]);

  // Authorized Admin Celebration Studio & Isolated Testing Simulator
  if (state?.isAdmin && studioData) {
    const simCountrySel = el(
      "select",
      { className: "form-input", style: "max-width:170px;" },
      countries.map((c) => el("option", { value: c.code, text: `${c.name} (${c.code})`, selected: c.code === "TZ" }))
    );
    const simPresetSel = el("select", { className: "form-input", style: "max-width:210px;" }, [
      el("option", { value: "2026-12-25", text: "Christmas (Dec 25)" }),
      el("option", { value: "2026-01-01", text: "New Year (Jan 1)" }),
      el("option", { value: "2026-03-20", text: "Eid al-Fitr (Mar 20)" }),
      el("option", { value: "2026-05-27", text: "Eid al-Adha (May 27)" }),
      el("option", { value: "2026-04-05", text: "Easter (Apr 5)" }),
      el("option", { value: "2026-12-09", text: "TZ Independence (Dec 9)" }),
      el("option", { value: "2026-06-01", text: "KE Madaraka (Jun 1)" }),
      el("option", { value: "2026-10-09", text: "UG Independence (Oct 9)" }),
      el("option", { value: "2026-11-08", text: "Diwali (Nov 8)" }),
      el("option", { value: "2026-02-17", text: "Lunar New Year (Feb 17)" }),
      el("option", { value: "2026-02-14", text: "Valentine's Day (Feb 14)" }),
      el("option", { value: "2026-07-15", text: "Normal Non-Holiday (Restore Check)" }),
    ]);
    const simNameInput = el("input", { type: "text", className: "form-input", style: "max-width:150px;", value: "Baynith", placeholder: "User Name" });

    const promoTitleInput = el("input", { type: "text", className: "form-input", style: "max-width:240px;", value: "Holiday Free Access Pass", placeholder: "Promotion Title" });
    const promoHoursInput = el("input", { type: "number", className: "form-input", style: "max-width:90px;", value: "24", min: "1", max: "168" });

    const holidayNameInput = el("input", { type: "text", className: "form-input", style: "max-width:200px;", placeholder: "Custom Holiday Name" });
    const holidayMonthInput = el("input", { type: "number", className: "form-input", style: "max-width:74px;", value: "12", min: "1", max: "12" });
    const holidayDayInput = el("input", { type: "number", className: "form-input", style: "max-width:74px;", value: "25", min: "1", max: "31" });

    inner.appendChild(
      el("div", { className: "celebration-admin-studio" }, [
        el("div", { style: "font-weight:800;font-size:14px;color:#fde047;", text: "Authorized Admin Celebration Studio & Isolated Simulator" }),
        el("div", {
          style: "font-size:12px;color:var(--text-muted);",
          text: "Simulator preview is strictly isolated in memory and never publishes real promotions or alters billing.",
        }),
        el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;align-items:center;" }, [
          simCountrySel,
          simPresetSel,
          simNameInput,
          el("button", {
            type: "button",
            className: "btn btn-primary btn-sm",
            text: "Run Preview Simulator",
            onClick: () => {
              const [y, m, d] = String(simPresetSel.value).split("-").map(Number);
              onAdminSimulate({
                countryCode: simCountrySel.value,
                year: y,
                month: m,
                day: d,
                simulatedName: simNameInput.value,
                includeSampleFreePromo: true,
              });
            },
          }),
          state.isSimulationActive
            ? el("button", {
                type: "button",
                className: "btn btn-danger btn-sm",
                text: "Exit Simulator",
                onClick: onAdminStopSimulation,
              })
            : null,
        ]),
        el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;align-items:center;" }, [
          promoTitleInput,
          promoHoursInput,
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Publish Timed Free Access",
            onClick: () =>
              onAdminPublishPromo({
                title: promoTitleInput.value,
                durationHours: Number(promoHoursInput.value) || 24,
                countries: ["GLOBAL"],
              }),
          }),
          ...(studioData.promotions || [])
            .filter((p) => p.enabled && !p.terminated)
            .slice(0, 2)
            .map((p) =>
              el("button", {
                type: "button",
                className: "btn btn-danger btn-sm",
                text: `End: ${p.title}`,
                onClick: () => onAdminTerminatePromo(p.id),
              })
            ),
        ]),
        el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;align-items:center;" }, [
          holidayNameInput,
          holidayMonthInput,
          holidayDayInput,
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Add Custom Holiday",
            onClick: () => {
              if (!holidayNameInput.value.trim()) return;
              onAdminAddHoliday({
                name: holidayNameInput.value.trim(),
                countryCode: simCountrySel.value,
                month: Number(holidayMonthInput.value) || 12,
                day: Number(holidayDayInput.value) || 25,
              });
              holidayNameInput.value = "";
            },
          }),
        ]),
        el("div", { style: "font-size:11.5px;color:var(--text-muted);" }, [
          el("span", { text: `Configured Holidays: ${(studioData.events || []).length} • Audit Entries: ${(studioData.auditLog || []).length}` }),
        ]),
      ])
    );
  }

  section.appendChild(inner);
  return section;
}
