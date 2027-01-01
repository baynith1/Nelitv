import { el, clearChildren, formatDuration, svgIcon } from "../utils/dom.js";

function isTypingElement(target) {
  if (!target) return false;
  const tag = String(target.tagName || "").toUpperCase();
  return tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || target.isContentEditable;
}

const SPEED_OPTIONS = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0];
const ASPECT_OPTIONS = [
  { id: "fit", label: "Fit (Original)" },
  { id: "fill", label: "Fill Screen" },
  { id: "zoom", label: "Zoom 16:9" },
];
const STREAM_LOAD_TIMEOUT_MS = 15_000;
const BACKUP_FAILOVER_TIMEOUT_MS = 10_000;

/**
 * NeliPlay Windows Desktop Cinematic Video Player
 *
 * Production hardening:
 * - Monotonic loadToken + AbortController channel-switching state machine
 * - Cancels previous pending stream request immediately before starting a new channel
 * - Prevents simultaneous playback requests / race conditions
 * - Guaranteed 15s loading timeout (even on single-source live channels)
 * - Interactive Cancel, Back to Previous Channel, Switch Channel, and Retry controls
 * - Responsive top bar & channel drawer during loading (never traps the user)
 * - Supports HLS (online & private offline bundles), MPEG-DASH (ClearKey), and MP4
 */
export function createDesktopPlayer(
  mountEl,
  {
    onRecordProgress,
    onClose,
    onPlaybackSnapshot = () => {},
    getLiveChannels = () => [],
    getEpisodeProgressMap = () => ({}),
  }
) {
  let activeSession = null;
  let previousLiveChannel = null;
  let lastPlayingLiveChannel = null;

  let videoEl = null;
  let hlsInstance = null;
  let shakaInstance = null;
  let hideControlsTimer = null;
  let progressSaveTimer = null;
  let feedbackTimer = null;
  let loadingTimeoutTimer = null;
  let startupStallTimer = null;
  let reconnectTimer = null;
  let reconnectAttempts = 0;
  let isRecoveringNetwork = false;
  let activeOnlineHandler = null;
  let activeOfflineHandler = null;
  let activeLoadAbort = null;
  let activeLoadToken = 0;
  let isLoadingStream = false;
  let activeScrubMouseUpHandler = null;

  let currentVolume = 0.9;
  let isMuted = false;
  let playbackSpeed = 1.0;
  let aspectMode = "fit";
  let autoNextEnabled = true;

  // Dynamic UI references for current playback session
  let openDrawerType = null; // null | "episodes" | "channels" | "settings"
  let selectedDrawerSeasonIdx = 0;
  let drawerBackdropEl = null;
  let nextEpCardEl = null;
  let nextEpDismissed = false;
  let nextEpTriggered = false;
  let feedbackPillEl = null;
  let stageEl = null;

  // Dynamic stream tracks
  let availableQualities = [{ value: "-1", label: "Auto" }];
  let selectedQuality = "-1";
  let onQualitySelectFn = null;

  let availableSubtitles = [{ value: "-1", label: "Off" }];
  let selectedSubtitle = "-1";
  let onSubtitleSelectFn = null;

  let availableAudioTracks = [{ value: "0", label: "Default Audio" }];
  let selectedAudioTrack = "0";
  let onAudioTrackSelectFn = null;

  function showFeedback(message) {
    if (!feedbackPillEl) return;
    feedbackPillEl.textContent = message;
    feedbackPillEl.classList.add("visible");
    clearTimeout(feedbackTimer);
    feedbackTimer = setTimeout(() => {
      if (feedbackPillEl) feedbackPillEl.classList.remove("visible");
    }, 1700);
  }

  function clearStreamTimers() {
    if (loadingTimeoutTimer) {
      clearTimeout(loadingTimeoutTimer);
      loadingTimeoutTimer = null;
    }
    if (startupStallTimer) {
      clearTimeout(startupStallTimer);
      startupStallTimer = null;
    }
    if (reconnectTimer) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
  }

  function getFlatEpisodes(item) {
    if (!item) return [];
    if (Array.isArray(item.seasons) && item.seasons.length > 0) {
      return item.seasons.flatMap((s) => s.episodes || []);
    }
    if (Array.isArray(item.episodes) && item.episodes.length > 0) {
      return item.episodes;
    }
    return [];
  }

  function getAdjacentEpisodes() {
    if (!activeSession || activeSession.isLive) return { prev: null, next: null, all: [], index: -1 };
    const all = getFlatEpisodes(activeSession.item);
    if (all.length <= 1 || !activeSession.episode) return { prev: null, next: null, all, index: -1 };
    const idx = all.findIndex(
      (ep) =>
        ep.id === activeSession.episode.id ||
        (ep.seasonNumber === activeSession.episode.seasonNumber &&
          ep.episodeNumber === activeSession.episode.episodeNumber)
    );
    if (idx < 0) return { prev: null, next: null, all, index: -1 };
    return {
      prev: idx > 0 ? all[idx - 1] : null,
      next: idx < all.length - 1 ? all[idx + 1] : null,
      all,
      index: idx,
    };
  }

  async function destroyEngines() {
    // Invalidate any pending async load immediately
    if (activeLoadAbort) {
      try {
        activeLoadAbort.abort();
      } catch {
        // ignore
      }
      activeLoadAbort = null;
    }
    isLoadingStream = false;
    isRecoveringNetwork = false;
    clearStreamTimers();

    if (activeOnlineHandler) {
      window.removeEventListener("online", activeOnlineHandler);
      activeOnlineHandler = null;
    }
    if (activeOfflineHandler) {
      window.removeEventListener("offline", activeOfflineHandler);
      activeOfflineHandler = null;
    }
    if (activeScrubMouseUpHandler) {
      window.removeEventListener("mouseup", activeScrubMouseUpHandler);
      activeScrubMouseUpHandler = null;
    }
    if (progressSaveTimer) {
      clearInterval(progressSaveTimer);
      progressSaveTimer = null;
    }
    if (hideControlsTimer) {
      clearTimeout(hideControlsTimer);
      hideControlsTimer = null;
    }
    if (feedbackTimer) {
      clearTimeout(feedbackTimer);
      feedbackTimer = null;
    }
    if (hlsInstance) {
      const oldHls = hlsInstance;
      hlsInstance = null;
      try {
        oldHls.stopLoad?.();
        oldHls.detachMedia?.();
        oldHls.destroy();
      } catch {
        // ignore
      }
    }
    if (shakaInstance) {
      const oldShaka = shakaInstance;
      shakaInstance = null;
      try {
        await Promise.race([
          oldShaka.unload?.().catch(() => {}),
          new Promise((r) => setTimeout(r, 600)),
        ]);
        await Promise.race([
          oldShaka.destroy().catch(() => {}),
          new Promise((r) => setTimeout(r, 900)),
        ]);
      } catch {
        // ignore
      }
    }
    if (document.pictureInPictureElement && videoEl && document.pictureInPictureElement === videoEl) {
      await document.exitPictureInPicture().catch(() => {});
    }
    if (videoEl) {
      try {
        videoEl.pause();
        videoEl.removeAttribute("src");
        videoEl.load();
      } catch {
        // ignore
      }
    }
  }

  function emitCrashRecoverySnapshot() {
    if (!activeSession) return;
    const pos = videoEl && Number.isFinite(videoEl.currentTime) ? Math.floor(videoEl.currentTime) : activeSession.resumeAtSec || 0;
    const dur = videoEl && Number.isFinite(videoEl.duration) ? Math.floor(videoEl.duration) : 0;
    try {
      onPlaybackSnapshot({
        item: activeSession.item,
        episode: activeSession.episode,
        positionSec: activeSession.isLive ? 0 : pos,
        durationSec: activeSession.isLive ? 0 : dur,
        isLive: Boolean(activeSession.isLive),
        isOffline: Boolean(activeSession.isOffline),
      });
    } catch {
      // ignore
    }
  }

  function persistCurrentProgress() {
    if (!activeSession || !videoEl) return;
    emitCrashRecoverySnapshot();
    if (activeSession.isLive) return;

    const pos = Math.floor(videoEl.currentTime || 0);
    const dur = Math.floor(videoEl.duration || 0);
    if (pos < 3) return;

    // MIDNIGHT BUSINESS RULE:
    // Record playback into Watch History, while secureStore strictly excludes Midnight from Continue Watching only.
    onRecordProgress({
      id: activeSession.item.id,
      seriesId: activeSession.item.isSeries ? activeSession.item.id : "",
      episodeId: activeSession.episode?.id || "",
      seasonNumber: activeSession.episode?.seasonNumber || 0,
      episodeNumber: activeSession.episode?.episodeNumber || 0,
      title: activeSession.item.title,
      subtitle: activeSession.episode ? activeSession.episode.title : activeSession.item.genre,
      posterUrl: activeSession.item.posterUrl || "",
      backdropUrl: activeSession.item.backdropUrl || "",
      genre: activeSession.item.genre || "Movie",
      type: activeSession.item.type || "movie",
      isSeries: Boolean(activeSession.item.isSeries),
      isLive: false,
      isAdult: Boolean(activeSession.item.isAdult),
      streamUrl: activeSession.streamUrl,
      positionSec: pos,
      durationSec: dur,
    });
  }

  async function switchToEpisode(ep) {
    if (!activeSession || !ep || !ep.streamUrl) return;
    persistCurrentProgress();
    const epProgressMap = getEpisodeProgressMap() || {};
    const saved = activeSession.item.isAdult ? null : epProgressMap[ep.id];
    const resumeSec = saved && !saved.completed ? Number(saved.positionSec || 0) : 0;
    openDrawerType = null;
    await open({
      item: activeSession.item,
      episode: ep,
      resumeAtSec: resumeSec,
      isLive: false,
    });
  }

  async function switchToLiveChannel(ch) {
    if (!ch || !ch.streamUrl) return;
    // Preserve previous working or active live channel so user can return immediately if new channel fails
    if (activeSession?.isLive && activeSession.item && activeSession.item.id !== ch.id) {
      previousLiveChannel = lastPlayingLiveChannel && lastPlayingLiveChannel.id !== ch.id
        ? lastPlayingLiveChannel
        : activeSession.item;
    }
    openDrawerType = null;
    await open({
      item: ch,
      episode: null,
      resumeAtSec: 0,
      isLive: true,
      preservePreviousLive: true,
    });
  }

  async function returnToPreviousChannel() {
    if (!previousLiveChannel) {
      await closePlayer();
      return;
    }
    const target = previousLiveChannel;
    previousLiveChannel = null;
    openDrawerType = null;
    await open({
      item: target,
      episode: null,
      resumeAtSec: 0,
      isLive: true,
      preservePreviousLive: true,
    });
  }

  async function closePlayer() {
    activeLoadToken += 1;
    persistCurrentProgress();
    if (document.pictureInPictureElement) {
      await document.exitPictureInPicture().catch(() => {});
    }
    if (document.fullscreenElement) {
      await document.exitFullscreen().catch(() => {});
    }
    await destroyEngines();
    activeSession = null;
    previousLiveChannel = null;
    lastPlayingLiveChannel = null;
    openDrawerType = null;
    try {
      onPlaybackSnapshot(null);
    } catch {
      // ignore
    }
    mountEl.classList.add("hidden");
    clearChildren(mountEl);
    onClose();
  }

  async function togglePictureInPicture() {
    if (!videoEl || !document.pictureInPictureEnabled || videoEl.disablePictureInPicture) return;
    try {
      if (document.pictureInPictureElement) {
        await document.exitPictureInPicture();
      } else if (videoEl.readyState >= 1) {
        await videoEl.requestPictureInPicture();
      }
    } catch {
      // PiP not available for current media state
    }
  }

  function toggleFullscreen() {
    if (!document.fullscreenElement) {
      mountEl.requestFullscreen?.().catch(() => {
        window.neliDesktop?.windowAction("fullscreen");
      });
    } else {
      document.exitFullscreen?.().catch(() => {
        window.neliDesktop?.windowAction("exit-fullscreen");
      });
    }
  }

  function applyAspectClass() {
    if (!videoEl) return;
    videoEl.classList.remove("aspect-fill", "aspect-zoom");
    if (aspectMode === "fill") videoEl.classList.add("aspect-fill");
    else if (aspectMode === "zoom") videoEl.classList.add("aspect-zoom");
  }

  function renderDrawer() {
    if (!drawerBackdropEl || !activeSession) return;
    clearChildren(drawerBackdropEl);

    if (!openDrawerType) {
      drawerBackdropEl.classList.add("hidden");
      return;
    }

    drawerBackdropEl.classList.remove("hidden");
    if (stageEl) stageEl.classList.remove("controls-hidden");

    const closeDrawer = () => {
      openDrawerType = null;
      renderDrawer();
    };

    const panelBody = el("div", { className: "tv-drawer-body" });
    let drawerTitle = "Settings";

    if (openDrawerType === "episodes") {
      drawerTitle = `Episodes — ${activeSession.item.title}`;
      const seasons =
        Array.isArray(activeSession.item.seasons) && activeSession.item.seasons.length > 0
          ? activeSession.item.seasons
          : [{ seasonNumber: 1, title: "Season 1", episodes: getFlatEpisodes(activeSession.item) }];

      const safeSeasonIdx = Math.min(selectedDrawerSeasonIdx, Math.max(0, seasons.length - 1));

      if (seasons.length > 1) {
        panelBody.appendChild(
          el(
            "div",
            { className: "chip-bar", style: "margin-bottom:8px;" },
            seasons.map((s, idx) =>
              el("button", {
                type: "button",
                className: `chip${idx === safeSeasonIdx ? " active" : ""}`,
                text: s.title || `Season ${s.seasonNumber}`,
                onClick: () => {
                  selectedDrawerSeasonIdx = idx;
                  renderDrawer();
                },
              })
            )
          )
        );
      }

      const progressMap = getEpisodeProgressMap() || {};
      const epList = seasons[safeSeasonIdx]?.episodes || [];

      for (const ep of epList) {
        const isCurrent =
          activeSession.episode &&
          (ep.id === activeSession.episode.id ||
            (ep.seasonNumber === activeSession.episode.seasonNumber &&
              ep.episodeNumber === activeSession.episode.episodeNumber));
        const prog = progressMap[ep.id];
        const pct = prog?.completed ? 100 : Number(prog?.progressPercent || 0);

        panelBody.appendChild(
          el(
            "button",
            {
              type: "button",
              className: `tv-drawer-item${isCurrent ? " active" : ""}`,
              onClick: () => {
                if (!isCurrent) switchToEpisode(ep);
                else closeDrawer();
              },
            },
            [
              el("div", { style: "min-width:0;flex:1;" }, [
                el("div", { style: "display:flex;align-items:center;gap:8px;margin-bottom:3px;" }, [
                  el("span", {
                    className: "episode-num-pill",
                    text: `S${ep.seasonNumber || 1} • E${ep.episodeNumber || 1}`,
                  }),
                  isCurrent ? el("span", { className: "badge pink", text: "PLAYING" }) : null,
                  !isCurrent && prog?.completed
                    ? el("span", { className: "badge muted", text: "Watched" })
                    : null,
                ]),
                el("div", {
                  style: "font-weight:700;font-size:13.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;",
                  text: ep.title || `Episode ${ep.episodeNumber}`,
                }),
                pct > 0
                  ? el("div", { className: "episode-progress-mini", style: "margin-top:6px;" }, [
                      el("div", {
                        className: "episode-progress-mini-fill",
                        style: `width:${Math.min(100, pct)}%`,
                      }),
                    ])
                  : null,
              ]),
              svgIcon(isCurrent ? "check" : "play", 16),
            ]
          )
        );
      }
    } else if (openDrawerType === "channels") {
      drawerTitle = "Live TV Channels";
      const channels = getLiveChannels() || [];
      for (const ch of channels) {
        const isCurrent =
          activeSession.item && (ch.id === activeSession.item.id || ch.name === activeSession.item.name);
        panelBody.appendChild(
          el(
            "button",
            {
              type: "button",
              className: `tv-drawer-item${isCurrent ? " active" : ""}`,
              onClick: () => {
                if (!isCurrent) switchToLiveChannel(ch);
                else closeDrawer();
              },
            },
            [
              el("div", { style: "min-width:0;flex:1;" }, [
                el("div", { style: "font-weight:800;font-size:14px;", text: ch.name }),
                el("div", {
                  style: "font-size:11.5px;color:var(--text-muted);margin-top:2px;",
                  text: `${ch.category || "Live"} • ${String(ch.streamFormat || "LIVE").toUpperCase()}`,
                }),
              ]),
              isCurrent
                ? el("span", { className: "badge live", text: isLoadingStream ? "LOADING" : "ON AIR" })
                : svgIcon("play", 15),
            ]
          )
        );
      }
    } else if (openDrawerType === "settings") {
      drawerTitle = "Playback Settings";

      if (activeSession.sources.length > 0) {
        panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Audio & Language Source" }));
        panelBody.appendChild(
          el(
            "div",
            { className: "tv-setting-chips" },
            activeSession.sources.map((src, idx) =>
              el("button", {
                type: "button",
                className: `tv-setting-chip${idx === activeSession.selectedSourceIndex ? " active" : ""}`,
                text: src.label || src.language || `Source ${idx + 1}`,
                onClick: async () => {
                  if (idx === activeSession.selectedSourceIndex) return;
                  activeLoadToken += 1;
                  activeSession.selectedSourceIndex = idx;
                  activeSession.streamUrl = src.streamUrl;
                  activeSession.clearKeys = src.clearKeys || activeSession.item.clearKeys || null;
                  activeSession.resumeAtSec = Math.floor(videoEl?.currentTime || 0);
                  openDrawerType = null;
                  await destroyEngines();
                  renderAndLoadStream(activeLoadToken);
                },
              })
            )
          )
        );
      }

      panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Audio Track" }));
      panelBody.appendChild(
        el(
          "div",
          { className: "tv-setting-chips" },
          availableAudioTracks.map((tr) =>
            el("button", {
              type: "button",
              className: `tv-setting-chip${selectedAudioTrack === tr.value ? " active" : ""}`,
              text: tr.label,
              onClick: () => {
                selectedAudioTrack = tr.value;
                if (onAudioTrackSelectFn) onAudioTrackSelectFn(tr.value);
                showFeedback(`Audio: ${tr.label}`);
                renderDrawer();
              },
            })
          )
        )
      );

      panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Video Quality" }));
      panelBody.appendChild(
        el(
          "div",
          { className: "tv-setting-chips" },
          availableQualities.map((q) =>
            el("button", {
              type: "button",
              className: `tv-setting-chip${selectedQuality === q.value ? " active" : ""}`,
              text: q.label,
              onClick: () => {
                selectedQuality = q.value;
                if (onQualitySelectFn) onQualitySelectFn(q.value);
                showFeedback(`Quality: ${q.label}`);
                renderDrawer();
              },
            })
          )
        )
      );

      panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Subtitles / Captions" }));
      panelBody.appendChild(
        el(
          "div",
          { className: "tv-setting-chips" },
          availableSubtitles.map((sub) =>
            el("button", {
              type: "button",
              className: `tv-setting-chip${selectedSubtitle === sub.value ? " active" : ""}`,
              text: sub.label,
              onClick: () => {
                selectedSubtitle = sub.value;
                if (onSubtitleSelectFn) onSubtitleSelectFn(sub.value);
                showFeedback(`Subtitles: ${sub.label}`);
                renderDrawer();
              },
            })
          )
        )
      );

      if (!activeSession.isLive) {
        panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Playback Speed" }));
        panelBody.appendChild(
          el(
            "div",
            { className: "tv-setting-chips" },
            SPEED_OPTIONS.map((spd) =>
              el("button", {
                type: "button",
                className: `tv-setting-chip${playbackSpeed === spd ? " active" : ""}`,
                text: `${spd}x`,
                onClick: () => {
                  playbackSpeed = spd;
                  if (videoEl) videoEl.playbackRate = spd;
                  showFeedback(`Speed ${spd}x`);
                  renderDrawer();
                },
              })
            )
          )
        );
      }

      panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Screen Fit / Aspect Ratio" }));
      panelBody.appendChild(
        el(
          "div",
          { className: "tv-setting-chips" },
          ASPECT_OPTIONS.map((opt) =>
            el("button", {
              type: "button",
              className: `tv-setting-chip${aspectMode === opt.id ? " active" : ""}`,
              text: opt.label,
              onClick: () => {
                aspectMode = opt.id;
                applyAspectClass();
                showFeedback(opt.label);
                renderDrawer();
              },
            })
          )
        )
      );

      if (!activeSession.isLive && getFlatEpisodes(activeSession.item).length > 1) {
        panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Series Playback" }));
        panelBody.appendChild(
          el("div", { className: "tv-drawer-item", style: "cursor:default;" }, [
            el("span", { style: "font-size:13px;font-weight:700;", text: "Auto-Play Next Episode" }),
            el("button", {
              type: "button",
              className: `toggle-switch${autoNextEnabled ? " on" : ""}`,
              "aria-label": "Toggle auto-play next episode",
              onClick: () => {
                autoNextEnabled = !autoNextEnabled;
                showFeedback(autoNextEnabled ? "Auto-Next On" : "Auto-Next Off");
                renderDrawer();
              },
            }),
          ])
        );
      }

      panelBody.appendChild(el("div", { className: "tv-drawer-section-label", text: "Keyboard Shortcuts" }));
      panelBody.appendChild(
        el("div", {
          style:
            "font-size:12px;color:var(--text-muted);line-height:1.7;padding:12px;border-radius:12px;background:rgba(255,255,255,0.03);border:1px solid var(--border-subtle);",
          text: "Space: Play/Pause • ←/→: Seek 10s • ↑/↓: Volume • M: Mute • N / B: Next / Prev Episode • E: Episodes • C: Live Channels • S: Settings • P: PiP • F: Fullscreen • Esc: Cancel / Back",
        })
      );
    }

    drawerBackdropEl.appendChild(
      el("div", { className: "tv-drawer-panel" }, [
        el("div", { className: "tv-drawer-header" }, [
          el("h3", { className: "tv-drawer-title", text: drawerTitle }),
          el(
            "button",
            {
              type: "button",
              className: "header-icon-btn",
              "aria-label": "Close panel",
              onClick: closeDrawer,
            },
            [svgIcon("close", 17)]
          ),
        ]),
        panelBody,
      ])
    );
  }

  function updateNextEpisodeOverlay(remainingSec) {
    if (!nextEpCardEl || !activeSession || activeSession.isLive) return;
    const { next } = getAdjacentEpisodes();
    if (!next || nextEpDismissed || remainingSec > 15 || remainingSec <= 0) {
      nextEpCardEl.classList.add("hidden");
      return;
    }

    const secs = Math.max(1, Math.ceil(remainingSec));
    clearChildren(nextEpCardEl);
    nextEpCardEl.classList.remove("hidden");

    nextEpCardEl.appendChild(
      el("div", {
        className: "tv-next-ep-label",
        text: autoNextEnabled ? `UP NEXT IN ${secs}S` : "NEXT EPISODE READY",
      })
    );
    nextEpCardEl.appendChild(
      el("div", {
        className: "tv-next-ep-title",
        text: `S${next.seasonNumber || 1} • E${next.episodeNumber || 1} — ${next.title || "Next Episode"}`,
      })
    );
    nextEpCardEl.appendChild(
      el("div", { className: "tv-next-ep-actions" }, [
        el(
          "button",
          {
            type: "button",
            className: "btn btn-primary btn-sm",
            style: "flex:1;",
            onClick: () => switchToEpisode(next),
          },
          [svgIcon("play", 14), "Play Next"]
        ),
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          text: "Cancel",
          onClick: () => {
            nextEpDismissed = true;
            nextEpCardEl.classList.add("hidden");
          },
        }),
      ])
    );
  }

  function handleKeyDown(e) {
    if (!activeSession || mountEl.classList.contains("hidden")) return;
    if (isTypingElement(e.target)) return;

    const { prev, next, all } = getAdjacentEpisodes();

    if (e.code === "Space") {
      e.preventDefault();
      if (videoEl) {
        if (videoEl.paused) {
          videoEl.play().catch(() => {});
          showFeedback("Playing");
        } else {
          videoEl.pause();
          showFeedback("Paused");
        }
      }
    } else if (e.key === "ArrowRight") {
      e.preventDefault();
      if (videoEl && !activeSession.isLive) {
        videoEl.currentTime = Math.min(videoEl.duration || Infinity, (videoEl.currentTime || 0) + 10);
        showFeedback("+10s");
      }
    } else if (e.key === "ArrowLeft") {
      e.preventDefault();
      if (videoEl && !activeSession.isLive) {
        videoEl.currentTime = Math.max(0, (videoEl.currentTime || 0) - 10);
        showFeedback("-10s");
      }
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      if (videoEl) {
        isMuted = false;
        currentVolume = Math.min(1, Number((currentVolume + 0.1).toFixed(2)));
        videoEl.muted = false;
        videoEl.volume = currentVolume;
        showFeedback(`Volume ${Math.round(currentVolume * 100)}%`);
      }
    } else if (e.key === "ArrowDown") {
      e.preventDefault();
      if (videoEl) {
        currentVolume = Math.max(0, Number((currentVolume - 0.1).toFixed(2)));
        videoEl.volume = currentVolume;
        isMuted = currentVolume === 0;
        videoEl.muted = isMuted;
        showFeedback(isMuted ? "Muted" : `Volume ${Math.round(currentVolume * 100)}%`);
      }
    } else if (e.key === "m" || e.key === "M") {
      e.preventDefault();
      if (videoEl) {
        isMuted = !isMuted;
        videoEl.muted = isMuted;
        showFeedback(isMuted ? "Muted" : `Volume ${Math.round(currentVolume * 100)}%`);
      }
    } else if ((e.key === "n" || e.key === "N") && next) {
      e.preventDefault();
      switchToEpisode(next);
    } else if ((e.key === "b" || e.key === "B") && prev) {
      e.preventDefault();
      switchToEpisode(prev);
    } else if ((e.key === "e" || e.key === "E") && !activeSession.isLive && all.length > 1) {
      e.preventDefault();
      openDrawerType = openDrawerType === "episodes" ? null : "episodes";
      renderDrawer();
    } else if ((e.key === "c" || e.key === "C") && activeSession.isLive) {
      e.preventDefault();
      openDrawerType = openDrawerType === "channels" ? null : "channels";
      renderDrawer();
    } else if (e.key === "s" || e.key === "S") {
      e.preventDefault();
      openDrawerType = openDrawerType === "settings" ? null : "settings";
      renderDrawer();
    } else if (e.key === "f" || e.key === "F") {
      e.preventDefault();
      toggleFullscreen();
    } else if (e.key === "p" || e.key === "P") {
      e.preventDefault();
      togglePictureInPicture();
    } else if ((e.key === ">" || e.key === ".") && e.shiftKey && !activeSession.isLive && videoEl) {
      e.preventDefault();
      const idx = SPEED_OPTIONS.indexOf(playbackSpeed);
      const nextSpd = SPEED_OPTIONS[Math.min(SPEED_OPTIONS.length - 1, idx + 1)];
      playbackSpeed = nextSpd;
      videoEl.playbackRate = nextSpd;
      showFeedback(`Speed ${nextSpd}x`);
    } else if ((e.key === "<" || e.key === ",") && e.shiftKey && !activeSession.isLive && videoEl) {
      e.preventDefault();
      const idx = SPEED_OPTIONS.indexOf(playbackSpeed);
      const prevSpd = SPEED_OPTIONS[Math.max(0, idx - 1)];
      playbackSpeed = prevSpd;
      videoEl.playbackRate = prevSpd;
      showFeedback(`Speed ${prevSpd}x`);
    } else if (/^[0-9]$/.test(e.key) && !activeSession.isLive && videoEl && Number.isFinite(videoEl.duration)) {
      e.preventDefault();
      const pct = Number(e.key) * 10;
      videoEl.currentTime = (pct / 100) * videoEl.duration;
      showFeedback(`Jumped to ${pct}%`);
    } else if (e.key === "Escape") {
      e.preventDefault();
      if (openDrawerType) {
        openDrawerType = null;
        renderDrawer();
      } else if (isLoadingStream && activeSession.isLive && previousLiveChannel) {
        returnToPreviousChannel();
      } else if (document.fullscreenElement) {
        document.exitFullscreen().catch(() => {});
      } else {
        closePlayer();
      }
    }
  }

  window.addEventListener("keydown", handleKeyDown);

  async function open({
    item,
    episode = null,
    resumeAtSec = 0,
    isLive = false,
    preservePreviousLive = false,
  }) {
    // Strictly increment load token BEFORE tearing down previous engine so any in-flight load cancels immediately
    const myToken = ++activeLoadToken;
    if (!preservePreviousLive) {
      previousLiveChannel = null;
      lastPlayingLiveChannel = null;
    }

    await destroyEngines();
    // Another newer switch arrived while destroying previous engine — abort this stale request!
    if (myToken !== activeLoadToken) return;

    const sources = [];
    if (episode?.streamUrl) {
      sources.push({
        label: `${episode.title || "Episode"} (${episode.language || "HD"})`,
        streamUrl: episode.streamUrl,
        clearKeys: null,
      });
    }
    if (Array.isArray(item.playbackSources) && item.playbackSources.length > 0 && !episode) {
      for (const s of item.playbackSources) {
        if (s.streamUrl) sources.push(s);
      }
    } else if (item.streamUrl && !sources.some((s) => s.streamUrl === item.streamUrl)) {
      sources.push({
        label: isLive ? `${item.name || item.title} (LIVE)` : item.language || "Original Audio",
        streamUrl: item.streamUrl,
        clearKeys: item.clearKeys || null,
      });
      if (item.backupStreamUrl && item.backupStreamUrl !== item.streamUrl) {
        sources.push({
          label: `${item.name || item.title} (Backup)`,
          streamUrl: item.backupStreamUrl,
          clearKeys: item.clearKeys || null,
        });
      }
    }

    const activeSource = sources[0];
    if (!activeSource || !activeSource.streamUrl) {
      throw new Error("No playable stream URL is available for this title right now.");
    }

    openDrawerType = null;
    nextEpDismissed = false;
    nextEpTriggered = false;
    availableQualities = [{ value: "-1", label: "Auto" }];
    selectedQuality = "-1";
    onQualitySelectFn = null;
    availableSubtitles = [{ value: "-1", label: "Off" }];
    selectedSubtitle = "-1";
    onSubtitleSelectFn = null;
    availableAudioTracks = [{ value: "0", label: "Default Audio" }];
    selectedAudioTrack = "0";
    onAudioTrackSelectFn = null;
    reconnectAttempts = 0;

    if (episode && Array.isArray(item.seasons)) {
      const sIdx = item.seasons.findIndex((s) => s.seasonNumber === episode.seasonNumber);
      selectedDrawerSeasonIdx = sIdx >= 0 ? sIdx : 0;
    } else {
      selectedDrawerSeasonIdx = 0;
    }

    activeSession = {
      item,
      episode,
      isLive: Boolean(isLive || item.isLive),
      isOffline: Boolean(item.isOffline || String(activeSource.streamUrl || "").startsWith("file://")),
      sources,
      selectedSourceIndex: 0,
      streamUrl: activeSource.streamUrl,
      clearKeys: activeSource.clearKeys || item.clearKeys || null,
      resumeAtSec: item.isAdult ? 0 : Math.max(0, Number(resumeAtSec || 0)),
      failedSourceUrls: new Set(),
    };

    emitCrashRecoverySnapshot();
    mountEl.classList.remove("hidden");
    renderAndLoadStream(myToken);
  }

  async function renderAndLoadStream(loadToken = activeLoadToken) {
    if (loadToken !== activeLoadToken) return;
    clearChildren(mountEl);
    const session = activeSession;
    if (!session) return;

    isLoadingStream = true;
    activeLoadAbort = new AbortController();
    const abortSignal = activeLoadAbort.signal;

    const { prev: prevEp, next: nextEp, all: allEpisodes } = getAdjacentEpisodes();
    const hasEpisodes = !session.isLive && allEpisodes.length > 1;
    const liveChannels = session.isLive ? getLiveChannels() || [] : [];

    stageEl = el("div", { className: "player-stage" });
    videoEl = el("video", {
      className: "player-video",
      autoplay: true,
      playsinline: true,
    });
    videoEl.volume = currentVolume;
    videoEl.muted = isMuted;
    videoEl.playbackRate = session.isLive ? 1.0 : playbackSpeed;
    applyAspectClass();

    const statusOverlay = el("div", { className: "player-status-overlay" });

    const renderLoadingOverlay = (detailText = "") => {
      clearChildren(statusOverlay);
      statusOverlay.classList.remove("hidden");
      const titleLabel = session.episode
        ? `Loading ${session.item.title} • S${session.episode.seasonNumber || 1}E${session.episode.episodeNumber || 1}...`
        : `Loading ${session.item.title || session.item.name}...`;

      const actionButtons = [];
      if (session.isLive && previousLiveChannel) {
        actionButtons.push(
          el(
            "button",
            {
              type: "button",
              className: "btn btn-primary btn-sm",
              onClick: () => returnToPreviousChannel(),
            },
            [svgIcon("back", 14), `Back to ${previousLiveChannel.name || previousLiveChannel.title}`]
          )
        );
      }
      if (session.isLive && liveChannels.length > 1) {
        actionButtons.push(
          el(
            "button",
            {
              type: "button",
              className: "btn btn-secondary btn-sm",
              onClick: () => {
                openDrawerType = "channels";
                renderDrawer();
              },
            },
            [svgIcon("live", 14), "Switch Channel"]
          )
        );
      }
      actionButtons.push(
        el(
          "button",
          {
            type: "button",
            className: "btn btn-secondary btn-sm",
            onClick: () => {
              if (session.isLive && previousLiveChannel) {
                returnToPreviousChannel();
              } else {
                closePlayer();
              }
            },
          },
          [svgIcon("close", 14), "Cancel"]
        )
      );

      statusOverlay.appendChild(
        el("div", { className: "player-status-card" }, [
          el("div", { className: "spinner" }),
          el("div", { className: "player-status-title", text: titleLabel }),
          el("div", {
            className: "player-status-sub",
            text:
              detailText ||
              (session.isLive
                ? "Connecting to live broadcast stream. You can cancel or switch channels anytime."
                : "Preparing stream..."),
          }),
          el("div", { className: "player-status-actions" }, actionButtons),
        ])
      );
    };

    const showPlayerError = (msg) => {
      if (loadToken !== activeLoadToken) return;
      isLoadingStream = false;
      clearStreamTimers();
      clearChildren(statusOverlay);
      statusOverlay.classList.remove("hidden");
      if (stageEl) stageEl.classList.remove("controls-hidden");

      const errorActions = [
        el(
          "button",
          {
            type: "button",
            className: "btn btn-primary btn-sm",
            onClick: async () => {
              if (!activeSession) return;
              const nextToken = ++activeLoadToken;
              activeSession.failedSourceUrls = new Set();
              activeSession.selectedSourceIndex = 0;
              const first = activeSession.sources[0];
              if (first) {
                activeSession.streamUrl = first.streamUrl;
                activeSession.clearKeys = first.clearKeys || activeSession.item.clearKeys || null;
              }
              await destroyEngines();
              if (nextToken === activeLoadToken) {
                renderAndLoadStream(nextToken);
              }
            },
          },
          [svgIcon("refresh", 14), "Retry"]
        ),
      ];

      if (session.isLive && previousLiveChannel) {
        errorActions.push(
          el(
            "button",
            {
              type: "button",
              className: "btn btn-secondary btn-sm",
              onClick: () => returnToPreviousChannel(),
            },
            [svgIcon("back", 14), `Back to ${previousLiveChannel.name || previousLiveChannel.title}`]
          )
        );
      }

      if (session.isLive && liveChannels.length > 1) {
        errorActions.push(
          el(
            "button",
            {
              type: "button",
              className: "btn btn-secondary btn-sm",
              onClick: () => {
                openDrawerType = "channels";
                renderDrawer();
              },
            },
            [svgIcon("live", 14), "Choose Channel"]
          )
        );
      }

      errorActions.push(
        el(
          "button",
          {
            type: "button",
            className: "btn btn-secondary btn-sm",
            onClick: closePlayer,
          },
          [svgIcon("close", 14), "Close Player"]
        )
      );

      statusOverlay.appendChild(
        el("div", { className: "player-status-card error" }, [
          el("div", { className: "player-status-title error", text: session.isLive ? "Channel Unavailable" : "Playback Error" }),
          el("div", { className: "player-status-sub", text: msg }),
          el("div", { className: "player-status-actions" }, errorActions),
        ])
      );
    };

    renderLoadingOverlay();

    feedbackPillEl = el("div", { className: "tv-player-feedback-pill" });

    const subParts = [];
    if (session.isLive) {
      subParts.push(
        el("span", { className: "live-pulse-pill" }, [el("span", { className: "live-pulse-dot" }), "LIVE"])
      );
      if (session.item.category) {
        subParts.push(el("span", { text: session.item.category }));
      }
    } else {
      if (session.isOffline) {
        subParts.push(el("span", { className: "badge cyan", text: "OFFLINE" }));
      }
      if (session.episode) {
        subParts.push(
          el("span", {
            className: "episode-num-pill",
            text: `S${session.episode.seasonNumber || 1} • E${session.episode.episodeNumber || 1}`,
          })
        );
        subParts.push(el("span", { text: session.episode.title || `Episode ${session.episode.episodeNumber}` }));
      } else if (session.item.genre) {
        subParts.push(el("span", { text: session.item.genre }));
      }
      if (session.item.isAdult) {
        subParts.push(el("span", { className: "badge muted", text: "Midnight • Private" }));
      }
    }

    const topBar = el("div", { className: "tv-player-top" }, [
      el("div", { className: "tv-player-title-group" }, [
        el(
          "button",
          {
            type: "button",
            className: "tv-player-back-btn",
            title: "Back (Esc)",
            "aria-label": "Exit player",
            onClick: closePlayer,
          },
          [svgIcon("back", 20)]
        ),
        el("div", { className: "tv-player-heading" }, [
          el("div", {
            className: "tv-player-title",
            text: session.item.title || session.item.name,
          }),
          el("div", { className: "tv-player-subrow" }, subParts),
        ]),
      ]),
      el("div", { className: "tv-player-top-right" }, [
        session.isLive && previousLiveChannel
          ? el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary btn-sm",
                title: `Return to ${previousLiveChannel.name}`,
                onClick: () => returnToPreviousChannel(),
              },
              [svgIcon("back", 14), previousLiveChannel.name]
            )
          : null,
        session.isLive && liveChannels.length > 1
          ? el(
              "button",
              {
                type: "button",
                className: "btn btn-secondary btn-sm",
                title: "Switch Live Channel (C)",
                onClick: () => {
                  openDrawerType = openDrawerType === "channels" ? null : "channels";
                  renderDrawer();
                },
              },
              [svgIcon("live", 14), "Channels"]
            )
          : null,
        el(
          "button",
          {
            type: "button",
            className: "tv-pill-btn icon-only",
            title: "Close player (Esc)",
            "aria-label": "Close player",
            onClick: closePlayer,
          },
          [svgIcon("close", 18)]
        ),
      ]),
    ]);

    const curTimeEl = el("span", { className: "tv-time-text", text: session.isLive ? "LIVE" : "0:00" });
    const durTimeEl = el("span", { className: "tv-time-text right", text: session.isLive ? "HD" : "0:00" });
    const bufferedBar = el("div", { className: "tv-scrub-buffered" });
    const playedBar = el("div", { className: "tv-scrub-played" });
    const scrubThumb = el("div", { className: "tv-scrub-thumb" });
    const scrubTooltip = el("div", { className: "tv-scrub-tooltip", text: "0:00" });

    const scrubTrack = el("div", { className: "tv-scrub-track" }, [
      el("div", { className: "tv-scrub-rail" }, [bufferedBar, playedBar]),
      scrubThumb,
      scrubTooltip,
    ]);

    if (!session.isLive) {
      let isDragging = false;
      const seekFromPointer = (clientX) => {
        if (!videoEl || !videoEl.duration || !Number.isFinite(videoEl.duration)) return;
        const rect = scrubTrack.getBoundingClientRect();
        const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / Math.max(1, rect.width)));
        videoEl.currentTime = ratio * videoEl.duration;
      };
      scrubTrack.addEventListener("mousemove", (e) => {
        if (!videoEl || !videoEl.duration || !Number.isFinite(videoEl.duration)) return;
        const rect = scrubTrack.getBoundingClientRect();
        const ratio = Math.min(1, Math.max(0, (e.clientX - rect.left) / Math.max(1, rect.width)));
        scrubTooltip.style.left = `${ratio * 100}%`;
        scrubTooltip.textContent = formatDuration(ratio * videoEl.duration);
        if (isDragging) seekFromPointer(e.clientX);
      });
      scrubTrack.addEventListener("mousedown", (e) => {
        isDragging = true;
        seekFromPointer(e.clientX);
      });
      activeScrubMouseUpHandler = () => {
        isDragging = false;
      };
      window.addEventListener("mouseup", activeScrubMouseUpHandler);
    } else {
      playedBar.style.width = "100%";
      scrubTrack.style.cursor = "default";
    }

    const playPauseBtn = el(
      "button",
      {
        type: "button",
        className: "tv-pill-btn icon-only primary",
        title: "Play / Pause (Space)",
        "aria-label": "Play or Pause",
        onClick: () => {
          if (videoEl.paused) videoEl.play().catch(() => {});
          else videoEl.pause();
        },
      },
      [svgIcon("pause", 18)]
    );

    const muteBtn = el(
      "button",
      {
        type: "button",
        className: "tv-pill-btn icon-only",
        style: "border:0;background:transparent;",
        title: "Mute / Unmute (M)",
        "aria-label": "Toggle mute",
        onClick: () => {
          isMuted = !isMuted;
          videoEl.muted = isMuted;
          muteBtn.replaceChildren(svgIcon(isMuted ? "volume_mute" : "volume", 16));
        },
      },
      [svgIcon(isMuted ? "volume_mute" : "volume", 16)]
    );

    const volumeSlider = el("input", {
      type: "range",
      className: "tv-volume-slider",
      min: "0",
      max: "1",
      step: "0.05",
      value: String(currentVolume),
      "aria-label": "Volume",
      onInput: (e) => {
        currentVolume = Number(e.target.value);
        videoEl.volume = currentVolume;
        isMuted = currentVolume === 0;
        videoEl.muted = isMuted;
        muteBtn.replaceChildren(svgIcon(isMuted ? "volume_mute" : "volume", 16));
      },
    });

    const pipSupported = Boolean(document.pictureInPictureEnabled && !videoEl.disablePictureInPicture);
    const pipBtn = pipSupported
      ? el(
          "button",
          {
            type: "button",
            className: "tv-pill-btn icon-only",
            title: "Picture-in-Picture (P)",
            "aria-label": "Toggle Picture-in-Picture",
            onClick: togglePictureInPicture,
          },
          [svgIcon("pip", 17)]
        )
      : null;

    const ccBtn = el(
      "button",
      {
        type: "button",
        className: "tv-pill-btn icon-only",
        title: "Subtitles / Captions",
        "aria-label": "Subtitles and Captions",
        onClick: () => {
          if (availableSubtitles.length > 1) {
            const nextVal = selectedSubtitle === "-1" ? availableSubtitles[1].value : "-1";
            selectedSubtitle = nextVal;
            if (onSubtitleSelectFn) onSubtitleSelectFn(nextVal);
            ccBtn.classList.toggle("active", nextVal !== "-1");
            showFeedback(nextVal !== "-1" ? "Subtitles On" : "Subtitles Off");
          } else {
            openDrawerType = "settings";
            renderDrawer();
          }
        },
      },
      [svgIcon("cc", 17)]
    );

    const leftControls = el("div", { className: "tv-controls-group" }, [
      hasEpisodes
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only",
              disabled: !prevEp,
              title: prevEp ? `Previous: ${prevEp.title} (B)` : "First episode",
              "aria-label": "Previous episode",
              onClick: () => prevEp && switchToEpisode(prevEp),
            },
            [svgIcon("skip_prev", 17)]
          )
        : null,
      playPauseBtn,
      hasEpisodes
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only",
              disabled: !nextEp,
              title: nextEp ? `Next: ${nextEp.title} (N)` : "Last episode",
              "aria-label": "Next episode",
              onClick: () => nextEp && switchToEpisode(nextEp),
            },
            [svgIcon("skip_next", 17)]
          )
        : null,
      !session.isLive
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only",
              title: "Rewind 10 seconds (←)",
              "aria-label": "Rewind 10 seconds",
              onClick: () => {
                videoEl.currentTime = Math.max(0, (videoEl.currentTime || 0) - 10);
                showFeedback("-10s");
              },
            },
            [svgIcon("rewind_10", 17)]
          )
        : null,
      !session.isLive
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only",
              title: "Forward 10 seconds (→)",
              "aria-label": "Forward 10 seconds",
              onClick: () => {
                videoEl.currentTime = Math.min(videoEl.duration || Infinity, (videoEl.currentTime || 0) + 10);
                showFeedback("+10s");
              },
            },
            [svgIcon("forward_10", 17)]
          )
        : null,
      !session.isLive
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only",
              title: "Restart from beginning",
              "aria-label": "Restart video",
              onClick: () => {
                videoEl.currentTime = 0;
                showFeedback("Restarted");
              },
            },
            [svgIcon("replay", 17)]
          )
        : null,
      el("div", { className: "tv-volume-cluster" }, [muteBtn, volumeSlider]),
    ]);

    const rightControls = el("div", { className: "tv-controls-group" }, [
      hasEpisodes
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only has-badge",
              title: `Browse Episodes (${allEpisodes.length}) (E)`,
              "aria-label": `Episodes (${allEpisodes.length})`,
              onClick: () => {
                openDrawerType = openDrawerType === "episodes" ? null : "episodes";
                renderDrawer();
              },
            },
            [
              svgIcon("episodes", 17),
              el("span", { className: "tv-icon-badge", text: String(allEpisodes.length) }),
            ]
          )
        : null,
      session.isLive && liveChannels.length > 1
        ? el(
            "button",
            {
              type: "button",
              className: "tv-pill-btn icon-only has-badge",
              title: `Switch Live Channel (${liveChannels.length}) (C)`,
              "aria-label": `Live Channels (${liveChannels.length})`,
              onClick: () => {
                openDrawerType = openDrawerType === "channels" ? null : "channels";
                renderDrawer();
              },
            },
            [
              svgIcon("live", 17),
              el("span", { className: "tv-icon-badge", text: String(liveChannels.length) }),
            ]
          )
        : null,
      !session.isLive
        ? el("button", {
            type: "button",
            className: "tv-pill-btn speed-quick-btn",
            title: "Cycle Playback Speed (Shift + < / >)",
            text: `${playbackSpeed}x`,
            onClick: (e) => {
              const curIdx = SPEED_OPTIONS.indexOf(playbackSpeed);
              const nextSpd = SPEED_OPTIONS[(curIdx + 1) % SPEED_OPTIONS.length];
              playbackSpeed = nextSpd;
              if (videoEl) videoEl.playbackRate = nextSpd;
              e.currentTarget.textContent = `${nextSpd}x`;
              showFeedback(`Speed ${nextSpd}x`);
            },
          })
        : null,
      ccBtn,
      pipBtn,
      el(
        "button",
        {
          type: "button",
          className: "tv-pill-btn icon-only",
          title: "Audio, Subtitles, Quality & Settings (S)",
          "aria-label": "Playback Settings",
          onClick: () => {
            openDrawerType = openDrawerType === "settings" ? null : "settings";
            renderDrawer();
          },
        },
        [svgIcon("settings", 17)]
      ),
      el(
        "button",
        {
          type: "button",
          className: "tv-pill-btn icon-only",
          title: "Fullscreen (F)",
          "aria-label": "Toggle fullscreen",
          onClick: toggleFullscreen,
        },
        [svgIcon("fullscreen", 17)]
      ),
    ]);

    const bottomBar = el("div", { className: "tv-player-bottom" }, [
      el("div", { className: "tv-timeline-wrap" }, [curTimeEl, scrubTrack, durTimeEl]),
      el("div", { className: "tv-controls-row" }, [leftControls, rightControls]),
    ]);

    nextEpCardEl = el("div", { className: "tv-next-ep-card hidden" });

    drawerBackdropEl = el("div", {
      className: "tv-drawer-backdrop hidden",
      onClick: (e) => {
        if (e.target === e.currentTarget) {
          openDrawerType = null;
          renderDrawer();
        }
      },
    });

    stageEl.appendChild(videoEl);
    stageEl.appendChild(statusOverlay);
    stageEl.appendChild(feedbackPillEl);
    stageEl.appendChild(topBar);
    stageEl.appendChild(bottomBar);
    stageEl.appendChild(nextEpCardEl);
    stageEl.appendChild(drawerBackdropEl);
    mountEl.appendChild(stageEl);

    const resetControlsAutoHide = () => {
      if (!stageEl) return;
      stageEl.classList.remove("controls-hidden");
      clearTimeout(hideControlsTimer);
      hideControlsTimer = setTimeout(() => {
        if (videoEl && !videoEl.paused && !openDrawerType && !isLoadingStream && stageEl) {
          stageEl.classList.add("controls-hidden");
        }
      }, 3200);
    };

    const markStreamReady = () => {
      if (loadToken !== activeLoadToken) return;
      isLoadingStream = false;
      isRecoveringNetwork = false;
      reconnectAttempts = 0;
      clearStreamTimers();
      statusOverlay.classList.add("hidden");
      if (session.isLive) {
        lastPlayingLiveChannel = session.item;
      }
      resetControlsAutoHide();
    };

    const startNetworkRecovery = (reasonText = "Internet connection lost. Waiting to reconnect...") => {
      if (loadToken !== activeLoadToken || session.isOffline) return;
      if (!session.isLive && videoEl && Number.isFinite(videoEl.currentTime) && videoEl.currentTime > 3) {
        session.resumeAtSec = Math.floor(videoEl.currentTime);
        persistCurrentProgress();
      }
      isRecoveringNetwork = true;
      isLoadingStream = true;
      clearStreamTimers();
      reconnectAttempts += 1;
      const retryDelayMs = Math.min(10_000, 2500 + reconnectAttempts * 1500);
      renderLoadingOverlay(
        `${reasonText} (Attempt ${reconnectAttempts} — automatic recovery armed)`
      );
      if (navigator.onLine) {
        reconnectTimer = setTimeout(async () => {
          if (loadToken !== activeLoadToken || !activeSession || activeSession !== session) return;
          if (!navigator.onLine) {
            renderLoadingOverlay("Waiting for internet connection to return...");
            return;
          }
          if (hlsInstance) {
            try {
              hlsInstance.startLoad();
              videoEl?.play().catch(() => {});
              return;
            } catch {
              // fall through to clean reload
            }
          }
          const nextToken = ++activeLoadToken;
          await destroyEngines();
          if (nextToken === activeLoadToken && activeSession === session) {
            renderAndLoadStream(nextToken);
          }
        }, retryDelayMs);
      }
    };

    if (!session.isOffline) {
      activeOfflineHandler = () => {
        if (loadToken !== activeLoadToken) return;
        startNetworkRecovery("Connection interrupted — will resume automatically once back online.");
      };
      activeOnlineHandler = async () => {
        if (loadToken !== activeLoadToken || !activeSession || activeSession !== session) return;
        if (!isRecoveringNetwork && videoEl && !videoEl.paused && videoEl.readyState >= 3) return;
        showFeedback("Connection restored — resuming playback...");
        if (!session.isLive && videoEl && Number.isFinite(videoEl.currentTime) && videoEl.currentTime > 3) {
          session.resumeAtSec = Math.floor(videoEl.currentTime);
        }
        const nextToken = ++activeLoadToken;
        await destroyEngines();
        if (nextToken === activeLoadToken && activeSession === session) {
          renderAndLoadStream(nextToken);
        }
      };
      window.addEventListener("offline", activeOfflineHandler);
      window.addEventListener("online", activeOnlineHandler);
    }

    stageEl.addEventListener("mousemove", resetControlsAutoHide);
    videoEl.addEventListener("click", () => {
      if (openDrawerType) {
        openDrawerType = null;
        renderDrawer();
        return;
      }
      if (videoEl.paused) videoEl.play().catch(() => {});
      else videoEl.pause();
    });
    videoEl.addEventListener("dblclick", toggleFullscreen);

    videoEl.addEventListener("play", () => {
      playPauseBtn.replaceChildren(svgIcon("pause", 18));
      markStreamReady();
    });
    videoEl.addEventListener("playing", markStreamReady);
    videoEl.addEventListener("seeked", () => {
      persistCurrentProgress();
    });
    videoEl.addEventListener("pause", () => {
      playPauseBtn.replaceChildren(svgIcon("play", 18));
      if (stageEl) stageEl.classList.remove("controls-hidden");
      persistCurrentProgress();
    });
    videoEl.addEventListener("waiting", () => {
      if (loadToken !== activeLoadToken) return;
      if (!navigator.onLine && !session.isOffline) {
        startNetworkRecovery("Connection lost while buffering.");
        return;
      }
      isLoadingStream = true;
      renderLoadingOverlay("Buffering stream...");
    });

    if (pipBtn) {
      videoEl.addEventListener("enterpictureinpicture", () => {
        pipBtn.replaceChildren(svgIcon("pip", 17));
        pipBtn.title = "Exit Picture-in-Picture (P)";
        pipBtn.classList.add("active");
      });
      videoEl.addEventListener("leavepictureinpicture", () => {
        pipBtn.replaceChildren(svgIcon("pip", 17));
        pipBtn.title = "Picture-in-Picture (P)";
        pipBtn.classList.remove("active");
      });
    }

    videoEl.addEventListener("timeupdate", () => {
      if (session.isLive || !videoEl.duration || !Number.isFinite(videoEl.duration)) return;
      const cur = videoEl.currentTime || 0;
      const dur = videoEl.duration;
      const pct = Math.min(100, Math.max(0, (cur / dur) * 100));
      playedBar.style.width = `${pct}%`;
      scrubThumb.style.left = `${pct}%`;
      curTimeEl.textContent = formatDuration(cur);
      durTimeEl.textContent = formatDuration(dur);

      if (videoEl.buffered && videoEl.buffered.length > 0) {
        const buffEnd = videoEl.buffered.end(videoEl.buffered.length - 1);
        bufferedBar.style.width = `${Math.min(100, (buffEnd / dur) * 100)}%`;
      }

      const remaining = dur - cur;
      updateNextEpisodeOverlay(remaining);
    });

    videoEl.addEventListener("ended", () => {
      persistCurrentProgress();
      const { next } = getAdjacentEpisodes();
      if (next && autoNextEnabled && !nextEpDismissed && !nextEpTriggered) {
        nextEpTriggered = true;
        switchToEpisode(next);
      }
    });

    let failoverInFlight = false;

    const tryAutomaticFailover = async (reasonMsg) => {
      if (failoverInFlight || loadToken !== activeLoadToken || !activeSession || activeSession !== session) {
        return false;
      }
      clearStreamTimers();
      session.failedSourceUrls.add(session.streamUrl);

      const nextIndex = session.sources.findIndex(
        (src, idx) =>
          idx !== session.selectedSourceIndex &&
          src?.streamUrl &&
          !session.failedSourceUrls.has(src.streamUrl)
      );

      if (nextIndex < 0) {
        showPlayerError(reasonMsg);
        return false;
      }

      failoverInFlight = true;
      const nextSrc = session.sources[nextIndex];
      const resumePos = !session.isLive && videoEl && Number.isFinite(videoEl.currentTime)
        ? Math.floor(videoEl.currentTime)
        : 0;
      if (resumePos > 3) {
        session.resumeAtSec = resumePos;
      }
      const nextToken = ++activeLoadToken;
      session.selectedSourceIndex = nextIndex;
      session.streamUrl = nextSrc.streamUrl;
      session.clearKeys = nextSrc.clearKeys || session.item.clearKeys || null;

      showFeedback(`Switching to backup stream (${nextSrc.label || `Source ${nextIndex + 1}`})...`);
      await destroyEngines();
      if (nextToken === activeLoadToken && activeSession === session) {
        renderAndLoadStream(nextToken);
      }
      return true;
    };

    const url = session.streamUrl;
    const isDash = /\.mpd(\?|$)/i.test(url) || session.item?.streamFormat === "dash";
    const isHls = /\.m3u8(\?|$)/i.test(url) || session.item?.streamFormat === "hls";

    const hasUntriedBackup = session.sources.some(
      (s, i) => i !== session.selectedSourceIndex && s?.streamUrl && !session.failedSourceUrls.has(s.streamUrl)
    );

    // Guaranteed loading timeout for ALL channels & streams — prevents endless loading traps!
    loadingTimeoutTimer = setTimeout(async () => {
      if (loadToken !== activeLoadToken || !isLoadingStream) return;
      if (hasUntriedBackup) {
        await tryAutomaticFailover("Primary stream timed out while connecting.");
      } else {
        await destroyEngines();
        showPlayerError(
          session.isLive
            ? `"${session.item.name || session.item.title}" took too long to respond. The broadcast stream may be temporarily offline or geo-restricted.`
            : "This video stream timed out while loading. Please check your connection and retry."
        );
      }
    }, hasUntriedBackup ? BACKUP_FAILOVER_TIMEOUT_MS : STREAM_LOAD_TIMEOUT_MS);

    if (hasUntriedBackup) {
      startupStallTimer = setTimeout(() => {
        if (loadToken === activeLoadToken && activeSession === session && videoEl && videoEl.readyState < 2) {
          tryAutomaticFailover("Primary stream stalled before playback began.");
        }
      }, BACKUP_FAILOVER_TIMEOUT_MS);
    }

    try {
      if (isDash && window.shaka) {
        window.shaka.polyfill.installAll();
        const playerInst = new window.shaka.Player();
        shakaInstance = playerInst;
        await playerInst.attach(videoEl);
        if (abortSignal.aborted || loadToken !== activeLoadToken) {
          await playerInst.destroy().catch(() => {});
          return;
        }
        const shakaConfig = {
          streaming: {
            bufferingGoal: session.isLive ? 10 : 18,
            rebufferingGoal: 1.5,
            retryParameters: {
              timeout: 9_000,
              maxAttempts: 2,
              baseDelay: 350,
            },
          },
          manifest: {
            retryParameters: {
              timeout: 9_000,
              maxAttempts: 2,
              baseDelay: 350,
            },
          },
        };
        if (session.clearKeys && Object.keys(session.clearKeys).length > 0) {
          shakaConfig.drm = { clearKeys: session.clearKeys };
        }
        playerInst.configure(shakaConfig);
        playerInst.addEventListener("error", (ev) => {
          if (loadToken !== activeLoadToken) return;
          tryAutomaticFailover(
            `Broadcast stream unavailable (DASH error ${ev?.detail?.code || "network"}).`
          );
        });

        await playerInst.load(url);
        if (abortSignal.aborted || loadToken !== activeLoadToken) {
          await playerInst.destroy().catch(() => {});
          return;
        }

        const tracks = playerInst.getVariantTracks?.() || [];
        const uniqueHeights = Array.from(new Set(tracks.map((t) => t.height).filter(Boolean))).sort(
          (a, b) => b - a
        );
        availableQualities = [
          { value: "-1", label: "Auto" },
          ...uniqueHeights.map((h) => ({ value: String(h), label: `${h}p` })),
        ];
        onQualitySelectFn = (valStr) => {
          if (!shakaInstance) return;
          const val = Number(valStr);
          if (val < 0) {
            shakaInstance.configure({ abr: { enabled: true } });
          } else {
            const match = tracks.find((t) => t.height === val);
            if (match) {
              shakaInstance.configure({ abr: { enabled: false } });
              shakaInstance.selectVariantTrack(match, true);
            }
          }
        };
        const shakaAudio = playerInst.getAudioLanguagesAndRoles?.() || [];
        if (shakaAudio.length > 0) {
          availableAudioTracks = shakaAudio.map((a, idx) => ({
            value: String(idx),
            label: a.language ? a.language.toUpperCase() : `Audio ${idx + 1}`,
          }));
          selectedAudioTrack = "0";
          onAudioTrackSelectFn = (valStr) => {
            const picked = shakaAudio[Number(valStr)];
            if (picked && shakaInstance) {
              shakaInstance.selectAudioLanguage(picked.language, picked.role || "");
            }
          };
        }
        if (session.resumeAtSec > 5 && !session.isLive) {
          videoEl.currentTime = session.resumeAtSec;
          showFeedback(`Resuming from ${formatDuration(session.resumeAtSec)}`);
        }
        videoEl.play().catch(() => {});
      } else if (isHls && window.Hls && window.Hls.isSupported()) {
        const hlsInst = new window.Hls({
          enableWorker: true,
          lowLatencyMode: session.isLive,
          startFragPrefetch: true,
          maxBufferLength: session.isLive ? 12 : 24,
          maxMaxBufferLength: 45,
          manifestLoadingTimeOut: 8000,
          levelLoadingTimeOut: 8000,
          fragLoadingTimeOut: 10000,
        });
        hlsInstance = hlsInst;
        hlsInst.loadSource(url);
        hlsInst.attachMedia(videoEl);
        hlsInst.on(window.Hls.Events.MANIFEST_PARSED, (_e, data) => {
          if (loadToken !== activeLoadToken) return;
          const levels = data.levels || [];
          availableQualities = [
            { value: "-1", label: "Auto" },
            ...levels.map((lv, idx) => ({
              value: String(idx),
              label: lv.height ? `${lv.height}p` : `Level ${idx + 1}`,
            })),
          ];
          onQualitySelectFn = (valStr) => {
            if (hlsInstance) hlsInstance.currentLevel = Number(valStr);
          };
          if (session.resumeAtSec > 5 && !session.isLive) {
            videoEl.currentTime = session.resumeAtSec;
            showFeedback(`Resuming from ${formatDuration(session.resumeAtSec)}`);
          }
          videoEl.play().catch(() => {});
        });
        hlsInst.on(window.Hls.Events.AUDIO_TRACKS_UPDATED, () => {
          if (loadToken !== activeLoadToken || !hlsInstance) return;
          const audioList = hlsInstance.audioTracks || [];
          if (audioList.length > 0) {
            availableAudioTracks = audioList.map((tr, idx) => ({
              value: String(idx),
              label: tr.name || (tr.lang ? tr.lang.toUpperCase() : `Audio ${idx + 1}`),
            }));
            selectedAudioTrack = String(Math.max(0, hlsInstance.audioTrack || 0));
            onAudioTrackSelectFn = (valStr) => {
              if (hlsInstance) hlsInstance.audioTrack = Number(valStr);
            };
          }
        });
        hlsInst.on(window.Hls.Events.SUBTITLE_TRACKS_UPDATED, () => {
          if (loadToken !== activeLoadToken || !hlsInstance) return;
          availableSubtitles = [
            { value: "-1", label: "Off" },
            ...(hlsInstance.subtitleTracks || []).map((tr, idx) => ({
              value: String(idx),
              label: tr.name || tr.lang || `Track ${idx + 1}`,
            })),
          ];
          onSubtitleSelectFn = (valStr) => {
            if (hlsInstance) hlsInstance.subtitleTrack = Number(valStr);
          };
        });
        hlsInst.on(window.Hls.Events.ERROR, (_e, data) => {
          if (loadToken !== activeLoadToken) return;
          if (data?.fatal) {
            if (data.type === window.Hls.ErrorTypes.NETWORK_ERROR && !session.isOffline && (!navigator.onLine || reconnectAttempts < 2)) {
              startNetworkRecovery("Network hiccup detected — recovering stream...");
              return;
            }
            if (data.type === window.Hls.ErrorTypes.MEDIA_ERROR && !session.recoveredHlsMediaOnce) {
              session.recoveredHlsMediaOnce = true;
              try {
                hlsInst.recoverMediaError();
                return;
              } catch {
                // fall through to automatic backup failover
              }
            }
            tryAutomaticFailover(`Stream could not be loaded (${data.details || "network error"}).`);
          }
        });
      } else {
        videoEl.src = url;
        videoEl.addEventListener(
          "loadedmetadata",
          () => {
            if (loadToken !== activeLoadToken) return;
            if (videoEl.audioTracks && videoEl.audioTracks.length > 0) {
              const nativeAudio = Array.from(videoEl.audioTracks);
              availableAudioTracks = nativeAudio.map((tr, idx) => ({
                value: String(idx),
                label: tr.label || (tr.language ? tr.language.toUpperCase() : `Audio ${idx + 1}`),
              }));
              onAudioTrackSelectFn = (valStr) => {
                const targetIdx = Number(valStr);
                nativeAudio.forEach((tr, i) => {
                  tr.enabled = i === targetIdx;
                });
              };
            }
            if (videoEl.textTracks && videoEl.textTracks.length > 0) {
              const nativeSubs = Array.from(videoEl.textTracks);
              availableSubtitles = [
                { value: "-1", label: "Off" },
                ...nativeSubs.map((tr, idx) => ({
                  value: String(idx),
                  label: tr.label || (tr.language ? tr.language.toUpperCase() : `Subtitle ${idx + 1}`),
                })),
              ];
              onSubtitleSelectFn = (valStr) => {
                const targetIdx = Number(valStr);
                nativeSubs.forEach((tr, i) => {
                  tr.mode = i === targetIdx ? "showing" : "disabled";
                });
              };
            }
            if (session.resumeAtSec > 5 && !session.isLive) {
              videoEl.currentTime = session.resumeAtSec;
              showFeedback(`Resuming from ${formatDuration(session.resumeAtSec)}`);
            }
            videoEl.play().catch(() => {});
          },
          { once: true }
        );
        videoEl.addEventListener("error", () => {
          if (loadToken !== activeLoadToken) return;
          if (!navigator.onLine && !session.isOffline) {
            startNetworkRecovery("Connection dropped — waiting for internet to resume playback.");
            return;
          }
          tryAutomaticFailover(
            session.isOffline
              ? "This downloaded video file could not be decoded. Please re-download or verify the file."
              : "Could not load this video stream. Please retry or select another source."
          );
        });
      }

      progressSaveTimer = setInterval(persistCurrentProgress, 5_000);
    } catch (err) {
      if (abortSignal.aborted || loadToken !== activeLoadToken) return;
      await tryAutomaticFailover(err?.message || "Failed to initialize playback engine.");
    }
  }

  return {
    open,
    close: closePlayer,
    isOpen: () => Boolean(activeSession),
    getActiveSession: () => activeSession,
  };
}
