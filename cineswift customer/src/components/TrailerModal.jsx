import React, { useState, useEffect, useRef, useCallback } from 'react';
import {
  Film,
  X,
  Ticket,
  Loader2,
  Play,
  Pause,
  Volume2,
  VolumeX,
  Maximize,
  Minimize,
} from 'lucide-react';
import { DEFAULT_TRAILER_FALLBACK_URL } from '../constants/cities';

function formatMediaTime(seconds) {
  const safe = Math.max(0, Math.floor(Number(seconds) || 0));
  const mins = String(Math.floor(safe / 60)).padStart(2, '0');
  const secs = String(safe % 60).padStart(2, '0');
  return `${mins}:${secs}`;
}

/**
 * Chromeless CineSwift Custom Cinema Video Player Modal
 * Crops out third-party video branding/recommendations while driving playback via YouTube Player API
 * with automatic HTML5 MP4 fallback if an embed is unavailable.
 */
export default function TrailerModal({
  movie,
  selectedCity = 'Gwalior',
  onClose,
  onBookTickets,
}) {
  const [isVideoLoaded, setIsVideoLoaded] = useState(false);
  const [isPlaying, setIsPlaying] = useState(true);
  const [isMuted, setIsMuted] = useState(false);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(145);
  const [useFallbackMp4, setUseFallbackMp4] = useState(false);

  const viewportRef = useRef(null);
  const iframeRef = useRef(null);
  const videoRef = useRef(null);
  const playerIdRef = useRef(`cineswift-yt-${Math.random().toString(36).slice(2, 8)}`);

  // Reset player state when switching movies
  useEffect(() => {
    setIsVideoLoaded(false);
    setIsPlaying(true);
    setIsMuted(false);
    setCurrentTime(0);
    setDuration(145);
    setUseFallbackMp4(false);
  }, [movie?.id, movie?.trailerId]);

  // Helper: post command to YouTube IFrame Player API
  const postYTCommand = useCallback((func, args = []) => {
    const win = iframeRef.current?.contentWindow;
    if (!win) return;
    try {
      win.postMessage(
        JSON.stringify({
          event: 'command',
          func,
          args,
        }),
        '*'
      );
    } catch {
      // Ignore cross-origin postMessage noise before frame mounts
    }
  }, []);

  const handleIframeLoad = useCallback(() => {
    setIsVideoLoaded(true);
    const win = iframeRef.current?.contentWindow;
    if (!win) return;
    try {
      win.postMessage(
        JSON.stringify({
          event: 'listening',
          id: playerIdRef.current,
          channel: 'widget',
        }),
        '*'
      );
    } catch {
      // Ignore if postMessage unavailable
    }
  }, []);

  // Listen for YouTube Player API messages (state changes, timestamps, errors)
  useEffect(() => {
    if (!movie || useFallbackMp4) return undefined;

    const handleYTMessage = (event) => {
      if (
        typeof event.origin === 'string' &&
        !event.origin.includes('youtube.com') &&
        !event.origin.includes('youtube-nocookie.com')
      ) {
        return;
      }

      let payload = event.data;
      if (typeof payload === 'string') {
        try {
          payload = JSON.parse(payload);
        } catch {
          return;
        }
      }
      if (!payload || typeof payload !== 'object') return;

      if (payload.event === 'onReady') {
        setIsVideoLoaded(true);
      } else if (payload.event === 'onStateChange') {
        const stateCode = Number(payload.info);
        if (stateCode === 1 || stateCode === 3) {
          setIsPlaying(true);
          setIsVideoLoaded(true);
        } else if (stateCode === 2 || stateCode === 0) {
          setIsPlaying(false);
        }
      } else if (payload.event === 'infoDelivery' && payload.info) {
        const info = payload.info;
        if (typeof info.currentTime === 'number' && !Number.isNaN(info.currentTime)) {
          setCurrentTime(info.currentTime);
        }
        if (typeof info.duration === 'number' && info.duration > 0) {
          setDuration(info.duration);
        }
        if (typeof info.muted === 'boolean') {
          setIsMuted(info.muted);
        }
        if (typeof info.playerState === 'number') {
          if (info.playerState === 1 || info.playerState === 3) {
            setIsPlaying(true);
          } else if (info.playerState === 2 || info.playerState === 0) {
            setIsPlaying(false);
          }
        }
      } else if (payload.event === 'onError') {
        setUseFallbackMp4(true);
        setIsVideoLoaded(true);
      }
    };

    window.addEventListener('message', handleYTMessage);
    return () => window.removeEventListener('message', handleYTMessage);
  }, [movie, useFallbackMp4]);

  // Smooth elapsed progress ticker while playing (resynced whenever Player API emits infoDelivery)
  useEffect(() => {
    if (!movie || !isVideoLoaded || !isPlaying || useFallbackMp4) return undefined;
    const ticker = setInterval(() => {
      setCurrentTime((prev) => (prev + 1 <= duration ? prev + 1 : 0));
    }, 1000);
    return () => clearInterval(ticker);
  }, [movie, isVideoLoaded, isPlaying, useFallbackMp4, duration]);

  // Track Fullscreen API state
  useEffect(() => {
    const syncFullscreen = () => {
      setIsFullscreen(Boolean(document.fullscreenElement));
    };
    document.addEventListener('fullscreenchange', syncFullscreen);
    return () => document.removeEventListener('fullscreenchange', syncFullscreen);
  }, []);

  const togglePlayPause = useCallback(() => {
    if (useFallbackMp4 && videoRef.current) {
      if (videoRef.current.paused) {
        videoRef.current.play().catch(() => {});
        setIsPlaying(true);
      } else {
        videoRef.current.pause();
        setIsPlaying(false);
      }
      return;
    }

    setIsPlaying((prev) => {
      const next = !prev;
      postYTCommand(next ? 'playVideo' : 'pauseVideo');
      return next;
    });
  }, [useFallbackMp4, postYTCommand]);

  const toggleMute = useCallback(
    (e) => {
      if (e) e.stopPropagation();
      if (useFallbackMp4 && videoRef.current) {
        const nextMuted = !isMuted;
        videoRef.current.muted = nextMuted;
        setIsMuted(nextMuted);
        return;
      }

      setIsMuted((prev) => {
        const next = !prev;
        postYTCommand(next ? 'mute' : 'unMute');
        return next;
      });
    },
    [isMuted, useFallbackMp4, postYTCommand]
  );

  const handleSeekChange = (e) => {
    e.stopPropagation();
    const targetSec = Number(e.target.value);
    setCurrentTime(targetSec);
    if (useFallbackMp4 && videoRef.current) {
      videoRef.current.currentTime = targetSec;
    } else {
      postYTCommand('seekTo', [targetSec, true]);
    }
  };

  const toggleFullscreen = useCallback((e) => {
    if (e) e.stopPropagation();
    const container = viewportRef.current;
    if (!container) return;

    if (document.fullscreenElement) {
      document.exitFullscreen?.().catch(() => {});
    } else {
      container.requestFullscreen?.().catch(() => {});
    }
  }, []);

  // Keyboard shortcuts: Escape closes modal, Space toggles Play/Pause
  useEffect(() => {
    if (!movie) return undefined;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && !document.fullscreenElement) {
        onClose();
      } else if (e.code === 'Space' && e.target.tagName !== 'INPUT' && e.target.tagName !== 'BUTTON') {
        e.preventDefault();
        togglePlayPause();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [movie, onClose, togglePlayPause]);

  if (!movie) return null;

  const backdropSrc = movie.heroImage || movie.posterImage;
  const fallbackStreamUrl =
    movie.trailerFallbackUrl || DEFAULT_TRAILER_FALLBACK_URL;
  const originUrl =
    typeof window !== 'undefined' && window.location?.origin
      ? window.location.origin
      : 'http://localhost';
  const youtubeEmbedUrl = `https://www.youtube.com/embed/${movie.trailerId}?autoplay=1&enablejsapi=1&controls=0&modestbranding=1&rel=0&iv_load_policy=3&playsinline=1&disablekb=1&fs=0&origin=${encodeURIComponent(originUrl)}`;
  const progressPct =
    duration > 0 ? Math.min(100, Math.max(0, (currentTime / duration) * 100)) : 0;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/85 backdrop-blur-md"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={`${movie.title} Official Trailer`}
    >
      <div
        className="relative w-full max-w-4xl rounded-3xl bg-[#0F1420] border border-white/15 shadow-2xl overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Modal Header */}
        <div className="flex items-center justify-between px-5 py-4 border-b border-white/10 bg-[#0F1420]">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-9 h-9 rounded-xl bg-rose-500/15 text-rose-400 flex items-center justify-center shrink-0">
              <Film className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <h3 className="text-sm sm:text-base font-bold text-white truncate">
                {movie.title} — Official Trailer
              </h3>
              <p className="text-xs text-slate-400 truncate">
                {movie.certification} • {movie.formats.join(', ')}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close trailer"
            className="p-2 rounded-full text-slate-400 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Strict 16:9 Chromeless Cinema Viewport */}
        <div className="p-2.5 sm:p-3 bg-[#07090E]">
          <div
            ref={viewportRef}
            data-trailer-viewport="true"
            className="relative w-full aspect-video overflow-hidden rounded-2xl bg-black select-none group"
          >
            {/* Initial 4K Stream Loader Backdrop */}
            {!isVideoLoaded && (
              <div
                className="absolute inset-0 z-10 flex flex-col items-center justify-center gap-3"
                aria-live="polite"
              >
                <img
                  src={backdropSrc}
                  alt=""
                  className="absolute inset-0 w-full h-full object-cover opacity-40 blur-sm scale-105"
                />
                <div className="absolute inset-0 bg-black/50" />
                <div className="relative z-10 flex flex-col items-center gap-3 px-4 text-center">
                  <div className="w-12 h-12 rounded-full bg-rose-500/20 border border-rose-500/40 flex items-center justify-center">
                    <Loader2 className="w-6 h-6 text-rose-500 animate-spin" />
                  </div>
                  <span className="text-xs sm:text-sm font-semibold text-white tracking-wide">
                    Loading CineSwift Cinema Stream in 4K...
                  </span>
                </div>
              </div>
            )}

            {/* Masked Video Layer: Scales iframe to crop YouTube chrome/title/logo outside overflow-hidden bounds */}
            {!useFallbackMp4 ? (
              <div
                data-yt-mask="true"
                className={`w-full h-full scale-[1.28] pointer-events-none transition-opacity duration-500 ${
                  isVideoLoaded ? 'opacity-100' : 'opacity-0'
                }`}
              >
                <iframe
                  ref={iframeRef}
                  key={movie.trailerId}
                  src={youtubeEmbedUrl}
                  title={`${movie.title} Official Trailer`}
                  onLoad={handleIframeLoad}
                  className="w-full h-full border-0 pointer-events-none"
                  allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                />
              </div>
            ) : (
              <video
                ref={videoRef}
                key={fallbackStreamUrl}
                src={fallbackStreamUrl}
                poster={backdropSrc}
                autoPlay
                playsInline
                muted={isMuted}
                onLoadedMetadata={(e) => {
                  setIsVideoLoaded(true);
                  if (e.currentTarget.duration) {
                    setDuration(e.currentTarget.duration);
                  }
                }}
                onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
                onPlay={() => setIsPlaying(true)}
                onPause={() => setIsPlaying(false)}
                className="w-full h-full object-cover pointer-events-none"
              />
            )}

            {/* Top Blackout Mask Strip: Masks YouTube title & watch-later chrome strip */}
            <div className="pointer-events-none absolute inset-x-0 top-0 h-12 bg-gradient-to-b from-black via-black/80 to-transparent z-10" />

            {/* Clickable Surface Overlay for Play/Pause Toggle */}
            <div
              onClick={togglePlayPause}
              role="button"
              tabIndex={0}
              aria-label={isPlaying ? 'Pause trailer playback' : 'Resume trailer playback'}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  togglePlayPause();
                }
              }}
              className="absolute inset-0 z-20 cursor-pointer"
            />

            {/* CineSwift Blurred Glass Pause Overlay (Completely Masks Third-Party Pause Shelves) */}
            {!isPlaying && (
              <div
                onClick={togglePlayPause}
                className="absolute inset-0 z-30 bg-black/65 backdrop-blur-md flex flex-col items-center justify-center gap-4 p-6 text-center cursor-pointer transition-opacity"
              >
                <div className="w-16 h-16 sm:w-20 sm:h-20 rounded-full bg-gradient-to-br from-rose-500 to-indigo-600 text-white shadow-2xl shadow-rose-500/40 flex items-center justify-center hover:scale-105 transition-transform">
                  <Play className="w-8 h-8 fill-white ml-1" />
                </div>
                <div className="space-y-1 max-w-md">
                  <div className="text-[11px] font-bold uppercase tracking-widest text-rose-400">
                    Paused • CineSwift Cinema Player
                  </div>
                  <h4 className="text-lg sm:text-2xl font-extrabold text-white">
                    {movie.title}
                  </h4>
                  <p className="text-xs text-slate-300 line-clamp-1">
                    Click anywhere to resume trailer playback
                  </p>
                </div>
              </div>
            )}

            {/* Custom CineSwift Cinema Controls Bar */}
            <div
              onClick={(e) => e.stopPropagation()}
              className="absolute inset-x-0 bottom-0 z-40 bg-gradient-to-t from-black/95 via-black/75 to-transparent px-4 pt-8 pb-3 space-y-2"
            >
              {/* Seek / Progress Track */}
              <div className="relative flex items-center group/seek">
                <div className="w-full h-1.5 rounded-full bg-white/20 overflow-hidden">
                  <div
                    className="h-full bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-500 rounded-full transition-all duration-200"
                    style={{ width: `${progressPct}%` }}
                  />
                </div>
                <input
                  type="range"
                  min={0}
                  max={Math.max(1, Math.floor(duration))}
                  value={Math.min(Math.floor(currentTime), Math.floor(duration))}
                  onChange={handleSeekChange}
                  aria-label="Seek trailer timeline"
                  className="absolute inset-0 w-full h-4 -top-1 opacity-0 cursor-pointer"
                />
              </div>

              {/* Control Buttons Row */}
              <div className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-2 sm:gap-3">
                  <button
                    type="button"
                    onClick={togglePlayPause}
                    aria-label={isPlaying ? 'Pause trailer' : 'Play trailer'}
                    className="w-8 h-8 rounded-lg bg-white/10 hover:bg-rose-500 text-white flex items-center justify-center transition-colors cursor-pointer"
                  >
                    {isPlaying ? (
                      <Pause className="w-4 h-4 fill-white" />
                    ) : (
                      <Play className="w-4 h-4 fill-white ml-0.5" />
                    )}
                  </button>

                  <button
                    type="button"
                    onClick={toggleMute}
                    aria-label={isMuted ? 'Unmute trailer' : 'Mute trailer'}
                    className="w-8 h-8 rounded-lg bg-white/10 hover:bg-white/20 text-white flex items-center justify-center transition-colors cursor-pointer"
                  >
                    {isMuted ? (
                      <VolumeX className="w-4 h-4 text-rose-400" />
                    ) : (
                      <Volume2 className="w-4 h-4 text-slate-100" />
                    )}
                  </button>

                  <span className="text-[11px] sm:text-xs font-semibold tabular-nums text-slate-300">
                    {formatMediaTime(currentTime)} / {formatMediaTime(duration)}
                  </span>
                </div>

                <div className="flex items-center gap-2 sm:gap-3">
                  <span className="inline-flex items-center px-2 sm:px-2.5 py-1 rounded-md bg-white/10 border border-white/15 text-[9px] sm:text-[10px] font-extrabold tracking-wider text-amber-300 uppercase shrink-0">
                    4K UHD • DOLBY ATMOS
                  </span>

                  <button
                    type="button"
                    onClick={toggleFullscreen}
                    aria-label={
                      isFullscreen ? 'Exit fullscreen' : 'Enter fullscreen'
                    }
                    className="w-8 h-8 rounded-lg bg-white/10 hover:bg-white/20 text-white flex items-center justify-center transition-colors cursor-pointer"
                  >
                    {isFullscreen ? (
                      <Minimize className="w-4 h-4" />
                    ) : (
                      <Maximize className="w-4 h-4" />
                    )}
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Modal Footer */}
        <div className="flex flex-wrap items-center justify-between gap-3 px-5 py-3.5 bg-[#121826] border-t border-white/10">
          <span className="text-xs text-slate-300">
            Available in {selectedCity} • {movie.languages.join(' • ')}
          </span>
          {!movie.isUpcoming && (
            <button
              type="button"
              onClick={() => {
                onClose();
                if (onBookTickets) onBookTickets(movie);
              }}
              className="px-4 py-2 rounded-xl text-xs font-bold text-white bg-gradient-to-r from-rose-500 to-indigo-600 hover:opacity-95 transition-opacity flex items-center gap-1.5 cursor-pointer"
            >
              <Ticket className="w-3.5 h-3.5 -rotate-12" />
              <span>Book Tickets Now</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
