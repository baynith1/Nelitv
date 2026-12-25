const fs = require("fs");
const path = require("path");
const os = require("os");

const FALLBACK_USER_NAME = "Dear NeliPlay User";
const ADMIN_EMAILS = new Set([
  "baynith1@gmail.com",
  "neliplayadmin@gmail.com",
  "admin@neliplay.com",
]);

const SUPPORTED_COUNTRIES = Object.freeze([
  { code: "TZ", name: "Tanzania", defaultTz: "Africa/Dar_es_Salaam" },
  { code: "KE", name: "Kenya", defaultTz: "Africa/Nairobi" },
  { code: "UG", name: "Uganda", defaultTz: "Africa/Kampala" },
  { code: "RW", name: "Rwanda", defaultTz: "Africa/Kigali" },
  { code: "BI", name: "Burundi", defaultTz: "Africa/Bujumbura" },
  { code: "CD", name: "DR Congo", defaultTz: "Africa/Kinshasa" },
  { code: "ZA", name: "South Africa", defaultTz: "Africa/Johannesburg" },
  { code: "NG", name: "Nigeria", defaultTz: "Africa/Lagos" },
  { code: "GH", name: "Ghana", defaultTz: "Africa/Accra" },
  { code: "EG", name: "Egypt", defaultTz: "Africa/Cairo" },
  { code: "MA", name: "Morocco", defaultTz: "Africa/Casablanca" },
  { code: "US", name: "United States", defaultTz: "America/New_York" },
  { code: "GB", name: "United Kingdom", defaultTz: "Europe/London" },
  { code: "CA", name: "Canada", defaultTz: "America/Toronto" },
  { code: "FR", name: "France", defaultTz: "Europe/Paris" },
  { code: "DE", name: "Germany", defaultTz: "Europe/Berlin" },
  { code: "IN", name: "India", defaultTz: "Asia/Kolkata" },
  { code: "SA", name: "Saudi Arabia", defaultTz: "Asia/Riyadh" },
  { code: "AE", name: "United Arab Emirates", defaultTz: "Asia/Dubai" },
  { code: "CN", name: "China", defaultTz: "Asia/Shanghai" },
  { code: "BR", name: "Brazil", defaultTz: "America/Sao_Paulo" },
  { code: "AU", name: "Australia", defaultTz: "Australia/Sydney" },
  { code: "JP", name: "Japan", defaultTz: "Asia/Tokyo" },
]);

const DEFAULT_CELEBRATION_PREFS = Object.freeze({
  celebrationsEnabled: true,
  festiveThemesEnabled: true,
  festiveAnimationsEnabled: true,
  seasonalLogoEnabled: true,
  celebrationPopupsEnabled: true,
  celebrationNotificationsEnabled: true,
  movieRecommendationsEnabled: true,
  superThanksEnabled: true,
  manualCountryCode: "",
  manualRegionCode: "",
  previewThemeId: "",
  previewLogoId: "",
});

const SUPER_THANKS_MILESTONES = Object.freeze([
  {
    id: "first_launch_thanks",
    minSessions: 1,
    minDays: 0,
    headline: "Thank you for joining NeliPlay, {name}!",
    message: "Every Country. Every Celebration. One NeliPlay. We're honored to be your home of entertainment.",
  },
  {
    id: "five_sessions_thanks",
    minSessions: 5,
    minDays: 0,
    headline: "We appreciate you, {name}!",
    message: "You've visited NeliPlay 5 times — thank you for being part of our growing community.",
  },
  {
    id: "fifteen_sessions_thanks",
    minSessions: 15,
    minDays: 0,
    headline: "Super Fan Appreciation, {name}!",
    message: "15 sessions strong! Enjoy ad-free cinema, series, and live moments anytime on NeliPlay.",
  },
  {
    id: "thirty_day_anniversary",
    minSessions: 3,
    minDays: 30,
    headline: "Happy 30-Day Anniversary, {name}!",
    message: "A full month together on NeliPlay — thank you for making us part of your daily entertainment.",
  },
]);

/** Gregorian Easter (Meeus/Jones/Butcher algorithm). Returns { year, month, day }. */
function computeGregorianEaster(year) {
  const a = year % 19;
  const b = Math.floor(year / 100);
  const c = year % 100;
  const d = Math.floor(b / 4);
  const e = b % 4;
  const f = Math.floor((b + 8) / 25);
  const g = Math.floor((b - f + 1) / 3);
  const h = (19 * a + b - d - g + 15) % 30;
  const i = Math.floor(c / 4);
  const k = c % 4;
  const l = (32 + 2 * e + 2 * i - h - k) % 7;
  const m = Math.floor((a + 11 * h + 22 * l) / 451);
  const month = Math.floor((h + l - 7 * m + 114) / 31);
  const day = ((h + l - 7 * m + 114) % 31) + 1;
  return { year, month, day };
}

/** 4th Thursday of November (US) or 2nd Monday of October (CA). */
function computeNthWeekday(year, month, weekday0Sun, nth) {
  const firstDow = new Date(Date.UTC(year, month - 1, 1)).getUTCDay();
  const delta = (weekday0Sun - firstDow + 7) % 7;
  const day = 1 + delta + (nth - 1) * 7;
  return { year, month, day };
}

function addDaysYmd(ymd, deltaDays) {
  const dt = new Date(Date.UTC(ymd.year, ymd.month - 1, ymd.day + deltaDays));
  return {
    year: dt.getUTCFullYear(),
    month: dt.getUTCMonth() + 1,
    day: dt.getUTCDate(),
  };
}

function ymdToEpochDay(ymd) {
  return Math.floor(Date.UTC(ymd.year, ymd.month - 1, ymd.day) / 86_400_000);
}

function formatYmd(ymd) {
  return `${ymd.year}-${String(ymd.month).padStart(2, "0")}-${String(ymd.day).padStart(2, "0")}`;
}

/** Verified astronomical calendar dates for 2025–2028 (Islamic + Lunar + Diwali). */
const LUNAR_AND_ISLAMIC_TABLE = Object.freeze({
  ramadan_start: {
    2025: { month: 3, day: 1 },
    2026: { month: 2, day: 18 },
    2027: { month: 2, day: 8 },
    2028: { month: 1, day: 28 },
  },
  eid_al_fitr: {
    2025: { month: 3, day: 30 },
    2026: { month: 3, day: 20 },
    2027: { month: 3, day: 9 },
    2028: { month: 2, day: 26 },
  },
  eid_al_adha: {
    2025: { month: 6, day: 6 },
    2026: { month: 5, day: 27 },
    2027: { month: 5, day: 16 },
    2028: { month: 5, day: 5 },
  },
  islamic_new_year: {
    2025: { month: 6, day: 26 },
    2026: { month: 6, day: 16 },
    2027: { month: 6, day: 6 },
    2028: { month: 5, day: 25 },
  },
  lunar_new_year: {
    2025: { month: 1, day: 29 },
    2026: { month: 2, day: 17 },
    2027: { month: 2, day: 6 },
    2028: { month: 1, day: 26 },
  },
  diwali: {
    2025: { month: 10, day: 20 },
    2026: { month: 11, day: 8 },
    2027: { month: 10, day: 29 },
    2028: { month: 10, day: 17 },
  },
});

const BUILT_IN_EVENTS = Object.freeze([
  {
    id: "christmas",
    name: "Christmas",
    category: "CHRISTIAN",
    themeId: "christmas",
    logoId: "christmas",
    priority: 100,
    countries: ["GLOBAL"],
    dateRule: { type: "fixed", month: 12, day: 25 },
    leadDays: 3,
    trailDays: 1,
    greetingTemplate: "Merry Christmas, {name}!",
    greetingBody: "May your Christmas be filled with joy, peace, warmth, and unforgettable movie moments.",
    recommendKeywords: ["family", "christmas", "comedy", "adventure", "animation"],
    enabled: true,
  },
  {
    id: "new_year",
    name: "New Year",
    category: "INTERNATIONAL",
    themeId: "new_year",
    logoId: "new_year",
    priority: 100,
    countries: ["GLOBAL"],
    dateRule: { type: "fixed", month: 1, day: 1 },
    leadDays: 1,
    trailDays: 1,
    greetingTemplate: "Happy New Year, {name}!",
    greetingBody: "Thank you for being part of our journey. Wishing you an extraordinary year ahead!",
    recommendKeywords: ["action", "blockbuster", "drama", "comedy", "thriller"],
    enabled: true,
  },
  {
    id: "valentines_day",
    name: "Valentine's Day",
    category: "INTERNATIONAL",
    themeId: "valentines",
    logoId: "valentines",
    priority: 82,
    countries: ["GLOBAL"],
    dateRule: { type: "fixed", month: 2, day: 14 },
    leadDays: 1,
    trailDays: 0,
    greetingTemplate: "Happy Valentine's Day, {name}!",
    greetingBody: "May love, warmth, and beautiful stories fill your heart today and always.",
    recommendKeywords: ["romance", "love", "drama", "comedy"],
    enabled: true,
  },
  {
    id: "eid_al_fitr",
    name: "Eid al-Fitr",
    category: "ISLAMIC",
    themeId: "eid",
    logoId: "eid",
    priority: 98,
    countries: ["GLOBAL"],
    dateRule: { type: "table", tableKey: "eid_al_fitr", islamic: true },
    leadDays: 0,
    trailDays: 2,
    greetingTemplate: "Eid Mubarak, {name}!",
    greetingBody: "May this blessed Eid bring peace, happiness, and prosperity to you and your loved ones.",
    recommendKeywords: ["family", "drama", "swahili", "adventure"],
    enabled: true,
  },
  {
    id: "eid_al_adha",
    name: "Eid al-Adha",
    category: "ISLAMIC",
    themeId: "eid",
    logoId: "eid",
    priority: 97,
    countries: ["GLOBAL"],
    dateRule: { type: "table", tableKey: "eid_al_adha", islamic: true },
    leadDays: 0,
    trailDays: 2,
    greetingTemplate: "Eid al-Adha Mubarak, {name}!",
    greetingBody: "Wishing you faith, gratitude, peace, and joyful gatherings with family and friends.",
    recommendKeywords: ["family", "history", "drama", "swahili"],
    enabled: true,
  },
  {
    id: "ramadan_start",
    name: "Ramadan Kareem",
    category: "ISLAMIC",
    themeId: "ramadan",
    logoId: "ramadan",
    priority: 88,
    countries: ["GLOBAL"],
    dateRule: { type: "table", tableKey: "ramadan_start", islamic: true },
    leadDays: 0,
    trailDays: 1,
    greetingTemplate: "Ramadan Kareem, {name}!",
    greetingBody: "May this holy month bring reflection, mercy, and endless blessings to your home.",
    recommendKeywords: ["family", "history", "documentary", "drama"],
    enabled: true,
  },
  {
    id: "islamic_new_year",
    name: "Islamic New Year",
    category: "ISLAMIC",
    themeId: "eid",
    logoId: "eid",
    priority: 76,
    countries: ["GLOBAL"],
    dateRule: { type: "table", tableKey: "islamic_new_year", islamic: true },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Islamic New Year, {name}!",
    greetingBody: "May the new Hijri year bring peace, health, and abundant blessings.",
    recommendKeywords: ["family", "drama", "history"],
    enabled: true,
  },
  {
    id: "easter",
    name: "Easter Sunday",
    category: "CHRISTIAN",
    themeId: "easter",
    logoId: "easter",
    priority: 94,
    countries: ["GLOBAL"],
    dateRule: { type: "easter", offsetDays: 0 },
    leadDays: 2, // Covers Good Friday -> Easter Sunday
    trailDays: 1, // Covers Easter Monday
    greetingTemplate: "Happy Easter, {name}!",
    greetingBody: "May this Easter bring renewed hope, joy, and bright blessings to you and your family.",
    recommendKeywords: ["family", "drama", "adventure", "animation"],
    enabled: true,
  },
  {
    id: "africa_day",
    name: "Africa Day",
    category: "REGIONAL",
    themeId: "africa_day",
    logoId: "africa_day",
    priority: 85,
    countries: ["TZ", "KE", "UG", "RW", "BI", "CD", "ZA", "NG", "GH", "EG", "MA"],
    dateRule: { type: "fixed", month: 5, day: 25 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Africa Day, {name}!",
    greetingBody: "Celebrating Africa's unity, heritage, creativity, and powerful stories across the continent.",
    recommendKeywords: ["swahili", "africa", "action", "drama"],
    enabled: true,
  },
  {
    id: "tz_independence",
    name: "Tanzania Independence Day",
    category: "NATIONAL",
    themeId: "tz_national",
    logoId: "tz_national",
    priority: 96,
    countries: ["TZ"],
    dateRule: { type: "fixed", month: 12, day: 9 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Independence Day Tanzania, {name}!",
    greetingBody: "Together for a stronger, proud, and united Tanzania — enjoy Swahili cinema all day!",
    recommendKeywords: ["swahili", "tanzania", "bongo", "action", "drama"],
    enabled: true,
  },
  {
    id: "tz_union_day",
    name: "Tanzania Union Day",
    category: "NATIONAL",
    themeId: "tz_national",
    logoId: "tz_national",
    priority: 92,
    countries: ["TZ"],
    dateRule: { type: "fixed", month: 4, day: 26 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Union Day Tanzania, {name}!",
    greetingBody: "Celebrating the enduring unity of Tanganyika and Zanzibar — Muungano daima!",
    recommendKeywords: ["swahili", "tanzania", "drama"],
    enabled: true,
  },
  {
    id: "tz_zanzibar_revolution",
    name: "Zanzibar Revolution Day",
    category: "REGIONAL",
    themeId: "tz_national",
    logoId: "tz_national",
    priority: 90,
    countries: ["TZ"],
    dateRule: { type: "fixed", month: 1, day: 12 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Zanzibar Revolution Day, {name}!",
    greetingBody: "Honoring heritage, peace, and community across Zanzibar and Tanzania.",
    recommendKeywords: ["swahili", "drama", "family"],
    enabled: true,
  },
  {
    id: "ke_madaraka",
    name: "Kenya Madaraka Day",
    category: "NATIONAL",
    themeId: "ke_national",
    logoId: "ke_national",
    priority: 95,
    countries: ["KE"],
    dateRule: { type: "fixed", month: 6, day: 1 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Madaraka Day Kenya, {name}!",
    greetingBody: "Celebrating Kenyan resilience, pride, and freedom with great entertainment!",
    recommendKeywords: ["swahili", "action", "drama", "comedy"],
    enabled: true,
  },
  {
    id: "ke_jamhuri",
    name: "Kenya Jamhuri Day",
    category: "NATIONAL",
    themeId: "ke_national",
    logoId: "ke_national",
    priority: 96,
    countries: ["KE"],
    dateRule: { type: "fixed", month: 12, day: 12 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Jamhuri Day Kenya, {name}!",
    greetingBody: "Wishing every Kenyan a joyful and inspiring Jamhuri Day celebration!",
    recommendKeywords: ["swahili", "action", "family"],
    enabled: true,
  },
  {
    id: "ug_independence",
    name: "Uganda Independence Day",
    category: "NATIONAL",
    themeId: "ug_national",
    logoId: "ug_national",
    priority: 95,
    countries: ["UG"],
    dateRule: { type: "fixed", month: 10, day: 9 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Independence Day Uganda, {name}!",
    greetingBody: "Celebrating the Pearl of Africa with cinema, stories, and pride!",
    recommendKeywords: ["action", "drama", "comedy", "swahili"],
    enabled: true,
  },
  {
    id: "us_independence",
    name: "Fourth of July",
    category: "NATIONAL",
    themeId: "national_gold",
    logoId: "national_gold",
    priority: 93,
    countries: ["US"],
    dateRule: { type: "fixed", month: 7, day: 4 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Fourth of July, {name}!",
    greetingBody: "Wishing you a sparkling Independence Day full of celebration and great movies!",
    recommendKeywords: ["action", "blockbuster", "adventure"],
    enabled: true,
  },
  {
    id: "us_thanksgiving",
    name: "Thanksgiving",
    category: "CULTURAL",
    themeId: "thanksgiving",
    logoId: "thanksgiving",
    priority: 91,
    countries: ["US"],
    dateRule: { type: "nth_weekday", month: 11, weekday0Sun: 4, nth: 4 },
    leadDays: 0,
    trailDays: 1,
    greetingTemplate: "Happy Thanksgiving, {name}!",
    greetingBody: "Gratitude always — enjoy cozy family favorites and warm memories on NeliPlay.",
    recommendKeywords: ["family", "comedy", "drama"],
    enabled: true,
  },
  {
    id: "ca_thanksgiving",
    name: "Thanksgiving Canada",
    category: "CULTURAL",
    themeId: "thanksgiving",
    logoId: "thanksgiving",
    priority: 90,
    countries: ["CA"],
    dateRule: { type: "nth_weekday", month: 10, weekday0Sun: 1, nth: 2 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Thanksgiving, {name}!",
    greetingBody: "Wishing you warmth, gratitude, and joyful movie nights across Canada.",
    recommendKeywords: ["family", "comedy", "drama"],
    enabled: true,
  },
  {
    id: "ng_independence",
    name: "Nigeria Independence Day",
    category: "NATIONAL",
    themeId: "national_gold",
    logoId: "national_gold",
    priority: 95,
    countries: ["NG"],
    dateRule: { type: "fixed", month: 10, day: 1 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Independence Day Nigeria, {name}!",
    greetingBody: "Celebrating Naija spirit, culture, and unforgettable storytelling!",
    recommendKeywords: ["drama", "action", "comedy"],
    enabled: true,
  },
  {
    id: "za_freedom",
    name: "South Africa Freedom Day",
    category: "NATIONAL",
    themeId: "national_gold",
    logoId: "national_gold",
    priority: 94,
    countries: ["ZA"],
    dateRule: { type: "fixed", month: 4, day: 27 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Freedom Day South Africa, {name}!",
    greetingBody: "Celebrating unity, heritage, and freedom across South Africa.",
    recommendKeywords: ["drama", "action", "family"],
    enabled: true,
  },
  {
    id: "in_diwali",
    name: "Diwali",
    category: "CULTURAL",
    themeId: "diwali",
    logoId: "diwali",
    priority: 95,
    countries: ["IN", "GB", "US", "CA", "AE", "KE", "TZ", "ZA"],
    dateRule: { type: "table", tableKey: "diwali", islamic: false },
    leadDays: 1,
    trailDays: 1,
    greetingTemplate: "Happy Diwali, {name}!",
    greetingBody: "May the Festival of Lights illuminate your home with joy, harmony, and prosperity.",
    recommendKeywords: ["bollywood", "india", "family", "drama", "action"],
    enabled: true,
  },
  {
    id: "in_independence",
    name: "India Independence Day",
    category: "NATIONAL",
    themeId: "diwali",
    logoId: "diwali",
    priority: 95,
    countries: ["IN"],
    dateRule: { type: "fixed", month: 8, day: 15 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Independence Day India, {name}!",
    greetingBody: "Celebrating India's vibrant spirit, cinema, and pride!",
    recommendKeywords: ["india", "action", "drama"],
    enabled: true,
  },
  {
    id: "sa_national_day",
    name: "Saudi National Day",
    category: "NATIONAL",
    themeId: "eid",
    logoId: "eid",
    priority: 95,
    countries: ["SA"],
    dateRule: { type: "fixed", month: 9, day: 23 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Saudi National Day, {name}!",
    greetingBody: "Wishing Saudi Arabia continued peace, pride, and prosperity.",
    recommendKeywords: ["action", "family", "drama"],
    enabled: true,
  },
  {
    id: "lunar_new_year",
    name: "Lunar New Year",
    category: "CULTURAL",
    themeId: "lunar_ny",
    logoId: "lunar_ny",
    priority: 95,
    countries: ["CN", "US", "GB", "CA", "AU", "JP"],
    dateRule: { type: "table", tableKey: "lunar_new_year", islamic: false },
    leadDays: 0,
    trailDays: 2,
    greetingTemplate: "Happy Lunar New Year, {name}!",
    greetingBody: "Wishing you good fortune, happiness, and epic stories in the new lunar year!",
    recommendKeywords: ["chinese", "action", "martial", "drama", "fantasy"],
    enabled: true,
  },
  {
    id: "gb_boxing_day",
    name: "Boxing Day",
    category: "NATIONAL",
    themeId: "christmas",
    logoId: "christmas",
    priority: 86,
    countries: ["GB", "CA", "AU", "KE", "TZ", "UG", "NG", "ZA"],
    dateRule: { type: "fixed", month: 12, day: 26 },
    leadDays: 0,
    trailDays: 0,
    greetingTemplate: "Happy Boxing Day, {name}!",
    greetingBody: "Relax and stream your favorite movies and series all day on NeliPlay.",
    recommendKeywords: ["family", "comedy", "action"],
    enabled: true,
  },
]);

/**
 * Extracts a safe display name for greetings.
 * STRICT RULE: NEVER uses an email address; falls back to "Dear NeliPlay User".
 */
function resolvePersonalizedName(user) {
  if (!user || typeof user !== "object") return FALLBACK_USER_NAME;
  const raw = String(user.displayName || user.realName || user.name || "").trim();
  if (!raw || raw.includes("@") || raw.length < 2) return FALLBACK_USER_NAME;
  const cleaned = raw.replace(/[^\p{L}\p{N}\s'-]/gu, "").trim();
  if (!cleaned || cleaned.includes("@")) return FALLBACK_USER_NAME;
  const firstToken = cleaned.split(/\s+/)[0] || cleaned;
  if (!firstToken || firstToken.length < 2) return FALLBACK_USER_NAME;
  return firstToken.slice(0, 28);
}

function getLocalYmdInTimezone(epochMs, timeZone) {
  const safeTz = timeZone || Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
  try {
    const parts = new Intl.DateTimeFormat("en-CA", {
      timeZone: safeTz,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    }).formatToParts(new Date(epochMs));
    const map = Object.fromEntries(parts.map((p) => [p.type, p.value]));
    return {
      year: Number(map.year),
      month: Number(map.month),
      day: Number(map.day),
    };
  } catch {
    const d = new Date(epochMs);
    return {
      year: d.getUTCFullYear(),
      month: d.getUTCMonth() + 1,
      day: d.getUTCDate(),
    };
  }
}

function resolveEventDateForYear(event, year, islamicOffsetDays = 0) {
  const rule = event.dateRule;
  if (!rule) return null;
  if (rule.type === "fixed") {
    return { year, month: rule.month, day: rule.day };
  }
  if (rule.type === "easter") {
    const easter = computeGregorianEaster(year);
    return rule.offsetDays ? addDaysYmd(easter, rule.offsetDays) : easter;
  }
  if (rule.type === "nth_weekday") {
    return computeNthWeekday(year, rule.month, rule.weekday0Sun, rule.nth);
  }
  if (rule.type === "table") {
    const entry = LUNAR_AND_ISLAMIC_TABLE[rule.tableKey]?.[year];
    if (!entry) return null;
    const base = { year, month: entry.month, day: entry.day };
    return rule.islamic && islamicOffsetDays ? addDaysYmd(base, islamicOffsetDays) : base;
  }
  return null;
}

function createCelebrationService({
  userDataDir = "",
  locationService = null,
  catalogService = null,
  notificationService = null,
  fetchImpl = global.fetch,
  onStateChanged = () => {},
} = {}) {
  const baseDir = userDataDir || path.join(os.homedir(), ".neliplay-desktop");
  fs.mkdirSync(baseDir, { recursive: true });
  const stateFile = path.join(baseDir, "celebration-state.json");

  // Trusted server-time anchor (HTTP Date header + monotonic process.hrtime.bigint)
  let serverAnchorEpochMs = null;
  let serverAnchorMonoNs = null;

  function getTrustedNowMs() {
    if (serverAnchorEpochMs !== null && serverAnchorMonoNs !== null) {
      const elapsedMs = Number((process.hrtime.bigint() - serverAnchorMonoNs) / 1_000_000n);
      if (elapsedMs >= 0) return serverAnchorEpochMs + elapsedMs;
    }
    return Date.now();
  }

  function setTrustedServerTimeForTesting(epochMs) {
    if (epochMs === null || epochMs === undefined) {
      serverAnchorEpochMs = null;
      serverAnchorMonoNs = null;
      return;
    }
    serverAnchorEpochMs = Number(epochMs);
    serverAnchorMonoNs = process.hrtime.bigint();
  }

  function loadPersisted() {
    const fallback = {
      preferences: { ...DEFAULT_CELEBRATION_PREFS },
      firstLaunchAtMs: Date.now(),
      sessionCount: 0,
      dismissedPopups: [],
      notifiedKeys: [],
      dismissedSuperThanks: [],
      customEvents: [],
      disabledEventIds: [],
      islamicOffsetDays: 0,
      promotions: [],
      auditLog: [],
    };
    try {
      if (!fs.existsSync(stateFile)) return fallback;
      const parsed = JSON.parse(fs.readFileSync(stateFile, "utf8"));
      return {
        ...fallback,
        ...parsed,
        preferences: { ...DEFAULT_CELEBRATION_PREFS, ...(parsed.preferences || {}) },
        dismissedPopups: Array.isArray(parsed.dismissedPopups) ? parsed.dismissedPopups : [],
        notifiedKeys: Array.isArray(parsed.notifiedKeys) ? parsed.notifiedKeys : [],
        dismissedSuperThanks: Array.isArray(parsed.dismissedSuperThanks) ? parsed.dismissedSuperThanks : [],
        customEvents: Array.isArray(parsed.customEvents) ? parsed.customEvents : [],
        disabledEventIds: Array.isArray(parsed.disabledEventIds) ? parsed.disabledEventIds : [],
        promotions: Array.isArray(parsed.promotions) ? parsed.promotions : [],
        auditLog: Array.isArray(parsed.auditLog) ? parsed.auditLog : [],
      };
    } catch {
      return fallback;
    }
  }

  let persisted = loadPersisted();
  let currentUser = null;
  let simulation = null; // Strictly isolated preview simulation; NEVER modifies real persisted data!
  let cachedRuntimeState = null;

  function savePersisted() {
    try {
      const tmp = `${stateFile}.tmp`;
      fs.writeFileSync(tmp, JSON.stringify(persisted, null, 2), "utf8");
      fs.renameSync(tmp, stateFile);
    } catch {
      // ignore disk write issues gracefully
    }
  }

  function isAdminUser(user = currentUser) {
    const email = String(user?.email || "").trim().toLowerCase();
    return Boolean(email && ADMIN_EMAILS.has(email));
  }

  function getAllEvents() {
    const disabled = new Set(persisted.disabledEventIds || []);
    const builtIns = BUILT_IN_EVENTS.map((ev) => ({
      ...ev,
      enabled: !disabled.has(ev.id),
      isBuiltIn: true,
    }));
    const customs = (persisted.customEvents || []).map((ev) => ({
      ...ev,
      enabled: !disabled.has(ev.id),
      isBuiltIn: false,
    }));
    return [...builtIns, ...customs];
  }

  function resolveCountryAndTimezone() {
    const systemTz = Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
    const detectedRegion = locationService?.getCurrentRegion?.() || {
      countryCode: "TZ",
      countryName: "Tanzania",
      source: "fallback",
    };
    const detectedCountryCode = String(detectedRegion.countryCode || "TZ").toUpperCase();
    const manualCountry = String(persisted.preferences.manualCountryCode || "").toUpperCase();
    const effectiveCountryCode = simulation?.countryCode
      ? String(simulation.countryCode).toUpperCase()
      : manualCountry || detectedCountryCode;
    const countryMeta =
      SUPPORTED_COUNTRIES.find((c) => c.code === effectiveCountryCode) || {
        code: effectiveCountryCode,
        name: detectedRegion.countryName || effectiveCountryCode,
        defaultTz: systemTz,
      };
    const effectiveTimeZone = simulation?.timeZone || systemTz;

    return {
      detectedCountryCode,
      confirmedCountryCode: effectiveCountryCode,
      confirmedCountryName: countryMeta.name,
      isManualCountry: Boolean(manualCountry && !simulation?.countryCode),
      timeZone: effectiveTimeZone,
      countrySource: simulation?.countryCode
        ? "simulator"
        : manualCountry
        ? "manual"
        : detectedRegion.source || "ip_geolocation",
    };
  }

  function findActiveCelebrationWindow(localYmd, countryCode) {
    const todayEpochDay = ymdToEpochDay(localYmd);
    const events = getAllEvents().filter((ev) => ev.enabled);
    const candidates = [];

    for (const ev of events) {
      const targetCountries = (ev.countries || ["GLOBAL"]).map((c) => String(c).toUpperCase());
      const matchesCountry = targetCountries.includes("GLOBAL") || targetCountries.includes(countryCode);
      if (!matchesCountry) continue;

      for (const year of [localYmd.year - 1, localYmd.year, localYmd.year + 1]) {
        const eventYmd = resolveEventDateForYear(ev, year, persisted.islamicOffsetDays || 0);
        if (!eventYmd) continue;
        const eventDay = ymdToEpochDay(eventYmd);
        const startDay = eventDay - (ev.leadDays || 0);
        const endDay = eventDay + (ev.trailDays || 0);
        if (todayEpochDay >= startDay && todayEpochDay <= endDay) {
          const isExactDay = todayEpochDay === eventDay;
          const specificityScore = targetCountries.includes("GLOBAL") ? 0 : 12;
          const exactScore = isExactDay ? 25 : 0;
          candidates.push({
            event: ev,
            eventDate: formatYmd(eventYmd),
            windowStart: formatYmd(addDaysYmd(eventYmd, -(ev.leadDays || 0))),
            windowEnd: formatYmd(addDaysYmd(eventYmd, ev.trailDays || 0)),
            isExactDay,
            occurrenceKey: `${ev.id}_${year}_${countryCode}`,
            score: (ev.priority || 50) + specificityScore + exactScore,
          });
        }
      }
    }

    if (candidates.length === 0) return null;
    candidates.sort((a, b) => b.score - a.score);
    return candidates[0];
  }

  function getActiveFreePromotion(nowMs, countryCode) {
    const list = (persisted.promotions || []).filter((p) => {
      if (!p || p.terminated || !p.enabled) return false;
      if (nowMs < Number(p.startsAtMs || 0) || nowMs >= Number(p.endsAtMs || 0)) return false;
      const countries = (p.countries || ["GLOBAL"]).map((c) => String(c).toUpperCase());
      return countries.includes("GLOBAL") || countries.includes(countryCode);
    });
    if (list.length === 0) return null;
    list.sort((a, b) => Number(b.endsAtMs) - Number(a.endsAtMs));
    const promo = list[0];
    return {
      ...promo,
      remainingMs: Math.max(0, Number(promo.endsAtMs) - nowMs),
      isServerTimeVerified: serverAnchorEpochMs !== null,
    };
  }

  function hasActiveFreeCelebrationAccess(channelOrScope = "ALL", nowMs = getTrustedNowMs()) {
    const profile = resolveCountryAndTimezone();
    const promo = getActiveFreePromotion(nowMs, profile.confirmedCountryCode);
    if (!promo) return false;
    if (promo.scope === "ALL_PREMIUM" || channelOrScope === "ALL") return true;
    if (Array.isArray(promo.channelIds) && promo.channelIds.length > 0) {
      return promo.channelIds.includes(String(channelOrScope));
    }
    return true;
  }

  function formatGreetingTitle(event, userName) {
    const tpl = event?.greetingTemplate || "Happy Celebrations, {name}!";
    return tpl.replace(/\{name\}/g, userName || FALLBACK_USER_NAME);
  }

  function pickOccasionRecommendation(activeWindow) {
    try {
      const catalog = catalogService?.getCachedCatalog?.() || [];
      const safeItems = catalog.filter(
        (item) =>
          item &&
          !item.isAdult &&
          !item.isMidnight &&
          String(item.type || "").toLowerCase() !== "adult" &&
          String(item.rating || "") !== "18+"
      );
      if (safeItems.length === 0) return null;
      const keywords = (activeWindow?.event?.recommendKeywords || []).map((k) => k.toLowerCase());
      if (keywords.length > 0) {
        const matched = safeItems.find((item) => {
          const hay = `${item.title || ""} ${item.genre || ""} ${item.category || ""} ${item.description || ""}`.toLowerCase();
          return keywords.some((kw) => hay.includes(kw));
        });
        if (matched) return matched;
      }
      return safeItems[0];
    } catch {
      return null;
    }
  }

  function evaluateSuperThanks(nowMs) {
    if (!persisted.preferences.superThanksEnabled) return null;
    if (simulation) return null;
    const daysSinceFirst = Math.floor((nowMs - Number(persisted.firstLaunchAtMs || nowMs)) / 86_400_000);
    const dismissed = new Set(persisted.dismissedSuperThanks || []);
    for (const ms of SUPER_THANKS_MILESTONES) {
      if (dismissed.has(ms.id)) continue;
      if (persisted.sessionCount >= ms.minSessions && daysSinceFirst >= ms.minDays) {
        return ms;
      }
    }
    return null;
  }

  function evaluateNow({ nowMsOverride = null, notifyIfDue = false } = {}) {
    const prefs = persisted.preferences;
    const nowMs =
      nowMsOverride !== null
        ? Number(nowMsOverride)
        : simulation?.simulatedEpochMs
        ? Number(simulation.simulatedEpochMs)
        : getTrustedNowMs();

    const profile = resolveCountryAndTimezone();
    const localYmd = getLocalYmdInTimezone(nowMs, profile.timeZone);
    const activeWindow = prefs.celebrationsEnabled
      ? findActiveCelebrationWindow(localYmd, profile.confirmedCountryCode)
      : null;

    const effectiveUser = simulation?.simulatedUser !== undefined ? simulation.simulatedUser : currentUser;
    const personalizedUserName = resolvePersonalizedName(effectiveUser);
    const userType = effectiveUser
      ? effectiveUser.provider === "google"
        ? "google"
        : "email"
      : "guest";
    const isFirstTimeVisitor =
      simulation?.isFirstTimeVisitor !== undefined
        ? Boolean(simulation.isFirstTimeVisitor)
        : persisted.sessionCount <= 1;

    // Automatic Original Theme & Logo Restoration whenever no celebration is active (and no manual preview)!
    let effectiveThemeId = "default";
    let effectiveLogoId = "default";
    if (prefs.previewThemeId) {
      effectiveThemeId = prefs.previewThemeId;
      effectiveLogoId = prefs.previewLogoId || prefs.previewThemeId;
    } else if (activeWindow && prefs.celebrationsEnabled) {
      effectiveThemeId = prefs.festiveThemesEnabled ? activeWindow.event.themeId : "default";
      effectiveLogoId = prefs.seasonalLogoEnabled ? activeWindow.event.logoId : "default";
    }

    const activeFreePromotion = simulation
      ? simulation.simulatedPromotion || null
      : getActiveFreePromotion(nowMs, profile.confirmedCountryCode);

    const dismissedSet = new Set(persisted.dismissedPopups || []);
    const welcomeKey = activeWindow
      ? `celebration_${activeWindow.occurrenceKey}`
      : isFirstTimeVisitor
      ? "first_welcome_v1"
      : "";
    const shouldShowWelcomePopup = Boolean(
      prefs.celebrationsEnabled &&
        prefs.celebrationPopupsEnabled &&
        welcomeKey &&
        (simulation ? true : !dismissedSet.has(welcomeKey))
    );

    const pendingSuperThanks = !shouldShowWelcomePopup ? evaluateSuperThanks(nowMs) : null;
    const recommendedItem = prefs.movieRecommendationsEnabled
      ? pickOccasionRecommendation(activeWindow)
      : null;

    const greetingTitle = activeWindow
      ? formatGreetingTitle(activeWindow.event, personalizedUserName)
      : isFirstTimeVisitor
      ? personalizedUserName === FALLBACK_USER_NAME
        ? `${FALLBACK_USER_NAME}, welcome to NeliPlay!`
        : `Welcome to NeliPlay, ${personalizedUserName}!`
      : `Welcome back, ${personalizedUserName}!`;

    const greetingBody =
      activeWindow?.event?.greetingBody ||
      "Enjoy Swahili movies, trending series, Short TV and Live TV — all in one place.";

    const nextState = {
      evaluatedAtMs: nowMs,
      localDateYmd: formatYmd(localYmd),
      isOriginalBrandRestored: effectiveThemeId === "default" && effectiveLogoId === "default",
      isSimulationActive: Boolean(simulation),
      simulationLabel: simulation?.label || "",
      profile,
      preferences: { ...prefs },
      personalizedUserName,
      userType,
      isFirstTimeVisitor,
      activeWindow,
      effectiveThemeId,
      effectiveLogoId,
      greetingTitle,
      greetingBody,
      activeFreePromotion,
      hasFreeCelebrationAccess: Boolean(activeFreePromotion),
      welcomeKey,
      shouldShowWelcomePopup,
      pendingSuperThanks,
      recommendedItem,
      isAdmin: isAdminUser(currentUser),
      serverTimeSynced: serverAnchorEpochMs !== null,
      tagline: "Every Country. Every Celebration. One NeliPlay.",
    };

    cachedRuntimeState = nextState;

    // Fire deduplicated Windows native celebration notification when due (never duplicates same occurrence)
    if (
      notifyIfDue &&
      !simulation &&
      activeWindow &&
      prefs.celebrationsEnabled &&
      prefs.celebrationNotificationsEnabled &&
      notificationService
    ) {
      const notifKey = `celebration_notif_${activeWindow.occurrenceKey}`;
      if (!(persisted.notifiedKeys || []).includes(notifKey)) {
        const promoSuffix = activeFreePromotion ? " • FREE TODAY!" : "";
        const recSuffix = recommendedItem ? ` Watch "${recommendedItem.title}" now.` : "";
        notificationService.notify({
          kind: "new_content",
          dedupeKey: notifKey,
          title: `${greetingTitle}${promoSuffix}`,
          body: `${greetingBody}${recSuffix}`,
          targetRoute: "home",
        });
        persisted.notifiedKeys = [...new Set([...(persisted.notifiedKeys || []), notifKey])].slice(-80);
        savePersisted();
      }
    }

    onStateChanged(nextState);
    return nextState;
  }

  async function syncTrustedServerTime() {
    const urls = [
      "https://nelitv.web.app/",
      "https://api.github.com/",
    ];
    for (const u of urls) {
      try {
        const res = await fetchImpl(u, { method: "HEAD" });
        const dateHeader = res?.headers?.get?.("date");
        if (dateHeader) {
          const parsed = Date.parse(dateHeader);
          if (Number.isFinite(parsed) && parsed > 1_700_000_000_000) {
            serverAnchorEpochMs = parsed;
            serverAnchorMonoNs = process.hrtime.bigint();
            return { synced: true, serverEpochMs: parsed };
          }
        }
      } catch {
        // offline fallback gracefully
      }
    }
    return { synced: false, serverEpochMs: Date.now() };
  }

  function recordLaunchSession() {
    persisted.sessionCount = Number(persisted.sessionCount || 0) + 1;
    if (!persisted.firstLaunchAtMs) persisted.firstLaunchAtMs = Date.now();
    savePersisted();
    return evaluateNow({ notifyIfDue: true });
  }

  function setUser(user) {
    currentUser = user || null;
    return evaluateNow({ notifyIfDue: false });
  }

  function updatePreferences(patch = {}) {
    persisted.preferences = {
      ...persisted.preferences,
      ...patch,
    };
    savePersisted();
    return evaluateNow({ notifyIfDue: false });
  }

  function setManualCountry(countryCode, regionCode = "") {
    persisted.preferences.manualCountryCode = String(countryCode || "").trim().toUpperCase();
    persisted.preferences.manualRegionCode = String(regionCode || "").trim().toUpperCase();
    savePersisted();
    return evaluateNow({ notifyIfDue: false });
  }

  function resetManualCountry() {
    persisted.preferences.manualCountryCode = "";
    persisted.preferences.manualRegionCode = "";
    savePersisted();
    return evaluateNow({ notifyIfDue: false });
  }

  function setPreviewTheme(themeId) {
    const normalized = String(themeId || "").trim().toLowerCase();
    persisted.preferences.previewThemeId = normalized === "default" ? "" : normalized;
    persisted.preferences.previewLogoId = normalized === "default" ? "" : normalized;
    savePersisted();
    return evaluateNow({ notifyIfDue: false });
  }

  function restoreOriginalBrandAndTheme() {
    simulation = null;
    persisted.preferences.previewThemeId = "";
    persisted.preferences.previewLogoId = "";
    persisted.preferences.festiveThemesEnabled = false;
    persisted.preferences.seasonalLogoEnabled = false;
    savePersisted();
    return evaluateNow({ notifyIfDue: false });
  }

  function dismissWelcomePopup() {
    const st = cachedRuntimeState || evaluateNow();
    if (st.welcomeKey && !simulation) {
      persisted.dismissedPopups = [...new Set([...(persisted.dismissedPopups || []), st.welcomeKey])].slice(-100);
      savePersisted();
    }
    if (simulation) {
      simulation = null;
    }
    return evaluateNow({ notifyIfDue: false });
  }

  function dismissSuperThanks(milestoneId) {
    if (milestoneId) {
      persisted.dismissedSuperThanks = [
        ...new Set([...(persisted.dismissedSuperThanks || []), String(milestoneId)]),
      ];
      savePersisted();
    }
    return evaluateNow({ notifyIfDue: false });
  }

  function sendTestCelebrationNotification() {
    const st = cachedRuntimeState || evaluateNow();
    if (!notificationService) return { sent: false, suppressed: "no_service" };
    return notificationService.notify({
      kind: "new_content",
      dedupeKey: `celebration_test_${Date.now()}`,
      title: st.activeWindow ? st.greetingTitle : `Happy Celebrations, ${st.personalizedUserName}!`,
      body: `${st.greetingBody} • Every Country. Every Celebration. One NeliPlay.`,
      targetRoute: "home",
    });
  }

  function requireAdmin() {
    if (!isAdminUser(currentUser)) {
      throw new Error("Unauthorized: Admin Celebration Studio requires an authorized NeliPlay Admin account.");
    }
  }

  function appendAudit(action, detail) {
    persisted.auditLog = [
      {
        id: `audit_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        timestampMs: getTrustedNowMs(),
        actorEmail: currentUser?.email || "admin",
        action,
        detail,
      },
      ...(persisted.auditLog || []),
    ].slice(0, 60);
  }

  function getAdminStudioData() {
    requireAdmin();
    return {
      events: getAllEvents(),
      promotions: persisted.promotions || [],
      islamicOffsetDays: persisted.islamicOffsetDays || 0,
      auditLog: persisted.auditLog || [],
      simulation,
      supportedCountries: SUPPORTED_COUNTRIES,
    };
  }

  function adminToggleEvent(eventId, enabled) {
    requireAdmin();
    const set = new Set(persisted.disabledEventIds || []);
    if (enabled) set.delete(eventId);
    else set.add(eventId);
    persisted.disabledEventIds = Array.from(set);
    appendAudit("TOGGLE_EVENT", `${eventId} -> ${enabled ? "enabled" : "disabled"}`);
    savePersisted();
    return { state: evaluateNow(), studio: getAdminStudioData() };
  }

  function adminSetIslamicOffset(offsetDays) {
    requireAdmin();
    const clamped = Math.max(-2, Math.min(2, Number(offsetDays) || 0));
    persisted.islamicOffsetDays = clamped;
    appendAudit("ISLAMIC_OFFSET", `Moon-sighting offset set to ${clamped} day(s)`);
    savePersisted();
    return { state: evaluateNow(), studio: getAdminStudioData() };
  }

  function adminAddCustomHoliday({ name, countryCode, month, day, themeId = "national_gold", greetingTemplate, greetingBody }) {
    requireAdmin();
    const cleanName = String(name || "").trim();
    if (!cleanName) throw new Error("Holiday name is required.");
    const m = Math.max(1, Math.min(12, Number(month) || 1));
    const d = Math.max(1, Math.min(31, Number(day) || 1));
    const cc = String(countryCode || "GLOBAL").trim().toUpperCase();
    const id = `custom_${cleanName.toLowerCase().replace(/[^a-z0-9]+/g, "_")}_${Date.now()}`;
    const newEv = {
      id,
      name: cleanName,
      category: cc === "GLOBAL" ? "INTERNATIONAL" : "NATIONAL",
      themeId,
      logoId: themeId,
      priority: 95,
      countries: [cc],
      dateRule: { type: "fixed", month: m, day: d },
      leadDays: 0,
      trailDays: 0,
      greetingTemplate: greetingTemplate || `Happy ${cleanName}, {name}!`,
      greetingBody: greetingBody || `Celebrating ${cleanName} together on NeliPlay!`,
      recommendKeywords: ["family", "drama", "swahili"],
      enabled: true,
    };
    persisted.customEvents = [newEv, ...(persisted.customEvents || [])];
    appendAudit("ADD_CUSTOM_HOLIDAY", `${cleanName} (${cc} ${m}/${d})`);
    savePersisted();
    return { state: evaluateNow(), studio: getAdminStudioData() };
  }

  function adminUpsertPromotion({ title, durationHours = 24, countries = ["GLOBAL"], scope = "ALL_PREMIUM" }) {
    requireAdmin();
    const nowMs = getTrustedNowMs();
    const hours = Math.max(1, Math.min(168, Number(durationHours) || 24));
    const promo = {
      id: `promo_${nowMs}_${Math.random().toString(36).slice(2, 6)}`,
      title: String(title || "Free Celebration Access").trim(),
      countries: Array.isArray(countries) && countries.length > 0 ? countries : ["GLOBAL"],
      scope,
      startsAtMs: nowMs,
      endsAtMs: nowMs + hours * 3_600_000,
      enabled: true,
      terminated: false,
      createdBy: currentUser?.email || "admin",
    };
    persisted.promotions = [promo, ...(persisted.promotions || [])].slice(0, 25);
    appendAudit("PUBLISH_FREE_PROMO", `${promo.title} (${hours}h, ${promo.countries.join(",")})`);
    savePersisted();
    return { state: evaluateNow(), studio: getAdminStudioData(), promotion: promo };
  }

  function adminTerminatePromotion(promoId) {
    requireAdmin();
    persisted.promotions = (persisted.promotions || []).map((p) =>
      p.id === promoId ? { ...p, terminated: true, enabled: false } : p
    );
    appendAudit("TERMINATE_FREE_PROMO", promoId);
    savePersisted();
    return { state: evaluateNow(), studio: getAdminStudioData() };
  }

  /**
   * Isolated Testing Simulator:
   * Previews any country, date, timezone, user name/type, or temporary promotion badge
   * strictly in memory — NEVER mutates persisted preferences, billing, or live promotions!
   */
  function adminStartSimulation({
    countryCode = "TZ",
    year = 2026,
    month = 12,
    day = 25,
    timeZone = "",
    simulatedName = "Baynith",
    userMode = "google", // "google" | "email" | "guest" | "email_only_no_name"
    isFirstTimeVisitor = true,
    includeSampleFreePromo = false,
  } = {}) {
    requireAdmin();
    const safeTz =
      timeZone ||
      SUPPORTED_COUNTRIES.find((c) => c.code === String(countryCode).toUpperCase())?.defaultTz ||
      "UTC";
    const simulatedEpochMs = Date.UTC(Number(year), Number(month) - 1, Number(day), 12, 0, 0);
    let simulatedUser = null;
    if (userMode === "google") {
      simulatedUser = { displayName: simulatedName, email: "sim@neliplay.com", provider: "google" };
    } else if (userMode === "email") {
      simulatedUser = { displayName: simulatedName, email: "sim@neliplay.com", provider: "email" };
    } else if (userMode === "email_only_no_name") {
      simulatedUser = { displayName: "onlyemail@example.com", email: "onlyemail@example.com", provider: "email" };
    }

    simulation = {
      label: `Preview: ${countryCode} • ${year}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`,
      countryCode: String(countryCode).toUpperCase(),
      timeZone: safeTz,
      simulatedEpochMs,
      simulatedUser,
      isFirstTimeVisitor: Boolean(isFirstTimeVisitor),
      simulatedPromotion: includeSampleFreePromo
        ? {
            id: "sim_preview_only",
            title: "Preview Free Celebration Pass (Simulator Only)",
            isSimulationOnly: true,
            startsAtMs: simulatedEpochMs - 3_600_000,
            endsAtMs: simulatedEpochMs + 12 * 3_600_000,
            remainingMs: 12 * 3_600_000,
          }
        : null,
    };
    return evaluateNow({ notifyIfDue: false });
  }

  function adminStopSimulation() {
    simulation = null;
    return evaluateNow({ notifyIfDue: false });
  }

  return {
    FALLBACK_USER_NAME,
    SUPPORTED_COUNTRIES,
    BUILT_IN_EVENTS,
    resolvePersonalizedName,
    computeGregorianEaster,
    syncTrustedServerTime,
    setTrustedServerTimeForTesting,
    getTrustedNowMs,
    recordLaunchSession,
    setUser,
    evaluateNow,
    getState: () => cachedRuntimeState || evaluateNow({ notifyIfDue: false }),
    hasActiveFreeCelebrationAccess,
    updatePreferences,
    setManualCountry,
    resetManualCountry,
    setPreviewTheme,
    restoreOriginalBrandAndTheme,
    dismissWelcomePopup,
    dismissSuperThanks,
    sendTestCelebrationNotification,
    isAdminUser,
    getAdminStudioData,
    adminToggleEvent,
    adminSetIslamicOffset,
    adminAddCustomHoliday,
    adminUpsertPromotion,
    adminTerminatePromotion,
    adminStartSimulation,
    adminStopSimulation,
  };
}

module.exports = {
  FALLBACK_USER_NAME,
  SUPPORTED_COUNTRIES,
  BUILT_IN_EVENTS,
  DEFAULT_CELEBRATION_PREFS,
  computeGregorianEaster,
  resolvePersonalizedName,
  createCelebrationService,
};
