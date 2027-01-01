/**
 * NeliPlay Desktop — Real Live Football Scores & Analytics Service.
 *
 * Uses official public ESPN Soccer API endpoints (100% free, no private key required):
 * - Scoreboard: https://site.api.espn.com/apis/site/v2/sports/soccer/{league}/scoreboard
 * - Match Summary & Stats: https://site.api.espn.com/apis/site/v2/sports/soccer/{league}/summary?event={id}
 * - Standings: https://site.api.espn.com/apis/v2/sports/soccer/{league}/standings
 *
 * Strictly zero invented/mocked scores or standings.
 */

const ESPN_SITE_BASE = "https://site.api.espn.com/apis/site/v2/sports/soccer";
const ESPN_STANDINGS_BASE = "https://site.api.espn.com/apis/v2/sports/soccer";

const FOOTBALL_LEAGUES = Object.freeze([
  { code: "eng.1", name: "Premier League", country: "England", shortName: "EPL" },
  { code: "esp.1", name: "La Liga", country: "Spain", shortName: "LaLiga" },
  { code: "uefa.champions", name: "UEFA Champions League", country: "Europe", shortName: "UCL" },
  { code: "ita.1", name: "Serie A", country: "Italy", shortName: "Serie A" },
  { code: "ger.1", name: "Bundesliga", country: "Germany", shortName: "Bundesliga" },
  { code: "fra.1", name: "Ligue 1", country: "France", shortName: "Ligue 1" },
  { code: "caf.champions", name: "CAF Champions League", country: "Africa", shortName: "CAF CL" },
  { code: "usa.1", name: "MLS", country: "USA", shortName: "MLS" },
]);

async function fetchJsonSafe(fetchImpl, url, timeoutMs = 8000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetchImpl(url, {
      headers: {
        Accept: "application/json",
        "User-Agent": "NeliPlay-Desktop/1.0",
      },
      signal: controller.signal,
    });
    if (!res.ok) {
      throw new Error(`HTTP ${res.status}`);
    }
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

function normalizeMatchStatus(statusObj) {
  const state = String(statusObj?.type?.state || "").toLowerCase();
  const detail = String(statusObj?.type?.shortDetail || statusObj?.type?.detail || "").trim();
  const clock = String(statusObj?.displayClock || "").trim();
  const completed = Boolean(statusObj?.type?.completed);

  if (state === "in") {
    return {
      bucket: "live",
      label: detail || (clock ? `${clock}'` : "LIVE"),
      clock: clock || detail || "LIVE",
      isLive: true,
      isCompleted: false,
    };
  }
  if (state === "post" || completed) {
    return {
      bucket: "completed",
      label: detail || "FT",
      clock: "FT",
      isLive: false,
      isCompleted: true,
    };
  }
  return {
    bucket: "upcoming",
    label: detail || "Scheduled",
    clock: "",
    isLive: false,
    isCompleted: false,
  };
}

function parseCompetitor(comp) {
  const team = comp?.team || {};
  const records = Array.isArray(comp?.records) ? comp.records : [];
  const overallRecord = records.find((r) => r?.type === "total")?.summary || records[0]?.summary || "";
  return {
    id: String(team.id || ""),
    name: String(team.displayName || team.shortDisplayName || team.name || "Unknown Team"),
    shortName: String(team.shortDisplayName || team.abbreviation || team.name || ""),
    abbreviation: String(team.abbreviation || "").slice(0, 4).toUpperCase(),
    logoUrl: String(team.logo || (Array.isArray(team.logos) ? team.logos[0]?.href : "") || ""),
    color: team.color ? `#${String(team.color).replace(/^#/, "")}` : "",
    score: comp?.score !== undefined && comp?.score !== null ? String(comp.score) : "",
    winner: Boolean(comp?.winner),
    form: String(comp?.form || ""),
    record: String(overallRecord),
    homeAway: String(comp?.homeAway || ""),
  };
}

function parseScoreboardEvents(payload, leagueMeta) {
  const events = Array.isArray(payload?.events) ? payload.events : [];
  const matches = [];
  for (const ev of events) {
    const competition = Array.isArray(ev?.competitions) ? ev.competitions[0] : null;
    if (!competition) continue;
    const competitors = Array.isArray(competition.competitors) ? competition.competitors : [];
    const homeRaw = competitors.find((c) => c.homeAway === "home") || competitors[0];
    const awayRaw = competitors.find((c) => c.homeAway === "away") || competitors[1];
    if (!homeRaw || !awayRaw) continue;

    const status = normalizeMatchStatus(competition.status || ev.status);
    const home = parseCompetitor(homeRaw);
    const away = parseCompetitor(awayRaw);
    const details = Array.isArray(competition.details) ? competition.details : [];
    const goals = details
      .filter((d) => d?.scoringPlay || /goal/i.test(String(d?.type?.text || "")))
      .slice(0, 12)
      .map((d) => ({
        clock: String(d?.clock?.displayValue || ""),
        teamId: String(d?.team?.id || ""),
        scorer: String(
          d?.athletesInvolved?.[0]?.displayName ||
            d?.athletesInvolved?.[0]?.shortName ||
            d?.type?.text ||
            "Goal"
        ),
        penalty: Boolean(d?.penaltyKick),
        ownGoal: Boolean(d?.ownGoal),
      }));

    matches.push({
      id: String(ev.id || `${leagueMeta.code}_${matches.length}`),
      leagueCode: leagueMeta.code,
      leagueName: leagueMeta.name,
      leagueShortName: leagueMeta.shortName,
      country: leagueMeta.country,
      name: String(ev.name || `${home.name} vs ${away.name}`),
      kickoffIso: String(ev.date || competition.date || ""),
      venue: String(competition.venue?.fullName || ""),
      city: String(competition.venue?.address?.city || ""),
      broadcasts: (competition.broadcasts || [])
        .flatMap((b) => (Array.isArray(b.names) ? b.names : []))
        .filter(Boolean)
        .slice(0, 3),
      status,
      home,
      away,
      goals,
    });
  }
  return matches;
}

function parseStandingsPayload(payload, leagueMeta) {
  const children = Array.isArray(payload?.children) ? payload.children : [];
  const primary = children[0] || payload;
  const entries = Array.isArray(primary?.standings?.entries)
    ? primary.standings.entries
    : Array.isArray(payload?.standings?.entries)
    ? payload.standings.entries
    : [];

  const getStat = (stats, names) => {
    for (const n of names) {
      const found = (stats || []).find(
        (s) =>
          String(s?.name || "").toLowerCase() === n ||
          String(s?.abbreviation || "").toLowerCase() === n
      );
      if (found) return found.displayValue ?? String(found.value ?? "");
    }
    return "0";
  };

  return entries
    .map((entry, idx) => {
      const team = entry?.team || {};
      const stats = Array.isArray(entry?.stats) ? entry.stats : [];
      const rank = Number(getStat(stats, ["rank"]) || idx + 1);
      return {
        rank,
        teamId: String(team.id || ""),
        teamName: String(team.displayName || team.shortDisplayName || team.name || "Team"),
        shortName: String(team.shortDisplayName || team.abbreviation || team.name || ""),
        logoUrl: String(team.logos?.[0]?.href || team.logo || ""),
        played: getStat(stats, ["gamesplayed", "gp"]),
        wins: getStat(stats, ["wins", "w"]),
        draws: getStat(stats, ["ties", "draws", "d"]),
        losses: getStat(stats, ["losses", "l"]),
        goalsFor: getStat(stats, ["pointsfor", "gf"]),
        goalsAgainst: getStat(stats, ["pointsagainst", "ga"]),
        goalDiff: getStat(stats, ["pointdifferential", "gd"]),
        points: getStat(stats, ["points", "pts", "p"]),
        note: String(entry?.note?.description || ""),
      };
    })
    .sort((a, b) => a.rank - b.rank);
}

function parseMatchSummaryAnalytics(payload, leagueCode, eventId) {
  const headerComp = payload?.header?.competitions?.[0] || {};
  const competitors = Array.isArray(headerComp.competitors) ? headerComp.competitors : [];
  const homeRaw = competitors.find((c) => c.homeAway === "home") || competitors[0] || {};
  const awayRaw = competitors.find((c) => c.homeAway === "away") || competitors[1] || {};
  const home = parseCompetitor(homeRaw);
  const away = parseCompetitor(awayRaw);
  const status = normalizeMatchStatus(headerComp.status || {});

  const boxTeams = Array.isArray(payload?.boxscore?.teams) ? payload.boxscore.teams : [];
  const homeBox = boxTeams.find((t) => String(t?.team?.id) === home.id) || boxTeams[0];
  const awayBox = boxTeams.find((t) => String(t?.team?.id) === away.id) || boxTeams[1];

  const statLabelOrder = [
    ["possessionPct", "Possession %"],
    ["totalShots", "Total Shots"],
    ["shotsOnTarget", "Shots on Target"],
    ["wonCorners", "Corners"],
    ["foulsCommitted", "Fouls"],
    ["yellowCards", "Yellow Cards"],
    ["redCards", "Red Cards"],
    ["offsides", "Offsides"],
    ["saves", "Saves"],
    ["accuratePasses", "Accurate Passes"],
  ];

  const findStatVal = (box, key) => {
    const arr = Array.isArray(box?.statistics) ? box.statistics : [];
    const found = arr.find((s) => String(s?.name || "").toLowerCase() === key.toLowerCase());
    return found ? String(found.displayValue ?? found.value ?? "0") : null;
  };

  const stats = [];
  for (const [key, label] of statLabelOrder) {
    const hv = findStatVal(homeBox, key);
    const av = findStatVal(awayBox, key);
    if (hv !== null || av !== null) {
      stats.push({ key, label, home: hv ?? "0", away: av ?? "0" });
    }
  }

  const keyEvents = (Array.isArray(payload?.keyEvents) ? payload.keyEvents : [])
    .slice(0, 20)
    .map((ev) => ({
      clock: String(ev?.clock?.displayValue || ""),
      type: String(ev?.type?.text || ""),
      teamId: String(ev?.team?.id || ""),
      text: String(ev?.text || ev?.shortText || ""),
      scoringPlay: Boolean(ev?.scoringPlay),
    }));

  const rosters = (Array.isArray(payload?.rosters) ? payload.rosters : []).map((r) => ({
    teamId: String(r?.team?.id || ""),
    teamName: String(r?.team?.displayName || r?.team?.name || ""),
    formation: String(r?.formation || ""),
    starters: (Array.isArray(r?.roster) ? r.roster : [])
      .filter((p) => p?.starter)
      .slice(0, 11)
      .map((p) => ({
        name: String(p?.athlete?.displayName || p?.athlete?.shortName || ""),
        jersey: String(p?.jersey || ""),
        position: String(p?.position?.abbreviation || ""),
      })),
  }));

  return {
    eventId: String(eventId),
    leagueCode: String(leagueCode),
    venue: String(payload?.gameInfo?.venue?.fullName || ""),
    attendance: Number(payload?.gameInfo?.attendance || 0),
    status,
    home,
    away,
    stats,
    keyEvents,
    rosters,
    fetchedAt: new Date().toISOString(),
  };
}

function createFootballService({ fetchImpl = global.fetch } = {}) {
  const scoreboardCache = new Map();
  const standingsCache = new Map();
  const summaryCache = new Map();
  const SCOREBOARD_TTL_MS = 45_000;
  const STANDINGS_TTL_MS = 10 * 60_000;
  const SUMMARY_TTL_MS = 30_000;

  async function getScoreboard({ leagueCode = "all", force = false } = {}) {
    const key = String(leagueCode || "all").trim().toLowerCase();
    const cached = scoreboardCache.get(key);
    if (!force && cached && Date.now() - cached.ts < SCOREBOARD_TTL_MS) {
      return { ...cached.data, fromCache: true };
    }

    const targets =
      key === "all"
        ? FOOTBALL_LEAGUES.slice(0, 6)
        : FOOTBALL_LEAGUES.filter((l) => l.code === key);
    const activeLeagues = targets.length > 0 ? targets : [FOOTBALL_LEAGUES[0]];

    const settled = await Promise.allSettled(
      activeLeagues.map(async (league) => {
        const payload = await fetchJsonSafe(
          fetchImpl,
          `${ESPN_SITE_BASE}/${encodeURIComponent(league.code)}/scoreboard`,
          7500
        );
        return parseScoreboardEvents(payload, league);
      })
    );

    const allMatches = [];
    let successCount = 0;
    let lastError = "";
    for (const res of settled) {
      if (res.status === "fulfilled") {
        successCount += 1;
        allMatches.push(...res.value);
      } else {
        lastError = res.reason?.message || "Football data temporarily unreachable.";
      }
    }

    if (successCount === 0) {
      return {
        ok: false,
        error: lastError || "Could not load live football scores. Check your internet connection.",
        leagues: FOOTBALL_LEAGUES,
        selectedLeague: key,
        live: [],
        upcoming: [],
        completed: [],
        fetchedAt: new Date().toISOString(),
      };
    }

    const live = allMatches.filter((m) => m.status.bucket === "live");
    const upcoming = allMatches
      .filter((m) => m.status.bucket === "upcoming")
      .sort((a, b) => Date.parse(a.kickoffIso || 0) - Date.parse(b.kickoffIso || 0));
    const completed = allMatches
      .filter((m) => m.status.bucket === "completed")
      .sort((a, b) => Date.parse(b.kickoffIso || 0) - Date.parse(a.kickoffIso || 0));

    const data = {
      ok: true,
      leagues: FOOTBALL_LEAGUES,
      selectedLeague: key,
      live,
      upcoming,
      completed,
      totalMatches: allMatches.length,
      fetchedAt: new Date().toISOString(),
      fromCache: false,
    };

    scoreboardCache.set(key, { ts: Date.now(), data });
    return data;
  }

  async function getLeagueStandings({ leagueCode = "eng.1", force = false } = {}) {
    const league = FOOTBALL_LEAGUES.find((l) => l.code === leagueCode) || FOOTBALL_LEAGUES[0];
    const cached = standingsCache.get(league.code);
    if (!force && cached && Date.now() - cached.ts < STANDINGS_TTL_MS) {
      return { ...cached.data, fromCache: true };
    }
    try {
      const payload = await fetchJsonSafe(
        fetchImpl,
        `${ESPN_STANDINGS_BASE}/${encodeURIComponent(league.code)}/standings`,
        8000
      );
      const rows = parseStandingsPayload(payload, league);
      const data = {
        ok: true,
        league,
        rows,
        fetchedAt: new Date().toISOString(),
        fromCache: false,
      };
      standingsCache.set(league.code, { ts: Date.now(), data });
      return data;
    } catch (err) {
      return {
        ok: false,
        league,
        rows: [],
        error: err?.message || `Unable to load ${league.name} standings right now.`,
      };
    }
  }

  async function getMatchAnalytics({ leagueCode, eventId, force = false } = {}) {
    const safeLeague = String(leagueCode || "eng.1").trim();
    const safeEvent = String(eventId || "").trim();
    if (!safeEvent) {
      return { ok: false, error: "Invalid match identifier." };
    }
    const cacheKey = `${safeLeague}::${safeEvent}`;
    const cached = summaryCache.get(cacheKey);
    if (!force && cached && Date.now() - cached.ts < SUMMARY_TTL_MS) {
      return { ok: true, ...cached.data, fromCache: true };
    }
    try {
      const payload = await fetchJsonSafe(
        fetchImpl,
        `${ESPN_SITE_BASE}/${encodeURIComponent(safeLeague)}/summary?event=${encodeURIComponent(safeEvent)}`,
        8500
      );
      const summary = parseMatchSummaryAnalytics(payload, safeLeague, safeEvent);
      summaryCache.set(cacheKey, { ts: Date.now(), data: summary });
      return { ok: true, ...summary, fromCache: false };
    } catch (err) {
      return {
        ok: false,
        error: err?.message || "Unable to load match statistics right now.",
      };
    }
  }

  async function searchFootball({ query = "" } = {}) {
    const clean = String(query || "").trim();
    if (clean.length < 2) {
      return { ok: true, query: clean, matches: [], teams: [], players: [] };
    }
    const qLower = clean.toLowerCase();

    // 1. Search real matches across current scoreboards (live, upcoming, completed)
    let matchedEvents = [];
    try {
      const board = await getScoreboard({ leagueCode: "all", force: false });
      const pool = [...(board.live || []), ...(board.upcoming || []), ...(board.completed || [])];
      matchedEvents = pool
        .filter((m) => {
          const hay = [
            m.name,
            m.leagueName,
            m.leagueShortName,
            m.country,
            m.venue,
            m.home?.name,
            m.home?.shortName,
            m.away?.name,
            m.away?.shortName,
            ...(m.goals || []).map((g) => g.scorer),
          ]
            .filter(Boolean)
            .join(" ")
            .toLowerCase();
          return hay.includes(qLower);
        })
        .slice(0, 12);
    } catch {
      matchedEvents = [];
    }

    // 2. Search real soccer teams & players via public ESPN Search API
    const teams = [];
    const players = [];
    try {
      const url = `https://site.web.api.espn.com/apis/common/v3/search?query=${encodeURIComponent(
        clean
      )}&limit=14&sport=soccer`;
      const payload = await fetchJsonSafe(fetchImpl, url, 4500);
      const items = Array.isArray(payload?.items) ? payload.items : [];
      for (const item of items) {
        const type = String(item?.type || "").toLowerCase();
        const sport = String(item?.sport || "").toLowerCase();
        if (sport && sport !== "soccer" && sport !== "football") continue;
        if (type === "team") {
          teams.push({
            id: String(item.id || ""),
            name: String(item.displayName || item.name || ""),
            league: String(item.league || item.description || "Football"),
            logoUrl: String(item.image?.default || item.logos?.[0]?.href || ""),
            abbreviation: String(item.abbreviation || ""),
          });
        } else if (type === "player" || type === "athlete") {
          players.push({
            id: String(item.id || ""),
            name: String(item.displayName || item.name || ""),
            team: String(item.teamRelationships?.[0]?.core?.displayName || item.description || ""),
            league: String(item.league || "Football"),
            imageUrl: String(item.image?.default || ""),
            position: String(item.position || ""),
          });
        }
      }
    } catch {
      // Fallback: derive unique teams from matched scoreboard fixtures
      const seen = new Set();
      for (const m of matchedEvents) {
        for (const side of [m.home, m.away]) {
          if (side && side.name && side.name.toLowerCase().includes(qLower) && !seen.has(side.name)) {
            seen.add(side.name);
            teams.push({
              id: side.id,
              name: side.name,
              league: m.leagueName,
              logoUrl: side.logoUrl,
              abbreviation: side.abbreviation,
            });
          }
        }
      }
    }

    return {
      ok: true,
      query: clean,
      matches: matchedEvents,
      teams: teams.slice(0, 8),
      players: players.slice(0, 8),
    };
  }

  return {
    getLeagues: () => FOOTBALL_LEAGUES,
    getScoreboard,
    getLeagueStandings,
    getMatchAnalytics,
    searchFootball,
  };
}

module.exports = {
  FOOTBALL_LEAGUES,
  parseScoreboardEvents,
  parseStandingsPayload,
  parseMatchSummaryAnalytics,
  createFootballService,
};
