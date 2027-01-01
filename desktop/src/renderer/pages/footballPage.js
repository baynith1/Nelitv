import { el, safeImageUrl, svgIcon } from "../utils/dom.js";

const FOOTBALL_TABS = [
  { id: "live", label: "Live Now" },
  { id: "upcoming", label: "Upcoming" },
  { id: "completed", label: "Ended / Results" },
  { id: "standings", label: "Standings" },
];

function formatKickoffLocal(iso) {
  if (!iso) return "Scheduled";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "Scheduled";
  return d.toLocaleString(undefined, {
    weekday: "short",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function teamCrestNode(team, size = 34) {
  const src = safeImageUrl(team?.logoUrl);
  if (src) {
    return el("img", {
      src,
      alt: team?.name || "Team",
      className: "fb-team-crest",
      style: `width:${size}px;height:${size}px;`,
      loading: "lazy",
    });
  }
  const abbr = String(team?.abbreviation || team?.shortName || team?.name || "FC")
    .slice(0, 3)
    .toUpperCase();
  return el("div", {
    className: "fb-team-crest-fallback",
    style: `width:${size}px;height:${size}px;`,
    text: abbr,
  });
}

function createScoreTickerItem(match, onOpenMatchAnalytics) {
  const isLive = Boolean(match.status?.isLive);
  const isEnded = Boolean(match.status?.isCompleted);
  return el(
    "button",
    {
      type: "button",
      className: `fb-ticker-pill${isLive ? " is-live" : ""}`,
      onClick: () => onOpenMatchAnalytics(match),
    },
    [
      teamCrestNode(match.home, 20),
      el("span", { className: "fb-ticker-abbr", text: match.home?.abbreviation || match.home?.shortName || "HOM" }),
      el("span", {
        className: "fb-ticker-score",
        text: isLive || isEnded ? `${match.home?.score || "0"} - ${match.away?.score || "0"}` : "vs",
      }),
      el("span", { className: "fb-ticker-abbr", text: match.away?.abbreviation || match.away?.shortName || "AWY" }),
      teamCrestNode(match.away, 20),
      el("span", {
        className: `fb-ticker-status${isLive ? " live" : ""}`,
        text: isLive ? match.status?.clock || "LIVE" : isEnded ? "FT" : match.leagueShortName || "SOON",
      }),
    ]
  );
}

export function createFootballMatchCard(match, { onOpenMatchAnalytics }) {
  const isLive = Boolean(match.status?.isLive);
  const isEnded = Boolean(match.status?.isCompleted);
  const hasScore = isLive || isEnded;

  const homeGoals = (match.goals || []).filter((g) => g.teamId === match.home?.id);
  const awayGoals = (match.goals || []).filter((g) => g.teamId === match.away?.id);

  return el(
    "button",
    {
      type: "button",
      className: `fb-match-card${isLive ? " is-live" : isEnded ? " is-ended" : ""}`,
      onClick: () => onOpenMatchAnalytics(match),
    },
    [
      el("div", { className: "fb-match-head" }, [
        el("span", { className: "fb-league-chip", text: match.leagueName || "Football" }),
        el("span", {
          className: `fb-status-pill${isLive ? " live" : isEnded ? " ended" : " upcoming"}`,
          text: isLive
            ? `● ${match.status?.label || "LIVE"}`
            : isEnded
            ? match.status?.label || "FT"
            : formatKickoffLocal(match.kickoffIso),
        }),
      ]),

      el("div", { className: "fb-match-scoreboard" }, [
        el("div", { className: "fb-side home" }, [
          teamCrestNode(match.home, 42),
          el("div", { className: "fb-team-name", text: match.home?.shortName || match.home?.name || "Home" }),
          match.home?.record
            ? el("div", { className: "fb-team-record", text: match.home.record })
            : null,
        ]),

        el("div", { className: "fb-score-center" }, [
          el("div", {
            className: `fb-score-digits${isLive ? " live" : ""}`,
            text: hasScore ? `${match.home?.score || "0"} : ${match.away?.score || "0"}` : "VS",
          }),
          el("div", {
            className: "fb-score-sub",
            text: isLive
              ? "Tap for Live Analytics"
              : isEnded
              ? "Full Time • Tap for Stats"
              : "Tap for Preview & Lineups",
          }),
        ]),

        el("div", { className: "fb-side away" }, [
          teamCrestNode(match.away, 42),
          el("div", { className: "fb-team-name", text: match.away?.shortName || match.away?.name || "Away" }),
          match.away?.record
            ? el("div", { className: "fb-team-record", text: match.away.record })
            : null,
        ]),
      ]),

      homeGoals.length > 0 || awayGoals.length > 0
        ? el("div", { className: "fb-scorers-strip" }, [
            el("div", { className: "fb-scorers-col" }, [
              ...homeGoals.slice(0, 3).map((g) =>
                el("span", {
                  className: "fb-scorer-line",
                  text: `⚽ ${g.scorer} ${g.clock || ""}${g.penalty ? " (P)" : g.ownGoal ? " (OG)" : ""}`,
                })
              ),
            ]),
            el("div", { className: "fb-scorers-col right" }, [
              ...awayGoals.slice(0, 3).map((g) =>
                el("span", {
                  className: "fb-scorer-line",
                  text: `${g.scorer} ${g.clock || ""}${g.penalty ? " (P)" : g.ownGoal ? " (OG)" : ""} ⚽`,
                })
              ),
            ]),
          ])
        : null,

      el("div", { className: "fb-match-foot" }, [
        el("span", {
          className: "fb-venue-text",
          text: [match.venue, match.city].filter(Boolean).join(", ") || match.country || "Official Match",
        }),
        el("span", { className: "fb-analytics-cta", text: "Match Analytics ›" }),
      ]),
    ]
  );
}

/**
 * Live Football Scores, Standings & Analytics Dashboard (Real Public ESPN API).
 * Inspired by ESPN+ live ticker & widescreen Football Hub dashboards.
 */
export function renderFootballDashboard({
  footballState,
  onSelectLeague,
  onSelectSubTab,
  onRefresh,
  onOpenMatchAnalytics,
}) {
  const wrapper = el("div", { className: "fb-dashboard" });
  const leagues = footballState?.leagues || [
    { code: "eng.1", name: "Premier League", shortName: "EPL" },
    { code: "esp.1", name: "La Liga", shortName: "LaLiga" },
    { code: "uefa.champions", name: "UEFA Champions League", shortName: "UCL" },
    { code: "ita.1", name: "Serie A", shortName: "Serie A" },
    { code: "ger.1", name: "Bundesliga", shortName: "Bundesliga" },
    { code: "fra.1", name: "Ligue 1", shortName: "Ligue 1" },
    { code: "caf.champions", name: "CAF Champions League", shortName: "CAF CL" },
    { code: "usa.1", name: "MLS", shortName: "MLS" },
  ];
  const selectedLeague = footballState?.selectedLeague || "all";
  const activeTab = footballState?.activeTab || "live";
  const scoreboard = footballState?.scoreboard || null;
  const standings = footballState?.standings || null;

  const liveMatches = scoreboard?.live || [];
  const upcomingMatches = scoreboard?.upcoming || [];
  const completedMatches = scoreboard?.completed || [];

  // 1. ESPN+-style live score ticker strip across top
  const tickerMatches = [...liveMatches, ...completedMatches.slice(0, 6), ...upcomingMatches.slice(0, 4)].slice(0, 12);
  if (tickerMatches.length > 0) {
    wrapper.appendChild(
      el(
        "div",
        { className: "fb-ticker-bar", "aria-label": "Live score ticker" },
        tickerMatches.map((m) => createScoreTickerItem(m, onOpenMatchAnalytics))
      )
    );
  }

  // 2. League filter row + refresh button
  wrapper.appendChild(
    el("div", { className: "fb-toolbar" }, [
      el("div", { className: "chip-bar", style: "margin-bottom:0;flex:1;" }, [
        el("button", {
          type: "button",
          className: `chip${selectedLeague === "all" ? " active" : ""}`,
          text: "All Top Leagues",
          onClick: () => onSelectLeague("all"),
        }),
        ...leagues.map((l) =>
          el("button", {
            type: "button",
            className: `chip${selectedLeague === l.code ? " active" : ""}`,
            text: l.shortName || l.name,
            title: l.name,
            onClick: () => onSelectLeague(l.code),
          })
        ),
      ]),
      el(
        "button",
        {
          type: "button",
          className: "btn btn-secondary btn-sm",
          disabled: Boolean(footballState?.isLoading),
          onClick: onRefresh,
        },
        [svgIcon("refresh", 14), footballState?.isLoading ? "Syncing..." : "Refresh Scores"]
      ),
    ])
  );

  // 3. Sub-tabs (Live Now | Upcoming | Ended / Results | Standings)
  wrapper.appendChild(
    el(
      "div",
      { className: "fb-tab-row" },
      FOOTBALL_TABS.map((t) => {
        const count =
          t.id === "live"
            ? liveMatches.length
            : t.id === "upcoming"
            ? upcomingMatches.length
            : t.id === "completed"
            ? completedMatches.length
            : (standings?.rows || []).length;
        return el("button", {
          type: "button",
          className: `fb-tab-btn${activeTab === t.id ? " active" : ""}`,
          onClick: () => onSelectSubTab(t.id),
        }, [
          t.id === "live" && liveMatches.length > 0 ? el("span", { className: "live-pulse-dot" }) : null,
          el("span", { text: t.label }),
          count > 0 ? el("span", { className: "fb-tab-count", text: String(count) }) : null,
        ]);
      })
    )
  );

  if (footballState?.isLoading && !scoreboard && activeTab !== "standings") {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("div", { className: "spinner" }),
        el("h3", { text: "Loading Live Football Center" }),
        el("p", { text: "Fetching real-time scores, fixtures, and league standings..." }),
      ])
    );
    return wrapper;
  }

  if (footballState?.error && !scoreboard && activeTab !== "standings") {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", { text: "Football scores temporarily unavailable" }),
        el("p", { text: footballState.error }),
        el("button", { type: "button", className: "btn btn-primary btn-sm", text: "Retry", onClick: onRefresh }),
      ])
    );
    return wrapper;
  }

  if (activeTab === "standings") {
    if (footballState?.isLoadingStandings && !standings?.rows?.length) {
      wrapper.appendChild(
        el("div", { className: "state-card" }, [
          el("div", { className: "spinner" }),
          el("h3", { text: "Loading League Standings..." }),
        ])
      );
      return wrapper;
    }

    const rows = standings?.rows || [];
    if (rows.length === 0) {
      wrapper.appendChild(
        el("div", { className: "state-card" }, [
          el("h3", { text: "No standings available for this competition" }),
          el("p", { text: standings?.error || "Choose a specific league pill above (e.g., EPL, LaLiga, Serie A) to inspect the live table." }),
        ])
      );
      return wrapper;
    }

    wrapper.appendChild(
      el("div", { className: "fb-standings-card" }, [
        el("div", { className: "fb-standings-header" }, [
          el("h3", { text: `${standings.league?.name || "League"} Standings` }),
          el("span", { className: "badge cyan", text: `${rows.length} Clubs` }),
        ]),
        el("div", { className: "fb-table-scroll" }, [
          el("table", { className: "fb-standings-table" }, [
            el("thead", {}, [
              el("tr", {}, [
                el("th", { text: "#" }),
                el("th", { text: "Club" }),
                el("th", { text: "P" }),
                el("th", { text: "W" }),
                el("th", { text: "D" }),
                el("th", { text: "L" }),
                el("th", { text: "GF" }),
                el("th", { text: "GA" }),
                el("th", { text: "GD" }),
                el("th", { text: "PTS" }),
              ]),
            ]),
            el(
              "tbody",
              {},
              rows.map((r) =>
                el("tr", { className: r.rank <= 4 ? "top-zone" : "" }, [
                  el("td", { className: "fb-rank-cell", text: String(r.rank) }),
                  el("td", { className: "fb-club-cell" }, [
                    teamCrestNode({ name: r.teamName, logoUrl: r.logoUrl, shortName: r.shortName }, 22),
                    el("span", { text: r.teamName }),
                  ]),
                  el("td", { text: r.played }),
                  el("td", { text: r.wins }),
                  el("td", { text: r.draws }),
                  el("td", { text: r.losses }),
                  el("td", { text: r.goalsFor }),
                  el("td", { text: r.goalsAgainst }),
                  el("td", { text: r.goalDiff }),
                  el("td", { className: "fb-pts-cell", text: r.points }),
                ])
              )
            ),
          ]),
        ]),
      ])
    );
    return wrapper;
  }

  // Matches Grid (Live, Upcoming, or Completed — ALL tappable for Match Analytics!)
  const activeList =
    activeTab === "live"
      ? liveMatches
      : activeTab === "upcoming"
      ? upcomingMatches
      : completedMatches;

  // Featured split layout on widescreen when we have matches + standings preview
  if (activeList.length === 0) {
    wrapper.appendChild(
      el("div", { className: "state-card" }, [
        el("h3", {
          text:
            activeTab === "live"
              ? "No live matches kicking off right now"
              : activeTab === "upcoming"
              ? "No upcoming fixtures found in this filter"
              : "No recent completed matches in this filter",
        }),
        el("p", {
          text:
            activeTab === "live"
              ? "Switch to Upcoming fixtures or Ended / Results to inspect recent scores, goal scorers, cards, and full match analytics."
              : "Try selecting All Top Leagues above or clicking Refresh Scores.",
        }),
        activeTab === "live" && completedMatches.length > 0
          ? el("button", {
              type: "button",
              className: "btn btn-primary btn-sm",
              text: `View ${completedMatches.length} Completed Results`,
              onClick: () => onSelectSubTab("completed"),
            })
          : null,
      ])
    );
    return wrapper;
  }

  wrapper.appendChild(
    el(
      "div",
      { className: "fb-match-grid" },
      activeList.map((m) => createFootballMatchCard(m, { onOpenMatchAnalytics }))
    )
  );

  return wrapper;
}

/**
 * Full Match Analytics Modal (works for LIVE, UPCOMING, and ENDED matches!).
 * Shows live/final scoreboard, scorers, yellow/red cards, visual possession/shot bars,
 * key match events timeline, and Starting XI lineups.
 */
export function renderFootballAnalyticsModal({ match, analytics, isLoading, error, onRetry, onClose }) {
  const home = analytics?.home || match?.home || {};
  const away = analytics?.away || match?.away || {};
  const status = analytics?.status || match?.status || {};
  const isLive = Boolean(status.isLive);
  const isEnded = Boolean(status.isCompleted);

  const bodyNodes = [];

  // Scoreboard Hero
  bodyNodes.push(
    el("div", { className: "fb-modal-hero" }, [
      el("div", { className: "fb-modal-league-row" }, [
        el("span", { className: "badge cyan", text: match?.leagueName || analytics?.leagueCode || "Football Match" }),
        el("span", {
          className: `fb-status-pill${isLive ? " live" : isEnded ? " ended" : " upcoming"}`,
          text: isLive ? `● LIVE ${status.clock || ""}` : isEnded ? `FULL TIME • ${status.label || "FT"}` : formatKickoffLocal(match?.kickoffIso),
        }),
      ]),
      el("div", { className: "fb-modal-scoreboard" }, [
        el("div", { className: "fb-modal-team" }, [
          teamCrestNode(home, 58),
          el("div", { className: "fb-modal-team-name", text: home.name || "Home" }),
        ]),
        el("div", { className: "fb-modal-score-box" }, [
          el("div", {
            className: `fb-modal-score-num${isLive ? " live" : ""}`,
            text: isLive || isEnded ? `${home.score || "0"} - ${away.score || "0"}` : "VS",
          }),
          analytics?.venue || match?.venue
            ? el("div", {
                className: "fb-modal-venue",
                text: analytics?.venue || match?.venue,
              })
            : null,
        ]),
        el("div", { className: "fb-modal-team" }, [
          teamCrestNode(away, 58),
          el("div", { className: "fb-modal-team-name", text: away.name || "Away" }),
        ]),
      ]),
    ])
  );

  if (isLoading) {
    bodyNodes.push(
      el("div", { className: "state-card compact" }, [
        el("div", { className: "spinner" }),
        el("p", { text: "Loading real match statistics, scorers, cards, and lineups..." }),
      ])
    );
  } else if (error) {
    bodyNodes.push(
      el("div", { className: "state-card compact" }, [
        el("p", { text: error }),
        el("button", { type: "button", className: "btn btn-primary btn-sm", text: "Retry", onClick: onRetry }),
      ])
    );
  } else if (analytics) {
    // 1. Visual Match Statistics Bars (Possession, Shots, Corners, Fouls, Cards, Saves)
    if (Array.isArray(analytics.stats) && analytics.stats.length > 0) {
      bodyNodes.push(
        el("div", { className: "fb-analytics-section" }, [
          el("h3", { className: "details-section-title", text: "Live & Match Analytics" }),
          el(
            "div",
            { className: "fb-stat-bars" },
            analytics.stats.map((st) => {
              const hNum = parseFloat(String(st.home).replace(/[^0-9.]/g, "")) || 0;
              const aNum = parseFloat(String(st.away).replace(/[^0-9.]/g, "")) || 0;
              const total = hNum + aNum;
              const hPct = total > 0 ? Math.round((hNum / total) * 100) : 50;
              return el("div", { className: "fb-stat-row" }, [
                el("div", { className: "fb-stat-labels" }, [
                  el("span", { className: "fb-stat-val home", text: st.home }),
                  el("span", { className: "fb-stat-name", text: st.label }),
                  el("span", { className: "fb-stat-val away", text: st.away }),
                ]),
                el("div", { className: "fb-stat-track" }, [
                  el("div", { className: "fb-stat-fill home", style: `width:${hPct}%` }),
                  el("div", { className: "fb-stat-fill away", style: `width:${100 - hPct}%` }),
                ]),
              ]);
            })
          ),
        ])
      );
    }

    // 2. Key Match Events (Goal Scorers, Yellow/Red Cards, Substitutions)
    if (Array.isArray(analytics.keyEvents) && analytics.keyEvents.length > 0) {
      bodyNodes.push(
        el("div", { className: "fb-analytics-section" }, [
          el("h3", { className: "details-section-title", text: "Goals, Cards & Key Moments" }),
          el(
            "div",
            { className: "fb-events-list" },
            analytics.keyEvents.map((ev) => {
              const typeLower = String(ev.type || "").toLowerCase();
              const icon = ev.scoringPlay || typeLower.includes("goal")
                ? "⚽"
                : typeLower.includes("red")
                ? "🟥"
                : typeLower.includes("yellow")
                ? "🟨"
                : "•";
              return el("div", { className: `fb-event-row${ev.scoringPlay ? " goal" : ""}` }, [
                el("span", { className: "fb-event-clock", text: ev.clock || "—" }),
                el("span", { className: "fb-event-icon", text: icon }),
                el("div", { className: "fb-event-text" }, [
                  el("div", { style: "font-weight:700;font-size:13px;", text: ev.type || "Match Event" }),
                  ev.text ? el("div", { style: "font-size:12px;color:var(--text-secondary);", text: ev.text }) : null,
                ]),
              ]);
            })
          ),
        ])
      );
    }

    // 3. Starting XI Lineups
    const validRosters = (analytics.rosters || []).filter((r) => r.starters && r.starters.length > 0);
    if (validRosters.length > 0) {
      bodyNodes.push(
        el("div", { className: "fb-analytics-section" }, [
          el("h3", { className: "details-section-title", text: "Starting Lineups" }),
          el(
            "div",
            { className: "fb-lineups-grid" },
            validRosters.map((r) =>
              el("div", { className: "fb-lineup-card" }, [
                el("div", { className: "fb-lineup-head" }, [
                  el("strong", { text: r.teamName }),
                  r.formation ? el("span", { className: "badge muted", text: r.formation }) : null,
                ]),
                el(
                  "div",
                  { className: "fb-lineup-list" },
                  r.starters.map((p) =>
                    el("div", { className: "fb-player-row" }, [
                      el("span", { className: "fb-jersey", text: p.jersey || "•" }),
                      el("span", { className: "fb-player-name", text: p.name }),
                      p.position ? el("span", { className: "fb-player-pos", text: p.position }) : null,
                    ])
                  )
                ),
              ])
            )
          ),
        ])
      );
    }

    if (
      (!analytics.stats || analytics.stats.length === 0) &&
      (!analytics.keyEvents || analytics.keyEvents.length === 0) &&
      validRosters.length === 0
    ) {
      bodyNodes.push(
        el("div", { className: "state-card compact" }, [
          el("p", {
            text: "Detailed match statistics and lineups will appear here once published by the match feed.",
          }),
        ])
      );
    }
  }

  return el(
    "div",
    {
      className: "modal-backdrop",
      onClick: (e) => {
        if (e.target === e.currentTarget) onClose();
      },
    },
    [
      el("div", { className: "modal-card fb-analytics-modal" }, [
        el("div", { className: "modal-header" }, [
          el("h2", { className: "modal-title", text: "Match Center & Live Analytics" }),
          el(
            "button",
            {
              type: "button",
              className: "header-icon-btn",
              "aria-label": "Close match analytics",
              onClick: onClose,
            },
            [svgIcon("close", 18)]
          ),
        ]),
        el("div", { className: "fb-modal-scroll" }, bodyNodes),
      ]),
    ]
  );
}
