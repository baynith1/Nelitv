import { el, clearChildren, svgIcon } from "./utils/dom.js";
import { createSidebar } from "./components/sidebar.js";
import { createHeader, renderAndroidInstallQrModal } from "./components/header.js";
import { createDesktopPlayer } from "./components/player.js";
import {
  renderHomePage,
  renderCategoryPage,
  renderLiveTvPage,
  renderContentDetailsModal,
} from "./pages/homeAndCatalog.js";
import { renderFootballAnalyticsModal } from "./pages/footballPage.js";
import { renderSearchPage } from "./pages/searchPage.js";
import { renderLibraryPage } from "./pages/libraryPage.js";
import { renderMeAndSettingsPage } from "./pages/meAndSettingsPage.js";
import {
  applyFestiveDesktopTheme,
  renderDesktopCelebrationModal,
  renderDesktopSuperThanksModal,
} from "./components/celebrationUi.js";

const api = window.neliDesktop;

const state = {
  route: "home",
  appInfo: {
    appName: "NeliPlay",
    version: "1.0.0",
    tagline: "Your Home of Entertainment.",
    adsEnabled: false,
    forceUpdateEnabled: false,
  },
  isOffline: typeof navigator !== "undefined" ? !navigator.onLine : false,
  sidebarCollapsed: window.innerWidth < 1100,
  catalog: [],
  channels: [],
  shelves: null,
  isLoadingCatalog: true,
  catalogError: "",
  heroIndex: 0,
  selectedGenreByRoute: {},
  categoryFiltersByRoute: {},
  selectedLiveCategory: "All",
  liveTvSubTab: "channels", // "channels" | "football"

  // Live Football Scores, Standings & Analytics state (Real ESPN API)
  football: {
    selectedLeague: "all",
    activeTab: "live", // "live" | "upcoming" | "completed" | "standings"
    scoreboard: null,
    standings: null,
    leagues: [],
    isLoading: false,
    isLoadingStandings: false,
    error: "",
  },

  // Universal Search state (Movies, Series, Short TV, Midnight 18+, Live TV, Football Teams/Matches/Players)
  searchQuery: "",
  searchFilter: "all",
  searchGenre: "All",
  searchYear: "all",
  searchSort: "relevance",
  searchAvailableGenres: ["All"],
  searchResults: [],
  searchFootballResults: { matches: [], teams: [], players: [] },
  searchSuggestions: [],
  isSearching: false,

  // Library & Private In-App Downloads
  libraryTab: "downloads",
  library: {
    continueWatching: [],
    watchHistory: [],
    watched: [],
    favorites: [],
    saved: [],
    episodeProgress: {},
    searchHistory: [],
    downloads: [],
  },
  downloads: [],

  // Full Auth (Google + Email Login + Registration + Password Reset) & Settings
  user: null,
  authMode: "chooser",
  authConfigStatus: null,
  authBusy: false,
  authError: "",
  authSuccess: "",
  meAuthModalOpen: false,
  mePayModalOpen: false,
  meSettingsOpen: false,
  settings: null,

  // Location & Regional Content
  region: null,
  supportedCountries: [],
  locationBusy: false,
  locationNotice: "",

  // Subscription & Payments (reuses existing NeliPlay backend)
  paymentOptions: null,
  subscription: null,
  selectedPlanId: "WEEKLY_3000",
  paymentBusy: false,
  paymentError: "",
  paymentSuccess: "",

  // Notifications & Independent Windows Auto-Updater (NO force update popup)
  notificationCategories: [],
  notifications: [],
  unreadNotifications: 0,
  windowsUpdate: null,
  updaterState: null,
  checkingWindowsUpdate: false,
  windowsUpdateProgress: null,

  // Global Celebration Engine & Authorized Admin Studio
  celebrationState: null,
  celebrationStudioData: null,

  // Active modal
  activeModal: null, // null | { type: "qr" | "details" | "football_analytics" | "close" | "notifications" | "windows_update" | "celebration" | "super_thanks", ... }
};

const sidebarMount = document.getElementById("sidebar-mount");
const headerMount = document.getElementById("header-mount");
const pageMount = document.getElementById("page-mount");
const modalRoot = document.getElementById("modal-root");
const playerRoot = document.getElementById("player-root");
const toastRoot = document.getElementById("toast-root");

function showToast(message, kind = "info") {
  const toast = el("div", { className: `toast ${kind}`, text: message });
  toastRoot.appendChild(toast);
  setTimeout(() => {
    toast.remove();
  }, 4200);
}

function saveRecoveryState(playback = undefined) {
  if (!api?.saveRecoverySnapshot) return;
  const activePlayback =
    playback !== undefined
      ? playback
      : player.isOpen()
      ? (() => {
          const s = player.getActiveSession();
          return s
            ? {
                item: s.item,
                episode: s.episode,
                positionSec: s.resumeAtSec || 0,
                isLive: s.isLive,
                isOffline: s.isOffline,
              }
            : null;
        })()
      : null;
  api
    .saveRecoverySnapshot({
      cleanExit: false,
      route: state.route,
      libraryTab: state.libraryTab,
      liveTvSubTab: state.liveTvSubTab,
      playback: activePlayback,
    })
    .catch(() => {});
}

function navigateTo(routeId, { libraryTab = "", liveTvSubTab = "" } = {}) {
  state.route = routeId || "home";
  if (routeId === "library" && libraryTab) {
    state.libraryTab = libraryTab;
  }
  if (routeId === "live_tv" && liveTvSubTab) {
    state.liveTvSubTab = liveTvSubTab;
    if (liveTvSubTab === "football" && !state.football.scoreboard) {
      loadFootballScoreboard(false);
    }
  }
  sidebar.setActive(state.route);
  syncHeader();
  renderCurrentPage();
  pageMount.scrollTo({ top: 0 });
  saveRecoveryState();
}

const header = createHeader(headerMount, {
  onLogoClick: () => navigateTo("home"),
  onQuickNav: (tabId) => {
    if (tabId === "football") {
      navigateTo("live_tv", { liveTvSubTab: "football" });
    } else if (tabId === "live_tv") {
      navigateTo("live_tv", { liveTvSubTab: "channels" });
    } else {
      navigateTo(tabId);
    }
  },
  onQuickSearch: () => navigateTo("search"),
  onSubmitSearch: (q) => {
    navigateTo("search");
    if (q) {
      scheduleSearch(q, state.searchFilter, false);
    }
  },
  onRetryConnection: () => retryConnection(),
  onOpenQrPopup: openAndroidInstallQrPopup,
  onOpenWindowsUpdate: () => openWindowsUpdateModal(),
  onOpenNotifications: () => {
    state.unreadNotifications = 0;
    syncHeader();
    state.activeModal = { type: "notifications" };
    renderModal();
  },
  onOpenMe: () => navigateTo("me"),
});

const sidebar = createSidebar(sidebarMount, {
  onNavigate: (routeId) => navigateTo(routeId),
  onOpenQrPopup: openAndroidInstallQrPopup,
  onCollapseChange: (collapsed) => {
    state.sidebarCollapsed = collapsed;
    syncHeader();
  },
});

const player = createDesktopPlayer(playerRoot, {
  getLiveChannels: () => state.channels || [],
  getEpisodeProgressMap: () => state.library?.episodeProgress || {},
  onPlaybackSnapshot: (snap) => {
    saveRecoveryState(snap);
  },
  onRecordProgress: async (payload) => {
    const updatedLib = await api.recordWatchProgress(payload);
    state.library = updatedLib;
    state.shelves = await api.getHomeShelves();
  },
  onClose: async () => {
    saveRecoveryState(null);
    state.library = await api.getLibrary();
    state.shelves = await api.getHomeShelves();
    if (state.route === "home" || state.route === "library") {
      renderCurrentPage();
    }
  },
});

function syncHeader() {
  if (!header) return;
  header.update({
    appInfo: state.appInfo,
    activeRoute: state.route,
    liveTvSubTab: state.liveTvSubTab,
    sidebarCollapsed: state.sidebarCollapsed,
    isOffline: state.isOffline,
    user: state.user,
    notifications: state.notifications,
    unreadNotifications: state.unreadNotifications,
    windowsUpdate: state.windowsUpdate,
    celebrationState: state.celebrationState,
    searchQuery: state.searchQuery,
  });
  sidebar.setBrandBranding({
    logoUrl: state.appInfo?.brandLogoDataUrl || "",
    themeId: state.celebrationState?.effectiveLogoId || "default",
  });
}

async function checkOfflineStatus() {
  const browserOnline = typeof navigator === "undefined" ? true : navigator.onLine !== false;
  let mainOnline = true;
  try {
    const net = await api.getNetworkStatus();
    if (net && typeof net.online === "boolean") mainOnline = net.online;
  } catch {
    mainOnline = browserOnline;
  }
  state.isOffline = !(browserOnline && mainOnline);
  syncHeader();
  return state.isOffline;
}

async function retryConnection() {
  const stillOffline = await checkOfflineStatus();
  if (stillOffline) {
    showToast("Still offline. Your downloaded videos are ready in Library → Downloads.", "error");
    renderCurrentPage();
    return;
  }
  showToast("Back online! Syncing NeliPlay catalog...", "success");
  await loadCatalog(true);
  if (state.route === "live_tv" && state.liveTvSubTab === "football") {
    loadFootballScoreboard(true);
  }
}

async function loadFootballScoreboard(force = false) {
  state.football.isLoading = true;
  state.football.error = "";
  if (state.route === "live_tv" && state.liveTvSubTab === "football") {
    renderCurrentPage();
  }
  try {
    const res = await api.getFootballScoreboard({
      leagueCode: state.football.selectedLeague,
      force,
    });
    if (res && res.ok) {
      state.football.scoreboard = res;
      state.football.leagues = res.leagues || state.football.leagues;
      if (state.football.activeTab === "live" && (!res.live || res.live.length === 0)) {
        if (res.completed && res.completed.length > 0) {
          state.football.activeTab = "completed";
        } else if (res.upcoming && res.upcoming.length > 0) {
          state.football.activeTab = "upcoming";
        }
      }
    } else {
      state.football.error = res?.error || "Unable to load live football scores right now.";
    }
  } catch (err) {
    state.football.error = err?.message || "Football scores temporarily unavailable.";
  } finally {
    state.football.isLoading = false;
    if (state.route === "live_tv" && state.liveTvSubTab === "football") {
      renderCurrentPage();
    }
  }
}

async function loadFootballStandings(force = false) {
  state.football.isLoadingStandings = true;
  if (state.route === "live_tv" && state.liveTvSubTab === "football") {
    renderCurrentPage();
  }
  try {
    const targetLeague =
      state.football.selectedLeague === "all" ? "eng.1" : state.football.selectedLeague;
    const res = await api.getFootballStandings({ leagueCode: targetLeague, force });
    state.football.standings = res;
  } catch (err) {
    state.football.standings = { ok: false, rows: [], error: err?.message || "Unable to load standings." };
  } finally {
    state.football.isLoadingStandings = false;
    if (state.route === "live_tv" && state.liveTvSubTab === "football") {
      renderCurrentPage();
    }
  }
}

async function openFootballMatchAnalytics(match, force = false) {
  if (!match || !match.id) return;
  state.activeModal = {
    type: "football_analytics",
    match,
    analytics: null,
    isLoading: true,
    error: "",
  };
  renderModal();
  try {
    const res = await api.getFootballAnalytics({
      leagueCode: match.leagueCode || "eng.1",
      eventId: match.id,
      force,
    });
    if (state.activeModal?.type === "football_analytics" && state.activeModal.match?.id === match.id) {
      if (res && res.ok) {
        state.activeModal = {
          type: "football_analytics",
          match,
          analytics: res,
          isLoading: false,
          error: "",
        };
      } else {
        state.activeModal = {
          type: "football_analytics",
          match,
          analytics: null,
          isLoading: false,
          error: res?.error || "Could not load match analytics right now.",
        };
      }
      renderModal();
    }
  } catch (err) {
    if (state.activeModal?.type === "football_analytics" && state.activeModal.match?.id === match.id) {
      state.activeModal = {
        type: "football_analytics",
        match,
        analytics: null,
        isLoading: false,
        error: err?.message || "Could not load match analytics.",
      };
      renderModal();
    }
  }
}

async function refreshCelebrationState({ allowOpenModal = false } = {}) {
  try {
    const next = await api.getCelebrationState();
    state.celebrationState = next;
    applyFestiveDesktopTheme(next);
    syncHeader();
    if (next?.isAdmin) {
      state.celebrationStudioData = await api.getAdminCelebrationStudio().catch(() => null);
    } else {
      state.celebrationStudioData = null;
    }
    if (allowOpenModal && !player.isOpen() && !state.activeModal) {
      if (next?.shouldShowWelcomePopup) {
        state.activeModal = { type: "celebration" };
        renderModal();
      } else if (next?.pendingSuperThanks) {
        state.activeModal = { type: "super_thanks", milestone: next.pendingSuperThanks };
        renderModal();
      }
    }
  } catch {
    // ignore gracefully offline
  }
}

async function openAndroidInstallQrPopup(force = false) {
  state.activeModal = { type: "qr", isLoading: true, qrInfo: null };
  renderModal();
  const qrInfo = await api.getAndroidMobileQrInfo(force);
  if (state.activeModal?.type === "qr") {
    state.activeModal = { type: "qr", isLoading: false, qrInfo };
    renderModal();
  }
}

function openWindowsUpdateModal() {
  state.activeModal = { type: "windows_update" };
  renderModal();
}

async function openDetailsModal(item) {
  state.activeModal = { type: "details", item, isDetailsLoading: true };
  renderModal();
  const hydrated = await api.getMediaDetails(item).catch(() => item);
  if (state.activeModal?.type === "details" && state.activeModal.item?.id === item.id) {
    state.activeModal = {
      type: "details",
      item: hydrated || item,
      isDetailsLoading: false,
    };
    renderModal();
  }
}

async function playVodItem(item, episode = null) {
  try {
    const hydrated =
      !episode && !item.streamUrl ? await api.getMediaDetails(item).catch(() => item) : item;
    const epToPlay = episode || hydrated.episodes?.[0] || null;
    const savedContinue = (state.library.continueWatching || []).find((c) => c.id === hydrated.id);
    const savedHistory = (state.library.watchHistory || []).find(
      (h) => h.id === hydrated.id && !h.isAdult && Number(h.progressPercent || 0) < 92
    );
    const savedEp = epToPlay ? state.library.episodeProgress?.[epToPlay.id] : null;
    const resumeAtSec = hydrated.isAdult
      ? 0
      : savedEp?.positionSec || savedContinue?.positionSec || savedHistory?.positionSec || Number(item.positionSec || 0) || 0;
    state.activeModal = null;
    renderModal();
    await player.open({ item: hydrated, episode: epToPlay, resumeAtSec, isLive: false });
  } catch (err) {
    showToast(err?.message || "Unable to start playback.", "error");
  }
}

async function playLiveChannel(channel) {
  try {
    state.activeModal = null;
    renderModal();
    await player.open({ item: channel, isLive: true });
  } catch (err) {
    showToast(err?.message || "Unable to play live channel.", "error");
  }
}

async function handleStartDownload(media) {
  const res = await api.startDownload(media);
  if (res.ok) {
    showToast(`Started downloading "${media.title}" for in-app offline playback`, "success");
    state.downloads = await api.listDownloads();
    sidebar.setActiveDownloadCount(
      state.downloads.filter((d) => d.status === "downloading" || d.status === "queued").length
    );
  } else {
    showToast(res.error || "Unable to start download.", res.duplicate ? "info" : "error");
  }
}

async function handleStartBatchDownload(mediaList, label = "Season") {
  const res = await api.startBatchDownload(mediaList);
  if (res && res.ok) {
    const parts = [];
    if (res.startedCount > 0) parts.push(`Queued ${res.startedCount} episode${res.startedCount === 1 ? "" : "s"}`);
    if (res.skippedCount > 0) parts.push(`${res.skippedCount} already queued/downloaded`);
    showToast(`${label}: ${parts.join(" • ") || "Nothing new to queue"}`, res.startedCount > 0 ? "success" : "info");
    state.downloads = await api.listDownloads();
    sidebar.setActiveDownloadCount(
      state.downloads.filter((d) => d.status === "downloading" || d.status === "queued").length
    );
  } else {
    showToast("Unable to start batch download.", "error");
  }
}

let searchDebounceTimer = null;
let searchRequestSeq = 0;
function scheduleSearch(
  query,
  filter,
  saveHistory = false,
  { genre = state.searchGenre, year = state.searchYear, sortBy = state.searchSort } = {}
) {
  clearTimeout(searchDebounceTimer);
  const seq = ++searchRequestSeq;
  state.searchQuery = query;
  state.searchFilter = filter;
  state.searchGenre = genre;
  state.searchYear = year;
  state.searchSort = sortBy;
  const trimmed = String(query || "").trim();
  if (!trimmed) {
    state.searchResults = [];
    state.searchFootballResults = { matches: [], teams: [], players: [] };
    state.searchSuggestions = [];
    state.searchAvailableGenres = ["All"];
    state.isSearching = false;
    renderCurrentPage();
    return;
  }

  state.isSearching = true;
  if (filter !== "football") {
    api
      .searchCatalog({
        query,
        filter,
        genre: state.searchGenre,
        year: state.searchYear,
        sortBy: state.searchSort,
        includeRemote: false,
      })
      .then((localRes) => {
        if (seq !== searchRequestSeq || state.searchQuery !== query) return;
        const localItems = localRes?.results || [];
        state.searchResults = localItems;
        state.searchSuggestions = localRes?.suggestions || [];
        state.searchAvailableGenres = localRes?.availableGenres || ["All"];
        if (localItems.length > 0 || trimmed.length < 2) {
          state.isSearching = false;
        }
        renderCurrentPage();
      })
      .catch(() => {});
  }

  if (trimmed.length < 2) {
    return;
  }

  const delayMs = saveHistory ? 0 : 75;
  searchDebounceTimer = setTimeout(async () => {
    try {
      const wantFootball = filter === "all" || filter === "football";
      const wantCatalog = filter !== "football";

      const [catRes, fbRes] = await Promise.all([
        wantCatalog
          ? api.searchCatalog({
              query,
              filter,
              genre: state.searchGenre,
              year: state.searchYear,
              sortBy: state.searchSort,
              includeRemote: true,
            })
          : Promise.resolve({ results: [], suggestions: [], availableGenres: ["All"] }),
        wantFootball
          ? api.searchFootball({ query }).catch(() => ({ matches: [], teams: [], players: [] }))
          : Promise.resolve({ matches: [], teams: [], players: [] }),
      ]);

      if (seq !== searchRequestSeq || state.searchQuery !== query) return;
      state.searchResults = catRes?.results || [];
      state.searchFootballResults = {
        matches: fbRes?.matches || [],
        teams: fbRes?.teams || [],
        players: fbRes?.players || [],
      };
      state.searchSuggestions = catRes?.suggestions || [];
      state.searchAvailableGenres = catRes?.availableGenres || ["All"];
      state.isSearching = false;
      if (saveHistory && trimmed.length >= 2) {
        state.library.searchHistory = await api.addSearchHistory(trimmed);
      }
      renderCurrentPage();
    } catch {
      if (seq !== searchRequestSeq || state.searchQuery !== query) return;
      state.isSearching = false;
      renderCurrentPage();
    }
  }, delayMs);
}

function handleNotificationRoute({ route, tab, action } = {}) {
  state.activeModal = null;
  renderModal();
  if (action === "open_windows_update") {
    openWindowsUpdateModal();
    return;
  }
  if (route) {
    navigateTo(route, { libraryTab: tab || "" });
  }
}

function renderModal() {
  clearChildren(modalRoot);
  const modal = state.activeModal;
  if (!modal) return;

  if (modal.type === "qr") {
    modalRoot.appendChild(
      renderAndroidInstallQrModal({
        qrInfo: modal.qrInfo,
        isLoading: modal.isLoading,
        onRetry: () => openAndroidInstallQrPopup(true),
        onOpenLink: (url) => api.openExternalUrl(url).catch((e) => showToast(e.message, "error")),
        onClose: () => {
          state.activeModal = null;
          renderModal();
        },
      })
    );
    return;
  }

  if (modal.type === "football_analytics") {
    modalRoot.appendChild(
      renderFootballAnalyticsModal({
        match: modal.match,
        analytics: modal.analytics,
        isLoading: modal.isLoading,
        error: modal.error,
        onRetry: () => openFootballMatchAnalytics(modal.match, true),
        onClose: () => {
          state.activeModal = null;
          renderModal();
        },
      })
    );
    return;
  }

  if (modal.type === "details") {
    const isFavorite = (state.library.favorites || []).some((f) => f.id === modal.item.id);
    const isSaved = (state.library.saved || []).some((s) => s.id === modal.item.id);

    modalRoot.appendChild(
      renderContentDetailsModal({
        item: modal.item,
        isDetailsLoading: Boolean(modal.isDetailsLoading),
        isFavorite,
        isSaved,
        episodeProgress: state.library.episodeProgress || {},
        onPlay: (item) => playVodItem(item),
        onPlayEpisode: (item, ep) => playVodItem(item, ep),
        onDownload: handleStartDownload,
        onDownloadBatch: handleStartBatchDownload,
        onToggleFavorite: async (item) => {
          state.library = await api.toggleFavorite(item);
          renderModal();
          if (state.route === "library") renderCurrentPage();
          showToast(
            isFavorite ? `Removed "${item.title}" from Favorites` : `Added "${item.title}" to Favorites`,
            "success"
          );
        },
        onToggleSaved: async (item) => {
          state.library = await api.toggleSaved(item);
          renderModal();
          if (state.route === "library") renderCurrentPage();
          showToast(
            isSaved ? `Removed "${item.title}" from Saved` : `Saved "${item.title}" to Library`,
            "success"
          );
        },
        onOpenRelated: (relItem) => openDetailsModal(relItem),
        onClose: () => {
          state.activeModal = null;
          renderModal();
        },
      })
    );
    return;
  }

  // Required Close (X) Confirmation Dialog: "What would you like to do?"
  if (modal.type === "close") {
    const activeDownloads = Number(modal.activeDownloads || 0);
    const trayEnabled = Boolean(modal.systemTrayEnabled);
    modalRoot.appendChild(
      el("div", { className: "modal-backdrop" }, [
        el("div", { className: "modal-card", style: "max-width:440px;" }, [
          el("div", { className: "modal-header" }, [
            el("h2", { className: "modal-title", text: "What would you like to do?" }),
            el(
              "button",
              {
                type: "button",
                className: "header-icon-btn",
                "aria-label": "Cancel close",
                onClick: () => {
                  state.activeModal = null;
                  renderModal();
                },
              },
              [svgIcon("close", 18)]
            ),
          ]),
          el("p", {
            style: "margin:0 0 14px;color:var(--text-secondary);font-size:13.5px;line-height:1.55;",
            text: trayEnabled
              ? "Minimize NeliPlay to the Windows System Tray or exit the application completely."
              : "Minimize NeliPlay to the Windows taskbar or exit the application completely.",
          }),
          activeDownloads > 0
            ? el("div", {
                className: "alert-box info",
                text: `${activeDownloads} active download${
                  activeDownloads === 1 ? "" : "s"
                } in progress. Minimizing keeps downloads running; Exiting safely pauses them so you can resume later.`,
              })
            : null,
          el("div", { style: "display:flex;gap:10px;margin-top:16px;flex-wrap:wrap;" }, [
            el("button", {
              type: "button",
              className: "btn btn-secondary",
              style: "flex:1;",
              text: "Minimize NeliPlay",
              onClick: () => {
                state.activeModal = null;
                renderModal();
                api.resolveCloseAction("minimize");
              },
            }),
            el("button", {
              type: "button",
              className: "btn btn-primary",
              style: "flex:1;",
              text: "Exit NeliPlay",
              onClick: () => {
                if (player.isOpen()) player.close();
                api.resolveCloseAction("exit");
              },
            }),
          ]),
        ]),
      ])
    );
    return;
  }

  // Independent Windows PC Auto-Update Approval Modal
  if (modal.type === "windows_update") {
    const u = state.windowsUpdate;
    const upState = state.updaterState || {};
    const isDownloading = upState.stage === "downloading" || Boolean(state.windowsUpdateProgress);
    const isDownloaded = upState.stage === "downloaded";
    const percent = Math.min(
      100,
      Math.max(0, Number(upState.percent || state.windowsUpdateProgress?.percent || 0))
    );
    const hasUpdate = Boolean(u?.updateAvailable || upState.stage === "available" || isDownloaded);
    const targetVersion = u?.latestVersion || upState.latestVersion || "";

    modalRoot.appendChild(
      el(
        "div",
        {
          className: "modal-backdrop",
          onClick: (e) => {
            if (e.target === e.currentTarget && !isDownloading) {
              state.activeModal = null;
              renderModal();
            }
          },
        },
        [
          el("div", { className: "modal-card" }, [
            el("div", { className: "modal-header" }, [
              el("h2", { className: "modal-title", text: "NeliPlay Windows Update" }),
              el(
                "button",
                {
                  type: "button",
                  className: "header-icon-btn",
                  onClick: () => {
                    state.activeModal = null;
                    renderModal();
                  },
                },
                [svgIcon("close", 18)]
              ),
            ]),
            hasUpdate
              ? el("div", {}, [
                  el("div", {
                    className: "alert-box info",
                    text: `Version ${targetVersion} for Windows ${
                      state.appInfo?.arch || "x64"
                    } is available (current: v${
                      u?.currentVersion || state.appInfo?.version || "1.0.0"
                    }). Your settings, encrypted session, and offline library are preserved.`,
                  }),
                  upState.error
                    ? el("div", { className: "alert-box error", text: upState.error })
                    : null,
                  el("div", {
                    style:
                      "background:#070912;border:1px solid var(--border-subtle);border-radius:12px;padding:14px;font-size:13px;color:var(--text-secondary);white-space:pre-wrap;max-height:220px;overflow-y:auto;margin-bottom:16px;",
                    text: u?.releaseNotes || upState.releaseNotes || "Performance and stability improvements.",
                  }),
                  isDownloading
                    ? el("div", { style: "margin-bottom:14px;" }, [
                        el("div", {
                          style: "font-size:12.5px;margin-bottom:6px;",
                          text: `Downloading verified Windows update: ${percent}%`,
                        }),
                        el("div", { className: "download-progress-bar" }, [
                          el("div", {
                            className: "download-progress-fill",
                            style: `width:${percent}%`,
                          }),
                        ]),
                      ])
                    : null,
                  el("div", { style: "display:flex;gap:10px;justify-content:flex-end;flex-wrap:wrap;" }, [
                    isDownloading
                      ? el("button", {
                          type: "button",
                          className: "btn btn-danger",
                          text: "Cancel Download",
                          onClick: async () => {
                            await api.cancelWindowsUpdate();
                            state.windowsUpdateProgress = null;
                            renderModal();
                          },
                        })
                      : el("button", {
                          type: "button",
                          className: "btn btn-secondary",
                          text: "Later",
                          onClick: () => {
                            state.activeModal = null;
                            renderModal();
                          },
                        }),
                    isDownloaded && upState.usingElectronUpdater
                      ? el("button", {
                          type: "button",
                          className: "btn btn-primary",
                          text: "Restart & Install Now",
                          onClick: async () => {
                            const res = await api.quitAndInstallWindowsUpdate();
                            if (!res.ok) {
                              showToast(res.error || "Could not launch update installer.", "error");
                            }
                          },
                        })
                      : el("button", {
                          type: "button",
                          className: "btn btn-primary",
                          disabled: isDownloading,
                          text: isDownloading
                            ? `Downloading (${percent}%)...`
                            : upState.error
                            ? "Retry Download"
                            : "Approve & Download Update",
                          onClick: async () => {
                            state.windowsUpdateProgress = { percent: 1 };
                            renderModal();
                            const res = await api.downloadWindowsUpdate();
                            state.windowsUpdateProgress = null;
                            if (!res.ok) {
                              showToast(res.error || "Update download failed.", "error");
                            } else if (res.readyToQuitAndInstall) {
                              showToast("Update verified! Click Restart & Install Now.", "success");
                            } else if (res.launchingInstaller) {
                              showToast("Verified Windows installer is launching...", "success");
                            } else {
                              showToast(`Update v${res.version} downloaded and verified.`, "success");
                            }
                            renderModal();
                          },
                        }),
                  ]),
                ])
              : el("p", {
                  style: "color:var(--text-secondary);",
                  text:
                    upState.statusMessage ||
                    u?.statusMessage ||
                    "You are running the latest NeliPlay Windows Desktop version.",
                }),
          ]),
        ]
      )
    );
    return;
  }

  if (modal.type === "notifications") {
    modalRoot.appendChild(
      el(
        "div",
        {
          className: "modal-backdrop",
          onClick: (e) => {
            if (e.target === e.currentTarget) {
              state.activeModal = null;
              renderModal();
            }
          },
        },
        [
          el("div", { className: "modal-card" }, [
            el("div", { className: "modal-header" }, [
              el("h2", { className: "modal-title", text: "Notifications" }),
              el(
                "button",
                {
                  type: "button",
                  className: "header-icon-btn",
                  onClick: () => {
                    state.activeModal = null;
                    renderModal();
                  },
                },
                [svgIcon("close", 18)]
              ),
            ]),
            state.notifications.length === 0
              ? el("div", { className: "state-card", text: "No notifications yet." })
              : el(
                  "div",
                  { style: "display:flex;flex-direction:column;gap:10px;max-height:420px;overflow-y:auto;" },
                  state.notifications.map((n) =>
                    el(
                      "button",
                      {
                        type: "button",
                        style:
                          "text-align:left;width:100%;cursor:pointer;padding:12px 14px;border-radius:12px;background:#070912;border:1px solid var(--border-subtle);color:var(--text-primary);",
                        onClick: () =>
                          handleNotificationRoute({
                            route: n.targetRoute,
                            tab: n.targetTab,
                            action: n.action,
                          }),
                      },
                      [
                        el("div", {
                          style: "display:flex;justify-content:space-between;align-items:center;gap:8px;",
                        }, [
                          el("div", { style: "font-weight:700;font-size:13.5px;", text: n.title }),
                          n.categoryLabel
                            ? el("span", { className: "badge muted", text: n.categoryLabel })
                            : null,
                        ]),
                        el("div", {
                          style: "font-size:12.5px;color:var(--text-secondary);margin-top:4px;",
                          text: n.body,
                        }),
                      ]
                    )
                  )
                ),
          ]),
        ]
      )
    );
    return;
  }

  if (modal.type === "celebration" && state.celebrationState) {
    modalRoot.appendChild(
      renderDesktopCelebrationModal({
        state: state.celebrationState,
        logoUrl: state.appInfo?.brandLogoDataUrl || "",
        onWatchNow: (chosen) => {
          state.activeModal = null;
          renderModal();
          api.dismissCelebrationWelcome().catch(() => {});
          openDetailsModal(chosen);
        },
        onClose: async () => {
          state.activeModal = null;
          renderModal();
          state.celebrationState = await api.dismissCelebrationWelcome().catch(() => state.celebrationState);
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
        },
      })
    );
    return;
  }

  if (modal.type === "super_thanks" && modal.milestone) {
    modalRoot.appendChild(
      renderDesktopSuperThanksModal({
        milestone: modal.milestone,
        userName: state.celebrationState?.personalizedUserName || "Dear NeliPlay User",
        logoUrl: state.appInfo?.brandLogoDataUrl || "",
        themeId: state.celebrationState?.effectiveLogoId || "default",
        onClose: async () => {
          const mid = modal.milestone.id;
          state.activeModal = null;
          renderModal();
          state.celebrationState = await api.dismissSuperThanks(mid).catch(() => state.celebrationState);
        },
      })
    );
  }
}

function renderCurrentPage() {
  clearChildren(pageMount);

  if (state.route === "home") {
    pageMount.appendChild(
      renderHomePage({
        shelves: state.shelves,
        heroIndex: state.heroIndex,
        isLoading: state.isLoadingCatalog,
        isOffline: state.isOffline,
        error: state.catalogError,
        onSelectHeroIndex: (idx) => {
          state.heroIndex = idx;
          renderCurrentPage();
        },
        onOpenDetails: openDetailsModal,
        onPlayItem: (item) => playVodItem(item),
        onPlayLive: playLiveChannel,
        onNavigate: (dest) => navigateTo(dest),
        onRetry: () => retryConnection(),
      })
    );
    return;
  }

  if (state.route === "live_tv") {
    pageMount.appendChild(
      renderLiveTvPage({
        channels: state.channels,
        selectedCategory: state.selectedLiveCategory,
        subTab: state.liveTvSubTab,
        footballState: state.football,
        onSelectSubTab: (tab) => {
          state.liveTvSubTab = tab;
          syncHeader();
          if (tab === "football" && !state.football.scoreboard) {
            loadFootballScoreboard(false);
          }
          renderCurrentPage();
        },
        onSelectCategory: (cat) => {
          state.selectedLiveCategory = cat;
          renderCurrentPage();
        },
        onPlayLive: playLiveChannel,
        onRefresh: () => loadCatalog(true),
        onSelectFootballLeague: (leagueCode) => {
          state.football.selectedLeague = leagueCode;
          loadFootballScoreboard(false);
          if (state.football.activeTab === "standings") {
            loadFootballStandings(false);
          }
        },
        onSelectFootballTab: (fbTab) => {
          state.football.activeTab = fbTab;
          if (fbTab === "standings") {
            loadFootballStandings(false);
          }
          renderCurrentPage();
        },
        onRefreshFootball: () => {
          loadFootballScoreboard(true);
          if (state.football.activeTab === "standings") {
            loadFootballStandings(true);
          }
        },
        onOpenMatchAnalytics: (match) => openFootballMatchAnalytics(match, false),
      })
    );
    return;
  }

  if (state.route === "movies" || state.route === "series" || state.route === "short_tv" || state.route === "midnight") {
    const routeKey = state.route;
    const fState = state.categoryFiltersByRoute[routeKey] || {
      genre: state.selectedGenreByRoute[routeKey] || "All",
      year: "All",
      region: "All",
      sort: "popularity",
      collapsed: false,
    };
    const metaByRoute = {
      movies: {
        title: "Movies",
        subtitle: "Curated HD cinema, global blockbusters, and award-winning films.",
        items: state.catalog.filter((i) => i.type === "movie" && !i.isAdult),
      },
      series: {
        title: "Series",
        subtitle: "Full multi-season shows and dramas with seamless episode switching.",
        items: state.catalog.filter((i) => i.type === "series" && !i.isAdult),
      },
      short_tv: {
        title: "Short TV",
        subtitle: "Fast-paced mini dramas and vertical-style serialized stories.",
        items: state.catalog.filter((i) => i.type === "short_tv" && !i.isAdult),
        isShortTv: true,
      },
      midnight: {
        title: "Midnight",
        subtitle: "18+ Mature entertainment. Excluded from Continue Watching only.",
        items: state.catalog.filter((i) => i.isAdult),
        isMidnight: true,
      },
    };
    const cfg = metaByRoute[routeKey];
    pageMount.appendChild(
      renderCategoryPage({
        title: cfg.title,
        subtitle: cfg.subtitle,
        items: cfg.items,
        selectedGenre: fState.genre,
        selectedYear: fState.year,
        selectedRegion: fState.region,
        selectedSort: fState.sort,
        filtersCollapsed: Boolean(fState.collapsed),
        onSelectGenre: (g) => {
          state.selectedGenreByRoute[routeKey] = g;
          state.categoryFiltersByRoute[routeKey] = { ...fState, genre: g };
          renderCurrentPage();
        },
        onUpdateFilters: (patch) => {
          const next = { ...fState, ...patch };
          if (patch.genre !== undefined) state.selectedGenreByRoute[routeKey] = patch.genre;
          state.categoryFiltersByRoute[routeKey] = next;
          renderCurrentPage();
        },
        onOpenDetails: openDetailsModal,
        onRefresh: () => loadCatalog(true),
        isShortTv: Boolean(cfg.isShortTv),
        isMidnight: Boolean(cfg.isMidnight),
      })
    );
    return;
  }

  if (state.route === "search") {
    pageMount.appendChild(
      renderSearchPage({
        query: state.searchQuery,
        filter: state.searchFilter,
        genre: state.searchGenre,
        year: state.searchYear,
        sortBy: state.searchSort,
        availableGenres: state.searchAvailableGenres,
        results: state.searchResults,
        footballResults: state.searchFootballResults,
        suggestions: state.searchSuggestions,
        history: state.library.searchHistory || [],
        isSearching: state.isSearching,
        onQueryChange: (val) => scheduleSearch(val, state.searchFilter, false),
        onSubmitSearch: (val) => scheduleSearch(val, state.searchFilter, true),
        onClearSearch: () =>
          scheduleSearch("", state.searchFilter, false, { genre: "All", year: "all", sortBy: "relevance" }),
        onSelectFilter: (f) =>
          scheduleSearch(state.searchQuery, f, false, { genre: "All" }),
        onSelectGenre: (g) => scheduleSearch(state.searchQuery, state.searchFilter, false, { genre: g }),
        onSelectYear: (y) => scheduleSearch(state.searchQuery, state.searchFilter, false, { year: y }),
        onSelectSort: (s) => scheduleSearch(state.searchQuery, state.searchFilter, false, { sortBy: s }),
        onSelectHistory: (term) => scheduleSearch(term, state.searchFilter, true),
        onClearHistory: async () => {
          state.library.searchHistory = await api.clearSearchHistory();
          renderCurrentPage();
        },
        onOpenDetails: openDetailsModal,
        onPlayLive: playLiveChannel,
        onOpenMatchAnalytics: (match) => openFootballMatchAnalytics(match, false),
      })
    );
    return;
  }

  if (state.route === "library") {
    pageMount.appendChild(
      renderLibraryPage({
        activeTab: state.libraryTab,
        library: state.library,
        downloads: state.downloads,
        downloadFolder: state.settings?.downloadFolder,
        isOffline: state.isOffline,
        onRetryConnection: () => retryConnection(),
        onSelectTab: (tab) => {
          state.libraryTab = tab;
          renderCurrentPage();
          saveRecoveryState();
        },
        onNavigate: (route) => navigateTo(route),
        onChooseDownloadFolder: async () => {
          const res = await api.chooseDownloadFolder();
          if (!res.cancelled && res.settings) {
            state.settings = res.settings;
            showToast(`Offline storage folder updated: ${res.downloadFolder}`, "success");
            renderCurrentPage();
          }
        },
        onPauseDownload: (id) => api.pauseDownload(id),
        onResumeDownload: (id) => api.resumeDownload(id),
        onRetryDownload: (id) => api.retryDownload(id),
        onCancelDownload: (id) => api.cancelDownload(id),
        onRemoveDownload: (id) => api.removeDownload(id, true),
        onPauseAllDownloads: async () => {
          const res = await api.pauseAllDownloads();
          showToast(`Paused ${res?.pausedCount || 0} active download(s).`, "info");
        },
        onResumeAllDownloads: async () => {
          const res = await api.resumeAllDownloads();
          showToast(`Resumed ${res?.resumedCount || 0} paused download(s).`, "success");
        },
        onRetryAllDownloads: async () => {
          const res = await api.retryAllDownloads();
          showToast(`Retrying ${res?.retriedCount || 0} failed download(s).`, "info");
        },
        onClearCompletedDownloads: async () => {
          const res = await api.clearCompletedDownloads();
          showToast(`Cleared ${res?.clearedCount || 0} completed item(s) from queue list.`, "info");
        },
        onPlayLocalDownload: async (d) => {
          const urlRes = await api.getDownloadPlayableUrl(d.id);
          if (!urlRes || !urlRes.ok || !urlRes.fileUrl) {
            showToast(urlRes?.error || "Downloaded file could not be opened for in-app playback.", "error");
            return;
          }
          player
            .open({
              item: {
                id: d.mediaId || d.id,
                title: d.title,
                genre: d.subtitle || "Offline Download",
                posterUrl: d.posterUrl,
                streamUrl: urlRes.fileUrl,
                streamFormat: urlRes.streamFormat || "mp4",
                type: d.type || "movie",
                isAdult: false,
                isOffline: true,
              },
              isLive: false,
            })
            .catch((e) => showToast(e.message, "error"));
        },
        onRemoveFavorite: async (id) => {
          state.library = await api.removeFavorite(id);
          showToast("Removed from Favorites.", "success");
          renderCurrentPage();
        },
        onRemoveSaved: async (id) => {
          state.library = await api.removeSaved(id);
          showToast("Removed from Saved.", "success");
          renderCurrentPage();
        },
        onOpenDetails: openDetailsModal,
        onPlayItem: (item) => playVodItem(item),
        onClearHistory: async () => {
          state.library = await api.clearWatchHistory();
          state.shelves = await api.getHomeShelves();
          showToast("Watch history cleared.", "success");
          renderCurrentPage();
        },
      })
    );
    return;
  }

  if (state.route === "me") {
    pageMount.appendChild(
      renderMeAndSettingsPage({
        appInfo: state.appInfo,
        user: state.user,
        library: state.library,
        downloads: state.downloads,
        authMode: state.authMode,
        authBusy: state.authBusy,
        authError: state.authError,
        authSuccess: state.authSuccess,
        authConfigStatus: state.authConfigStatus,
        meAuthModalOpen: state.meAuthModalOpen,
        mePayModalOpen: state.mePayModalOpen,
        meSettingsOpen: state.meSettingsOpen,
        settings: state.settings,
        region: state.region,
        supportedCountries: state.supportedCountries,
        locationBusy: state.locationBusy,
        locationNotice: state.locationNotice,
        paymentOptions: state.paymentOptions,
        subscription: state.subscription,
        selectedPlanId: state.selectedPlanId,
        paymentBusy: state.paymentBusy,
        paymentError: state.paymentError,
        paymentSuccess: state.paymentSuccess,
        notificationCategories: state.notificationCategories,
        windowsUpdate: state.windowsUpdate,
        updaterState: state.updaterState,
        checkingUpdate: state.checkingWindowsUpdate,
        onOpenAuthModal: (mode = "chooser") => {
          state.authMode = mode;
          state.authError = "";
          state.authSuccess = "";
          state.meAuthModalOpen = true;
          renderCurrentPage();
        },
        onCloseAuthModal: () => {
          if (state.authBusy) return;
          state.meAuthModalOpen = false;
          state.authError = "";
          renderCurrentPage();
        },
        onOpenPayModal: () => {
          state.paymentError = "";
          state.paymentSuccess = "";
          state.mePayModalOpen = true;
          renderCurrentPage();
        },
        onClosePayModal: () => {
          if (state.paymentBusy) return;
          state.mePayModalOpen = false;
          renderCurrentPage();
        },
        onOpenSettingsModal: () => {
          state.meSettingsOpen = true;
          renderCurrentPage();
        },
        onCloseSettingsModal: () => {
          state.meSettingsOpen = false;
          renderCurrentPage();
        },
        onOpenLibraryTab: (tabId) => navigateTo("library", { libraryTab: tabId }),
        onOpenQrPopup: openAndroidInstallQrPopup,
        onSetAuthMode: (mode) => {
          state.authMode = mode;
          state.authError = "";
          state.authSuccess = "";
          renderCurrentPage();
        },
        onEmailLogin: async (payload) => {
          state.authBusy = "email_login";
          state.authError = "";
          state.authSuccess = "";
          renderCurrentPage();
          const res = await api.loginWithEmail(payload);
          state.authBusy = false;
          if (res.ok && res.user) {
            state.user = res.user;
            state.meAuthModalOpen = false;
            state.subscription = await api.getSubscription();
            syncHeader();
            showToast(`Welcome back, ${res.user.displayName}!`, "success");
          } else {
            state.authError = res.error || "Email sign-in failed.";
          }
          renderCurrentPage();
        },
        onEmailRegister: async (payload) => {
          state.authBusy = "email_register";
          state.authError = "";
          state.authSuccess = "";
          renderCurrentPage();
          const res = await api.registerWithEmail(payload);
          state.authBusy = false;
          if (res.ok && res.user) {
            state.user = res.user;
            state.meAuthModalOpen = false;
            state.authSuccess = res.message || "Account created successfully!";
            state.subscription = await api.getSubscription();
            syncHeader();
            showToast(`Welcome to NeliPlay, ${res.user.displayName}!`, "success");
          } else {
            state.authError = res.error || "Account registration failed.";
          }
          renderCurrentPage();
        },
        onPasswordReset: async (payload) => {
          state.authBusy = "password_reset";
          state.authError = "";
          state.authSuccess = "";
          renderCurrentPage();
          const res = await api.sendPasswordReset(payload);
          state.authBusy = false;
          if (res.ok) {
            state.authSuccess = res.message || "Password reset email sent.";
            showToast("Password reset link sent to your email.", "success");
          } else {
            state.authError = res.error || "Could not send password reset email.";
          }
          renderCurrentPage();
        },
        onGoogleSignIn: async () => {
          state.authBusy = "google";
          state.authError = "";
          state.authSuccess = "";
          renderCurrentPage();
          const res = await api.signInWithGoogle();
          state.authBusy = false;
          if (res.ok) {
            state.user = res.user;
            state.meAuthModalOpen = false;
            state.subscription = await api.getSubscription();
            syncHeader();
            showToast(`Welcome back, ${res.user.displayName}!`, "success");
          } else {
            state.authError = res.error || "Google Sign-In failed.";
          }
          renderCurrentPage();
        },
        onCancelGoogleSignIn: () => {
          api.cancelGoogleSignIn();
        },
        onLogout: async () => {
          await api.logout();
          state.user = null;
          state.authError = "";
          state.authSuccess = "";
          syncHeader();
          showToast("Signed out of NeliPlay.", "info");
          renderCurrentPage();
        },
        onSelectPlan: (planId) => {
          state.selectedPlanId = planId;
          renderCurrentPage();
        },
        onInitiateTzPayment: async (payload) => {
          state.paymentBusy = true;
          state.paymentError = "";
          state.paymentSuccess = "";
          renderCurrentPage();
          const res = await api.initiateTzPayment(payload);
          state.paymentBusy = false;
          state.subscription = await api.getSubscription();
          if (res.ok) {
            state.paymentSuccess = res.message || "USSD payment prompt sent to your phone.";
          } else {
            state.paymentError = res.error || "Could not start payment.";
          }
          renderCurrentPage();
        },
        onVerifyPaymentOrder: async (orderId) => {
          state.paymentBusy = true;
          state.paymentError = "";
          state.paymentSuccess = "";
          renderCurrentPage();
          const res = await api.verifyPaymentOrder(orderId);
          state.paymentBusy = false;
          state.subscription = await api.getSubscription();
          if (res.ok && res.status === "completed") {
            state.paymentSuccess = "Payment confirmed by backend! VIP access is now active.";
            showToast("VIP subscription verified!", "success");
          } else if (res.ok && res.status === "pending") {
            state.paymentSuccess = res.message || "Payment is still pending confirmation.";
          } else {
            state.paymentError = res.error || "Payment verification failed.";
          }
          renderCurrentPage();
        },
        onCancelPendingPayment: async () => {
          await api.cancelPendingPayment();
          state.subscription = await api.getSubscription();
          state.paymentSuccess = "Pending payment order cancelled.";
          state.paymentError = "";
          renderCurrentPage();
        },
        onSyncSubscription: async (phoneNumber) => {
          state.paymentBusy = true;
          state.paymentError = "";
          state.paymentSuccess = "";
          renderCurrentPage();
          const res = await api.syncSubscription(phoneNumber);
          state.paymentBusy = false;
          state.subscription = res.subscription || (await api.getSubscription());
          if (res.active) {
            state.paymentSuccess = "Active VIP subscription verified from NeliPlay backend!";
            showToast("VIP subscription restored!", "success");
          } else {
            state.paymentError =
              "No active paid subscription was found for this account/number on the backend.";
          }
          renderCurrentPage();
        },
        onOpenExternalUrl: (url) =>
          api.openExternalUrl(url).catch((e) => showToast(e.message, "error")),
        onDetectWindowsLocation: async () => {
          state.locationBusy = true;
          state.locationNotice = "";
          renderCurrentPage();
          const nextRegion = await api.detectWindowsLocation();
          state.locationBusy = false;
          state.region = nextRegion;
          state.settings = await api.getSettings();
          if (nextRegion.source === "windows_location") {
            state.locationNotice = `Detected ${nextRegion.countryName} (${nextRegion.countryCode}) using Windows Location Services.`;
          } else if (nextRegion.permissionDenied) {
            state.locationNotice = `Windows Location permission is disabled/denied. Fell back gracefully to ${nextRegion.countryName} (${nextRegion.countryCode}) via IP geolocation — you can also choose your country manually below.`;
          } else {
            state.locationNotice = `Windows Location Services were unavailable; resolved ${nextRegion.countryName} (${nextRegion.countryCode}) via fallback.`;
          }
          state.paymentOptions = await api.getPaymentOptions();
          await loadCatalog(false);
          renderCurrentPage();
        },
        onSelectManualCountry: async (countryCode) => {
          state.locationBusy = true;
          state.locationNotice = "";
          renderCurrentPage();
          state.region = await api.setManualCountry(countryCode);
          state.settings = await api.getSettings();
          state.paymentOptions = await api.getPaymentOptions();
          state.locationBusy = false;
          showToast(
            `Region updated to ${state.region.countryName} (${state.region.countryCode})`,
            "success"
          );
          await loadCatalog(false);
          renderCurrentPage();
        },
        onUpdateSettings: async (patch) => {
          state.settings = await api.updateSettings(patch);
          renderCurrentPage();
        },
        onSendTestNotification: async () => {
          const res = await api.sendTestNotification();
          if (res?.sent) {
            showToast("Native Windows notification sent!", "success");
          } else if (res?.suppressed === "category_disabled") {
            showToast("Enable Windows Notifications & Account Alerts to test.", "info");
          } else {
            showToast("Notification recorded in Notifications panel.", "info");
          }
        },
        onChooseDownloadFolder: async () => {
          const res = await api.chooseDownloadFolder();
          if (!res.cancelled && res.settings) {
            state.settings = res.settings;
            showToast(`Offline storage folder set to ${res.downloadFolder}`, "success");
            renderCurrentPage();
          }
        },
        onClearWatchHistory: async () => {
          state.library = await api.clearWatchHistory();
          state.shelves = await api.getHomeShelves();
          showToast("Watch history and Continue Watching cleared.", "success");
        },
        onClearSearchHistory: async () => {
          state.library.searchHistory = await api.clearSearchHistory();
          showToast("Search history cleared.", "success");
        },
        onCheckWindowsUpdate: async () => {
          state.checkingWindowsUpdate = true;
          renderCurrentPage();
          state.windowsUpdate = await api.checkWindowsUpdate();
          state.updaterState = await api.getUpdaterState();
          state.checkingWindowsUpdate = false;
          syncHeader();
          renderCurrentPage();
          if (state.windowsUpdate?.updateAvailable) {
            openWindowsUpdateModal();
          } else {
            showToast(state.windowsUpdate?.statusMessage || "Checked for Windows updates.", "info");
          }
        },
        onOpenWindowsUpdateModal: openWindowsUpdateModal,
        celebrationState: state.celebrationState,
        celebrationStudioData: state.celebrationStudioData,
        onUpdateCelebrationPrefs: async (patch) => {
          state.celebrationState = await api.updateCelebrationPrefs(patch);
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          renderCurrentPage();
        },
        onSetCelebrationCountry: async (countryCode) => {
          state.celebrationState = await api.setCelebrationCountry(countryCode);
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          renderCurrentPage();
        },
        onResetCelebrationCountry: async () => {
          state.celebrationState = await api.resetCelebrationCountry();
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          renderCurrentPage();
        },
        onPreviewCelebrationTheme: async (themeId) => {
          state.celebrationState = await api.setCelebrationPreviewTheme(themeId);
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          renderCurrentPage();
        },
        onRestoreOriginalCelebration: async () => {
          state.celebrationState = await api.restoreOriginalCelebration();
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          showToast("Original NeliPlay theme and logo restored.", "success");
          renderCurrentPage();
        },
        onTestCelebrationNotification: async () => {
          const res = await api.sendTestCelebrationNotification();
          showToast(
            res?.sent ? "Celebration notification delivered!" : "Celebration alert recorded in Notifications panel.",
            "success"
          );
        },
        onAdminToggleCelebrationEvent: async (eventId, enabled) => {
          const res = await api.adminToggleCelebrationEvent(eventId, enabled);
          state.celebrationState = res.state;
          state.celebrationStudioData = res.studio;
          applyFestiveDesktopTheme(res.state);
          syncHeader();
          renderCurrentPage();
        },
        onAdminAddCelebrationHoliday: async (payload) => {
          const res = await api.adminAddCelebrationHoliday(payload);
          state.celebrationState = res.state;
          state.celebrationStudioData = res.studio;
          showToast("Custom holiday added to Celebration Engine!", "success");
          renderCurrentPage();
        },
        onAdminPublishCelebrationPromo: async (payload) => {
          const res = await api.adminUpsertCelebrationPromo(payload);
          state.celebrationState = res.state;
          state.celebrationStudioData = res.studio;
          showToast("Timed Free Celebration Access published (auto-expires on schedule).", "success");
          renderCurrentPage();
        },
        onAdminTerminateCelebrationPromo: async (promoId) => {
          const res = await api.adminTerminateCelebrationPromo(promoId);
          state.celebrationState = res.state;
          state.celebrationStudioData = res.studio;
          showToast("Free Celebration Access terminated immediately.", "info");
          renderCurrentPage();
        },
        onAdminSimulateCelebration: async (payload) => {
          state.celebrationState = await api.adminSimulateCelebration(payload);
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          state.activeModal = { type: "celebration" };
          renderModal();
          renderCurrentPage();
        },
        onAdminStopCelebrationSimulation: async () => {
          state.celebrationState = await api.adminStopCelebrationSimulation();
          applyFestiveDesktopTheme(state.celebrationState);
          syncHeader();
          renderCurrentPage();
        },
      })
    );
  }
}

async function loadCatalog(force = false) {
  if (!state.shelves || force) {
    state.isLoadingCatalog = true;
    state.catalogError = "";
    renderCurrentPage();
  }
  try {
    const res = await api.syncCatalog(force);
    state.catalog = res.catalog || [];
    state.channels = res.channels || [];
    state.shelves = res.shelves || null;
    if (res.region) state.region = res.region;
  } catch (err) {
    if (!state.shelves) {
      state.catalogError = err?.message || "Failed to load catalog.";
    }
  } finally {
    state.isLoadingCatalog = false;
    renderCurrentPage();
  }
}

async function bootstrap() {
  // Paint sidebar, header, and Home frame IMMEDIATELY (0ms) so PC window can NEVER appear blank!
  sidebar.setActive("home");
  syncHeader();
  renderCurrentPage();

  if (!api) {
    state.isLoadingCatalog = false;
    state.catalogError = "Desktop bridge unavailable. Please restart NeliPlay.";
    renderCurrentPage();
    return;
  }

  // 1. Instant Startup Preload: hydrate cached catalog + library + network status in parallel (<50ms)
  const [
    instantCache,
    appInfo,
    settings,
    library,
    downloads,
    user,
    authConfigStatus,
    region,
    supportedCountries,
    paymentOptions,
    subscription,
    notificationCategories,
    notifHistory,
    updaterState,
  ] = await Promise.all([
    api.getInstantCatalogCache().catch(() => null),
    api.getAppInfo().catch(() => null),
    api.getSettings().catch(() => null),
    api.getLibrary().catch(() => null),
    api.listDownloads().catch(() => []),
    api.getAuthSession().catch(() => null),
    api.getAuthConfigStatus().catch(() => null),
    api.getRegion().catch(() => null),
    api.getSupportedCountries().catch(() => []),
    api.getPaymentOptions().catch(() => null),
    api.getSubscription().catch(() => null),
    api.getNotificationCategories().catch(() => []),
    api.getNotificationHistory().catch(() => []),
    api.getUpdaterState().catch(() => null),
  ]);

  if (instantCache && (instantCache.catalog?.length || instantCache.channels?.length)) {
    state.catalog = instantCache.catalog || [];
    state.channels = instantCache.channels || [];
    state.shelves = instantCache.shelves || null;
    state.isLoadingCatalog = false;
  }

  state.appInfo = appInfo || state.appInfo;
  state.settings = settings;
  state.library = library || state.library;
  state.downloads = downloads || [];
  state.user = user || null;
  state.authConfigStatus = authConfigStatus || null;
  state.region = region || null;
  state.supportedCountries = supportedCountries || [];
  state.paymentOptions = paymentOptions || null;
  state.subscription = subscription || null;
  state.notificationCategories = notificationCategories || [];
  state.notifications = notifHistory || [];
  state.updaterState = updaterState || null;

  sidebar.setActiveDownloadCount(
    state.downloads.filter((d) => d.status === "downloading" || d.status === "queued").length
  );

  // 2. Detect Offline Launch & Auto-Route to Library -> Downloads immediately (no endless spinner)
  const offlineAtBoot = await checkOfflineStatus();
  const recoverySnapshot = await api.getRecoverySnapshot().catch(() => null);

  if (offlineAtBoot) {
    state.route = "library";
    state.libraryTab = "downloads";
    state.isLoadingCatalog = false;
    sidebar.setActive("library");
  } else if (recoverySnapshot && recoverySnapshot.cleanExit === false) {
    // Crash Recovery: restore user cleanly back to their previous route / active stream
    if (recoverySnapshot.route) {
      state.route = recoverySnapshot.route;
      if (recoverySnapshot.libraryTab) state.libraryTab = recoverySnapshot.libraryTab;
      if (recoverySnapshot.liveTvSubTab) state.liveTvSubTab = recoverySnapshot.liveTvSubTab;
      sidebar.setActive(state.route);
    }
  }

  syncHeader();
  renderCurrentPage();

  // If app closed unexpectedly while user was watching a video/channel, restore playback automatically!
  if (
    recoverySnapshot &&
    recoverySnapshot.cleanExit === false &&
    recoverySnapshot.playback &&
    recoverySnapshot.playback.item &&
    recoverySnapshot.playback.item.streamUrl &&
    (!offlineAtBoot || recoverySnapshot.playback.isOffline)
  ) {
    const pb = recoverySnapshot.playback;
    api.clearRecoverySnapshot().catch(() => {});
    setTimeout(() => {
      player
        .open({
          item: pb.item,
          episode: pb.episode || null,
          resumeAtSec: pb.isLive ? 0 : Number(pb.positionSec || 0),
          isLive: Boolean(pb.isLive),
        })
        .then(() => {
          showToast(
            `Session restored — resuming "${pb.item.title || pb.item.name}" where you left off.`,
            "success"
          );
        })
        .catch(() => {});
    }, 350);
  } else {
    saveRecoveryState(null);
  }

  // Monitor live network transitions
  window.addEventListener("offline", () => {
    state.isOffline = true;
    syncHeader();
    showToast("Offline Mode enabled. Downloaded videos remain playable in Library → Downloads.", "info");
    renderCurrentPage();
  });
  window.addEventListener("online", () => {
    state.isOffline = false;
    syncHeader();
    showToast("Connection restored! Refreshing catalog...", "success");
    loadCatalog(true);
  });

  // Subscribe to background startup sync push updates
  api.onCatalogUpdated((payload) => {
    if (!payload) return;
    state.catalog = payload.catalog || state.catalog;
    state.channels = payload.channels || state.channels;
    state.shelves = payload.shelves || state.shelves;
    state.isLoadingCatalog = false;
    if (
      state.route === "home" ||
      state.route === "live_tv" ||
      state.route === "movies" ||
      state.route === "series" ||
      state.route === "short_tv" ||
      state.route === "midnight"
    ) {
      renderCurrentPage();
    }
  });

  api.onDownloadsUpdated((items) => {
    state.downloads = items || [];
    sidebar.setActiveDownloadCount(
      state.downloads.filter((d) => d.status === "downloading" || d.status === "queued").length
    );
    if (state.route === "library" && state.libraryTab === "downloads") {
      renderCurrentPage();
    }
  });

  api.onCloseRequested((payload) => {
    state.activeModal = {
      type: "close",
      activeDownloads: payload?.activeDownloads || 0,
      systemTrayEnabled: Boolean(payload?.systemTrayEnabled),
    };
    renderModal();
  });

  api.onNotificationAdded((notif) => {
    state.notifications = [notif, ...state.notifications].slice(0, 40);
    state.unreadNotifications += 1;
    syncHeader();
    const isErr = notif.kind === "download_failed" || notif.kind === "payment_issue";
    showToast(`${notif.title}: ${notif.body}`, isErr ? "error" : "info");
  });

  api.onNotificationNavigate((nav) => {
    handleNotificationRoute(nav);
  });

  api.onWindowsUpdateProgress((progress) => {
    state.windowsUpdateProgress = progress;
    if (state.activeModal?.type === "windows_update") {
      renderModal();
    }
  });

  api.onUpdaterStateChanged((nextState) => {
    state.updaterState = nextState;
    if (nextState?.stage === "available" && nextState.latestVersion) {
      state.windowsUpdate = {
        ...(state.windowsUpdate || {}),
        updateAvailable: true,
        latestVersion: nextState.latestVersion,
        releaseNotes: nextState.releaseNotes || state.windowsUpdate?.releaseNotes || "",
        statusMessage: nextState.statusMessage,
      };
      syncHeader();
    }
    if (state.activeModal?.type === "windows_update") {
      renderModal();
    } else if (state.route === "me") {
      renderCurrentPage();
    }
  });

  api.onCelebrationStateChanged((nextCelebration) => {
    state.celebrationState = nextCelebration;
    applyFestiveDesktopTheme(nextCelebration);
    syncHeader();
    if (state.route === "me") {
      renderCurrentPage();
    }
  });

  if (!offlineAtBoot) {
    loadCatalog(false);
    refreshCelebrationState({ allowOpenModal: true });
    // Silent independent Windows update check
    api
      .checkWindowsUpdate()
      .then((u) => {
        state.windowsUpdate = u;
        syncHeader();
      })
      .catch(() => {});
  }

  // Rotate hero banner gently on Home
  setInterval(() => {
    if (
      state.route === "home" &&
      state.shelves?.featured?.length > 1 &&
      !player.isOpen() &&
      !state.activeModal
    ) {
      state.heroIndex = (state.heroIndex + 1) % state.shelves.featured.length;
      renderCurrentPage();
    }
  }, 9000);

  // Global Windows desktop keyboard navigation shortcuts
  window.addEventListener("keydown", (e) => {
    if (player.isOpen()) return;
    const tag = String(e.target?.tagName || "").toUpperCase();
    const isTyping = tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || e.target?.isContentEditable;

    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
      e.preventDefault();
      state.activeModal = null;
      renderModal();
      navigateTo("search");
      return;
    }
    if (!isTyping && e.key === "/") {
      e.preventDefault();
      navigateTo("search");
      return;
    }
    if (e.key === "Escape" && state.activeModal && state.activeModal.type !== "close") {
      e.preventDefault();
      state.activeModal = null;
      renderModal();
    }
  });
}

bootstrap().catch((err) => {
  console.error("NeliPlay Desktop bootstrap error:", err);
  state.isLoadingCatalog = false;
  state.catalogError = err?.message || "Could not finish loading NeliPlay Desktop.";
  try {
    sidebar.setActive(state.route || "home");
    syncHeader();
    renderCurrentPage();
  } catch {
    // fallback handled
  }
});
