import { el, clearChildren, formatDuration, svgIcon } from "../utils/dom.js";

function isTypingElement(target) {
  if (!target) return false;
  const tag = String(target.tagName || "").toUpperCase();
  return tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || target.isContentEditable;
}

export function createDesktopPlayer(mountEl, { onRecordProgress, onClose }) {
  let activeSession = null;
  let videoEl = null;
  let hlsInstance = null;
  let shakaInstance = null;
  let hideControlsTimer = null;
  let progressSaveTimer = null;
  let isCinemaMode = false;
  let currentVolume = 0.9;
  let isMuted = false;

  async function destroyEngines() {
    if (progressSaveTimer) {
      clearInterval(progressSaveTimer);
      progressSaveTimer = null;
    }
    if (hideControlsTimer) {
      clearTimeout(hideControlsTimer);
      hideControlsTimer = null;
    }
    if (hlsInstance) {
      try {
        hlsInstance.destroy();
      } catch {
        // ignore
      }
      hlsInstance = null;
    }
    if (shakaInstance) {
      try {
        await shakaInstance.destroy();
      } catch {
        // ignore
      }
      shakaInstance = null;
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

  function persistCurrentProgress() {
    if (!activeSession || !videoEl) return;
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

  async function closePlayer() {
    persistCurrentProgress();
    if (document.fullscreenElement) {
      await document.exitFullscreen().catch(() => {});
    }
    await destroyEngines();
    activeSession = null;
    isCinemaMode = false;
    mountEl.classList.add("hidden");
    mountEl.classList.remove("cinema-mode");
    clearChildren(mountEl);
    onClose();
  }

  function handleKeyDown(e) {
    if (!activeSession || mountEl.classList.contains("hidden")) return;
    // Never hijack shortcuts while typing in any input/select/textarea
    if (isTypingElement(e.target)) return;

    if (e.code === "Space") {
      e.preventDefault();
      if (videoEl) {
        if (videoEl.paused) videoEl.play().catch(() => {});
        else videoEl.pause();
      }
    } else if (e.key === "ArrowRight") {
      e.preventDefault();
      if (videoEl && !activeSession.isLive) {
        videoEl.currentTime = Math.min(videoEl.duration || Infinity, (videoEl.currentTime || 0) + 10);
      }
    } else if (e.key === "ArrowLeft") {
      e.preventDefault();
      if (videoEl && !activeSession.isLive) {
        videoEl.currentTime = Math.max(0, (videoEl.currentTime || 0) - 10);
      }
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      if (videoEl) {
        isMuted = false;
        currentVolume = Math.min(1, Number((currentVolume + 0.1).toFixed(2)));
        videoEl.muted = false;
        videoEl.volume = currentVolume;
      }
    } else if (e.key === "ArrowDown") {
      e.preventDefault();
      if (videoEl) {
        currentVolume = Math.max(0, Number((currentVolume - 0.1).toFixed(2)));
        videoEl.volume = currentVolume;
        isMuted = currentVolume === 0;
        videoEl.muted = isMuted;
      }
    } else if (e.key === "f" || e.key === "F") {
      e.preventDefault();
      toggleFullscreen();
    } else if (e.key === "Escape") {
      e.preventDefault();
      if (document.fullscreenElement) {
        document.exitFullscreen().catch(() => {});
      } else {
        closePlayer();
      }
    }
  }

  window.addEventListener("keydown", handleKeyDown);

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

  async function open({ item, episode = null, resumeAtSec = 0, isLive = false }) {
    await destroyEngines();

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
        label: isLive ? `${item.name || item.title} (LIVE)` : item.language || "Default Stream",
        streamUrl: item.streamUrl,
        clearKeys: item.clearKeys || null,
      });
    }

    const activeSource = sources[0];
    if (!activeSource || !activeSource.streamUrl) {
      throw new Error("No playable stream URL is available for this title right now.");
    }

    activeSession = {
      item,
      episode,
      isLive: Boolean(isLive || item.isLive),
      sources,
      selectedSourceIndex: 0,
      streamUrl: activeSource.streamUrl,
      clearKeys: activeSource.clearKeys || item.clearKeys || null,
      resumeAtSec: item.isAdult ? 0 : Math.max(0, Number(resumeAtSec || 0)),
    };

    mountEl.classList.remove("hidden");
    renderAndLoadStream();
  }

  async function renderAndLoadStream() {
    clearChildren(mountEl);
    const session = activeSession;
    if (!session) return;

    const stage = el("div", { className: "player-stage" });
    videoEl = el("video", {
      className: "player-video",
      autoplay: true,
      playsinline: true,
    });
    videoEl.volume = currentVolume;
    videoEl.muted = isMuted;

    const statusOverlay = el("div", { className: "player-status-overlay" }, [
      el("div", { className: "spinner" }),
      el("div", { text: `Loading ${session.item.title || session.item.name}...` }),
    ]);

    const playPauseBtn = el("button", {
      type: "button",
      className: "player-ctl-btn",
      text: "Pause",
      onClick: () => {
        if (videoEl.paused) videoEl.play().catch(() => {});
        else videoEl.pause();
      },
    });

    const seekSlider = el("input", {
      type: "range",
      className: "player-slider",
      min: "0",
      max: "100",
      value: "0",
      disabled: session.isLive,
      "aria-label": "Seek video",
    });

    const timeLabel = el("span", {
      style: "font-size:12px;color:#d6deee;min-width:105px;text-align:right;font-variant-numeric:tabular-nums;",
      text: session.isLive ? "LIVE" : "0:00 / 0:00",
    });

    const muteBtn = el("button", {
      type: "button",
      className: "player-ctl-btn",
      text: isMuted ? "Unmute" : "Mute",
      onClick: () => {
        isMuted = !isMuted;
        videoEl.muted = isMuted;
        muteBtn.textContent = isMuted ? "Unmute" : "Mute";
      },
    });

    const volumeSlider = el("input", {
      type: "range",
      className: "player-slider",
      style: "max-width:96px;",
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
        muteBtn.textContent = isMuted ? "Unmute" : "Mute";
      },
    });

    const qualitySelect = el("select", { className: "player-select", "aria-label": "Video Quality" }, [
      el("option", { value: "-1", text: "Quality: Auto" }),
    ]);

    const subtitleSelect = el("select", { className: "player-select", "aria-label": "Subtitles" }, [
      el("option", { value: "-1", text: "Subtitles: Off" }),
    ]);

    const audioSelect = el(
      "select",
      {
        className: "player-select",
        "aria-label": "Audio / Language",
        onChange: async (e) => {
          const idx = Number(e.target.value);
          if (session.sources[idx]) {
            session.selectedSourceIndex = idx;
            session.streamUrl = session.sources[idx].streamUrl;
            session.clearKeys = session.sources[idx].clearKeys || session.item.clearKeys || null;
            session.resumeAtSec = Math.floor(videoEl.currentTime || 0);
            await destroyEngines();
            renderAndLoadStream();
          }
        },
      },
      session.sources.map((src, idx) =>
        el("option", {
          value: String(idx),
          selected: idx === session.selectedSourceIndex,
          text: `Audio: ${src.label || src.language || `Source ${idx + 1}`}`,
        })
      )
    );

    const cinemaBtn = el("button", {
      type: "button",
      className: "player-ctl-btn",
      text: isCinemaMode ? "Standard View" : "Cinema Mode",
      onClick: () => {
        isCinemaMode = !isCinemaMode;
        mountEl.classList.toggle("cinema-mode", isCinemaMode);
        cinemaBtn.textContent = isCinemaMode ? "Standard View" : "Cinema Mode";
      },
    });

    const fullscreenBtn = el("button", {
      type: "button",
      className: "player-ctl-btn",
      text: "Fullscreen",
      onClick: toggleFullscreen,
    });

    const topBar = el("div", { className: "player-top-bar" }, [
      el("div", {}, [
        el("div", {
          style: "font-size:17px;font-weight:800;",
          text: session.episode
            ? `${session.item.title} — ${session.episode.title}`
            : session.item.title || session.item.name,
        }),
        el("div", {
          style: "font-size:12px;color:var(--text-secondary);margin-top:2px;",
          text: session.isLive
            ? "Live Broadcast • Space: Play/Pause • F: Fullscreen • Esc: Exit"
            : `${session.item.isAdult ? "Midnight (Excluded from Continue Watching) • " : ""}Space: Play/Pause • ←/→: Seek 10s • ↑/↓: Volume • F: Fullscreen • Esc: Close`,
        }),
      ]),
      el(
        "button",
        {
          type: "button",
          className: "player-ctl-btn",
          onClick: closePlayer,
        },
        [svgIcon("close", 16), "Close"]
      ),
    ]);

    const controlsBar = el("div", { className: "player-controls-bar" }, [
      el("div", { className: "player-seek-row" }, [seekSlider, timeLabel]),
      el("div", { className: "player-btn-row" }, [
        el("div", { className: "player-btn-group" }, [
          playPauseBtn,
          !session.isLive
            ? el("button", {
                type: "button",
                className: "player-ctl-btn",
                text: "-10s",
                onClick: () => {
                  videoEl.currentTime = Math.max(0, (videoEl.currentTime || 0) - 10);
                },
              })
            : null,
          !session.isLive
            ? el("button", {
                type: "button",
                className: "player-ctl-btn",
                text: "+10s",
                onClick: () => {
                  videoEl.currentTime = Math.min(
                    videoEl.duration || Infinity,
                    (videoEl.currentTime || 0) + 10
                  );
                },
              })
            : null,
          muteBtn,
          volumeSlider,
        ]),
        el("div", { className: "player-btn-group" }, [
          audioSelect,
          qualitySelect,
          subtitleSelect,
          cinemaBtn,
          fullscreenBtn,
        ]),
      ]),
    ]);

    stage.appendChild(videoEl);
    stage.appendChild(statusOverlay);
    stage.appendChild(topBar);
    stage.appendChild(controlsBar);
    mountEl.appendChild(stage);

    const resetControlsAutoHide = () => {
      stage.classList.remove("controls-hidden");
      clearTimeout(hideControlsTimer);
      hideControlsTimer = setTimeout(() => {
        if (videoEl && !videoEl.paused) {
          stage.classList.add("controls-hidden");
        }
      }, 3200);
    };
    stage.addEventListener("mousemove", resetControlsAutoHide);
    videoEl.addEventListener("click", () => {
      if (videoEl.paused) videoEl.play().catch(() => {});
      else videoEl.pause();
    });
    videoEl.addEventListener("dblclick", toggleFullscreen);

    videoEl.addEventListener("play", () => {
      playPauseBtn.textContent = "Pause";
      statusOverlay.classList.add("hidden");
      resetControlsAutoHide();
    });
    videoEl.addEventListener("pause", () => {
      playPauseBtn.textContent = "Play";
      stage.classList.remove("controls-hidden");
      persistCurrentProgress();
    });
    videoEl.addEventListener("waiting", () => {
      statusOverlay.classList.remove("hidden");
    });
    videoEl.addEventListener("playing", () => {
      statusOverlay.classList.add("hidden");
    });
    videoEl.addEventListener("timeupdate", () => {
      if (!session.isLive && videoEl.duration && Number.isFinite(videoEl.duration)) {
        seekSlider.max = String(Math.floor(videoEl.duration));
        seekSlider.value = String(Math.floor(videoEl.currentTime));
        timeLabel.textContent = `${formatDuration(videoEl.currentTime)} / ${formatDuration(
          videoEl.duration
        )}`;
      }
    });
    seekSlider.addEventListener("input", () => {
      if (!session.isLive && videoEl) {
        videoEl.currentTime = Number(seekSlider.value);
      }
    });

    const showPlayerError = (msg) => {
      clearChildren(statusOverlay);
      statusOverlay.classList.remove("hidden");
      statusOverlay.appendChild(
        el("div", { style: "font-size:17px;font-weight:800;color:#fca5a5;", text: "Playback Error" })
      );
      statusOverlay.appendChild(
        el("div", { style: "max-width:460px;color:var(--text-secondary);font-size:13.5px;", text: msg })
      );
      statusOverlay.appendChild(
        el("div", { style: "display:flex;gap:10px;margin-top:8px;" }, [
          el("button", {
            type: "button",
            className: "btn btn-primary btn-sm",
            text: "Retry Playback",
            onClick: async () => {
              await destroyEngines();
              renderAndLoadStream();
            },
          }),
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Close Player",
            onClick: closePlayer,
          }),
        ])
      );
    };

    const url = session.streamUrl;
    const isDash = /\.mpd(\?|$)/i.test(url) || session.item?.streamFormat === "dash";
    const isHls = /\.m3u8(\?|$)/i.test(url) || session.item?.streamFormat === "hls";

    try {
      if (isDash && window.shaka) {
        window.shaka.polyfill.installAll();
        shakaInstance = new window.shaka.Player();
        await shakaInstance.attach(videoEl);
        if (session.clearKeys && Object.keys(session.clearKeys).length > 0) {
          shakaInstance.configure({
            drm: {
              clearKeys: session.clearKeys,
            },
          });
        }
        shakaInstance.addEventListener("error", (ev) => {
          showPlayerError(`DASH stream error: ${ev?.detail?.message || ev?.detail?.code || "Unable to play stream"}`);
        });
        await shakaInstance.load(url);
        const tracks = shakaInstance.getVariantTracks?.() || [];
        const uniqueHeights = Array.from(new Set(tracks.map((t) => t.height).filter(Boolean))).sort(
          (a, b) => b - a
        );
        for (const h of uniqueHeights) {
          qualitySelect.appendChild(el("option", { value: String(h), text: `${h}p` }));
        }
        qualitySelect.onchange = () => {
          const val = Number(qualitySelect.value);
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
      } else if (isHls && window.Hls && window.Hls.isSupported()) {
        hlsInstance = new window.Hls({
          enableWorker: true,
          lowLatencyMode: session.isLive,
        });
        hlsInstance.loadSource(url);
        hlsInstance.attachMedia(videoEl);
        hlsInstance.on(window.Hls.Events.MANIFEST_PARSED, (_e, data) => {
          for (let i = 0; i < (data.levels || []).length; i += 1) {
            const lv = data.levels[i];
            qualitySelect.appendChild(
              el("option", { value: String(i), text: lv.height ? `${lv.height}p` : `Level ${i + 1}` })
            );
          }
          qualitySelect.onchange = () => {
            hlsInstance.currentLevel = Number(qualitySelect.value);
          };
          if (session.resumeAtSec > 5 && !session.isLive) {
            videoEl.currentTime = session.resumeAtSec;
          }
          videoEl.play().catch(() => {});
        });
        hlsInstance.on(window.Hls.Events.SUBTITLE_TRACKS_UPDATED, () => {
          clearChildren(subtitleSelect);
          subtitleSelect.appendChild(el("option", { value: "-1", text: "Subtitles: Off" }));
          (hlsInstance.subtitleTracks || []).forEach((tr, idx) => {
            subtitleSelect.appendChild(
              el("option", { value: String(idx), text: tr.name || tr.lang || `Track ${idx + 1}` })
            );
          });
          subtitleSelect.onchange = () => {
            hlsInstance.subtitleTrack = Number(subtitleSelect.value);
          };
        });
        hlsInstance.on(window.Hls.Events.ERROR, (_e, data) => {
          if (data?.fatal) {
            showPlayerError(`HLS playback failed (${data.details || "network error"}).`);
          }
        });
      } else {
        videoEl.src = url;
        videoEl.addEventListener(
          "loadedmetadata",
          () => {
            if (session.resumeAtSec > 5 && !session.isLive) {
              videoEl.currentTime = session.resumeAtSec;
            }
            videoEl.play().catch(() => {});
          },
          { once: true }
        );
        videoEl.addEventListener("error", () => {
          showPlayerError("Could not load this video stream. Please retry or select another source.");
        });
      }

      if (!session.isLive) {
        progressSaveTimer = setInterval(persistCurrentProgress, 10_000);
      }
    } catch (err) {
      showPlayerError(err?.message || "Failed to initialize playback engine.");
    }
  }

  return {
    open,
    close: closePlayer,
    isOpen: () => Boolean(activeSession),
  };
}
