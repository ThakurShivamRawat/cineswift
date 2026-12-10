import React, { useState, useEffect, useMemo } from 'react';
import {
  ArrowLeft,
  Clock,
  Calendar,
  Ticket,
  Play,
  Share2,
  ShieldAlert,
  Users,
  X,
  Sparkles,
} from 'lucide-react';
import { catalogueApi } from '../services/api';

const AVATAR_GRADIENTS = [
  'from-rose-500 to-pink-600',
  'from-indigo-500 to-violet-600',
  'from-amber-500 to-orange-600',
  'from-emerald-500 to-teal-600',
];

function getInitials(name) {
  const parts = String(name || 'CS')
    .replace(/&/g, ' ')
    .trim()
    .split(/\s+/)
    .filter(Boolean);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

/**
 * Full Consumer Movie Details Experience (BookMyShow-Style)
 * Handles Showcase Header, Age Advisory, Cast & Crew,
 * Select Language & Format Dialog, Share action, and Recommendations.
 */
export default function MovieDetails({
  movie,
  allMovies = [],
  selectedCity = 'Gwalior',
  currentUser = null,
  onBack,
  onSwitchMovie,
  onWatchTrailer,
  onSelectLanguageFormat,
  onShareToast,
}) {
  const [isFormatModalOpen, setIsFormatModalOpen] = useState(false);
  const [preferredLanguage, setPreferredLanguage] = useState(null);

  // Reset format modal cleanly whenever switching to a different movie
  useEffect(() => {
    setIsFormatModalOpen(false);
    setPreferredLanguage(null);
  }, [movie?.id]);

  // Live PostgreSQL records for active releases & linked active projections
  const [liveLanguages, setLiveLanguages] = useState(movie?.languages || []);
  const [liveFormats, setLiveFormats] = useState(movie?.formats || []);
  const [liveDuration, setLiveDuration] = useState(movie?.duration || '');
  const [liveCert, setLiveCert] = useState(movie?.certification || 'UA');

  useEffect(() => {
    setLiveLanguages(movie?.languages || []);
    setLiveFormats(movie?.formats || []);
    setLiveDuration(movie?.duration || '');
    setLiveCert(movie?.certification || 'UA');

    const movieId = movie?.movieId || movie?.id;
    if (!movieId) return;

    Promise.allSettled([
      catalogueApi.getMovieReleases(movieId),
      catalogueApi.getMovieProjections(movieId),
    ]).then(([relRes, projRes]) => {
      if (relRes.status === 'fulfilled' && Array.isArray(relRes.value)) {
        const activeRels = relRes.value.filter(
          (r) => (r.releaseStatus || r.status || 'ACTIVE') === 'ACTIVE'
        );
        const langs = Array.from(
          new Set(
            activeRels
              .map((r) => r.language?.languageName || r.languageName)
              .filter(Boolean)
          )
        );
        setLiveLanguages(langs);
        if (activeRels.length > 0) {
          const prim = activeRels[0];
          const c =
            prim.certificate?.certificateDescription ||
            prim.certificate?.certificateSymbol ||
            prim.certificateSymbol;
          if (c) setLiveCert(c);
          if (prim.movieDuration) {
            const h = Math.floor(prim.movieDuration / 60);
            const m = prim.movieDuration % 60;
            setLiveDuration(h > 0 ? `${h}h ${m}m` : `${m}m`);
          }
        }
      }
      if (projRes.status === 'fulfilled' && Array.isArray(projRes.value)) {
        const activeProjs = projRes.value.filter(
          (p) => (p.projectionStatus || p.status || 'ACTIVE') === 'ACTIVE'
        );
        const projs = Array.from(
          new Set(
            activeProjs
              .map((p) => p.projectionName || p.formatName || p.name)
              .filter(Boolean)
          )
        );
        setLiveFormats(projs);
      }
    });
  }, [movie?.id, movie?.movieId]);

  const effectiveMovie = useMemo(
    () => ({
      ...movie,
      languages: liveLanguages,
      formats: liveFormats,
      duration: liveDuration || movie?.duration || '',
      certification: liveCert || movie?.certification || 'UA',
    }),
    [movie, liveLanguages, liveFormats, liveDuration, liveCert]
  );

  // Close sub-modals on Escape
  useEffect(() => {
    if (!isFormatModalOpen) return;
    const handleEsc = (e) => {
      if (e.key === 'Escape') {
        setIsFormatModalOpen(false);
      }
    };
    document.addEventListener('keydown', handleEsc);
    return () => document.removeEventListener('keydown', handleEsc);
  }, [isFormatModalOpen]);

  // Compute up to 4 "You Might Also Like" recommendations sharing genres or languages
  const recommendedMovies = useMemo(() => {
    if (!movie) return [];
    const candidates = allMovies.filter((m) => m.id !== movie.id && !m.isUpcoming);
    return [...candidates]
      .map((candidate) => {
        const sharedGenres = (candidate.genres || []).filter((g) =>
          (movie.genres || []).includes(g)
        ).length;
        const sharedLangs = (candidate.languages || []).filter((l) =>
          (movie.languages || []).includes(l)
        ).length;
        return {
          candidate,
          score: sharedGenres * 2 + sharedLangs,
        };
      })
      .sort((a, b) => b.score - a.score)
      .slice(0, 4)
      .map((entry) => entry.candidate);
  }, [allMovies, movie]);

  if (!movie) return null;

  const isAdultRated = movie.certification === 'A';
  const isUniversalRated = movie.certification === 'U';

  // Copy shareable movie link + confirm via Toast
  const handleShareMovie = async () => {
    const shareText = `${movie.title} (${movie.certification}) — Book tickets in ${selectedCity} on CineSwift: ${window.location.href}`;
    try {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        await navigator.clipboard.writeText(shareText);
      } else {
        const tempInput = document.createElement('textarea');
        tempInput.value = shareText;
        tempInput.style.position = 'fixed';
        tempInput.style.opacity = '0';
        document.body.appendChild(tempInput);
        tempInput.select();
        document.execCommand('copy');
        document.body.removeChild(tempInput);
      }
    } catch {
      // Fallback safely in restricted clipboard contexts
    }
    if (onShareToast) {
      onShareToast('Movie link copied to clipboard!', 'success');
    }
  };

  // Open BookMyShow-style Language & Format Picker Modal
  const handleBookTicketsClick = () => {
    setPreferredLanguage(null);
    setIsFormatModalOpen(true);
  };

  const handlePickLanguageFormat = (lang, fmt) => {
    setIsFormatModalOpen(false);
    if (onSelectLanguageFormat) {
      onSelectLanguageFormat({
        movie: effectiveMovie,
        selectedLanguage: lang,
        selectedFormat: fmt,
      });
    }
  };

  return (
    <div className="min-h-screen bg-[#0A0D14] text-slate-100">
      {/* Top Breadcrumb Bar */}
      <div className="bg-[#0F1420]/90 border-b border-white/10">
        <div className="w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 py-3.5 flex flex-wrap items-center justify-between gap-3">
          <button
            type="button"
            onClick={() => onBack && onBack()}
            className="inline-flex items-center gap-2 text-xs sm:text-sm font-bold text-slate-200 hover:text-rose-400 transition-colors cursor-pointer"
          >
            <ArrowLeft className="w-4 h-4" />
            <span>Back to Movies in {selectedCity}</span>
          </button>

          <div className="hidden sm:flex items-center gap-2 text-xs text-slate-400">
            <span>Movies</span>
            <span>/</span>
            <span>{movie.genres?.[0] || 'Featured'}</span>
            <span>/</span>
            <span className="text-slate-200 font-semibold truncate max-w-[240px]">
              {movie.title}
            </span>
          </div>
        </div>
      </div>

      {/* Widescreen Cinematic Showcase Header */}
      <section
        aria-label={`${movie.title} showcase`}
        className="relative overflow-hidden border-b border-white/10"
      >
        {/* Full-Width Dark Blurred Backdrop */}
        <img
          src={movie.heroImage || movie.posterImage}
          alt=""
          className="absolute inset-0 w-full h-full object-cover opacity-30 blur-sm scale-105 pointer-events-none"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-[#0A0D14] via-[#0A0D14]/80 to-[#0A0D14]/65" />
        <div className="absolute inset-0 bg-gradient-to-r from-[#0A0D14] via-[#0A0D14]/85 to-transparent" />

        <div className="relative z-10 w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 py-8 sm:py-12">
          <div className="flex flex-col md:flex-row gap-7 lg:gap-10 items-start">
            {/* Left Column: High-Res Poster + In Cinemas Footer + Trailer Trigger */}
            <div className="w-56 sm:w-64 md:w-72 shrink-0 mx-auto md:mx-0">
              <div className="group relative rounded-2xl overflow-hidden bg-[#161D2F] border border-white/15 shadow-2xl shadow-black/70">
                <div className="relative aspect-[2/3] overflow-hidden">
                  <img
                    src={movie.posterImage}
                    alt={movie.title}
                    className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                  />
                  <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-black/20" />

                  <button
                    type="button"
                    onClick={() => onWatchTrailer && onWatchTrailer(movie)}
                    className="absolute inset-0 flex items-center justify-center cursor-pointer"
                    aria-label={`Watch trailer for ${movie.title}`}
                  >
                    <span className="inline-flex items-center gap-2 px-4 py-2 rounded-full bg-black/75 hover:bg-rose-500 border border-white/25 text-white text-xs font-bold backdrop-blur-md shadow-xl transition-all group-hover:scale-105">
                      <Play className="w-3.5 h-3.5 fill-white" />
                      <span>Watch Trailer</span>
                    </span>
                  </button>
                </div>

                {/* Footer Strip */}
                <div className="px-3.5 py-2.5 bg-[#0A0D14] border-t border-white/10 text-center text-[11px] font-bold tracking-wide text-slate-200">
                  In Cinemas • {selectedCity}
                </div>
              </div>
            </div>

            {/* Right Column: Title, Rating Box, Languages, Formats & CTAs */}
            <div className="flex-1 min-w-0 space-y-5">
              <div className="space-y-3">
                <div className="flex flex-wrap items-center gap-2.5">
                  <span
                    className={`px-2.5 py-0.5 rounded-md text-xs font-extrabold border ${
                      isAdultRated
                        ? 'bg-red-600/90 border-red-400 text-white'
                        : 'bg-white/15 border-white/20 text-white'
                    }`}
                  >
                    {effectiveMovie.certification}
                  </span>

                  <span className="inline-flex items-center gap-1.5 text-xs sm:text-sm text-slate-300 font-medium">
                    <Clock className="w-3.5 h-3.5 text-rose-400" />
                    {effectiveMovie.duration}
                  </span>

                  {movie.releaseDate && (
                    <>
                      <span className="text-slate-500">•</span>
                      <span className="inline-flex items-center gap-1.5 text-xs sm:text-sm text-slate-300 font-medium">
                        <Calendar className="w-3.5 h-3.5 text-indigo-400" />
                        {movie.releaseDate}
                      </span>
                    </>
                  )}
                </div>

                <h1 className="text-2xl sm:text-4xl lg:text-5xl font-black text-white tracking-tight leading-tight">
                  {movie.title}
                </h1>

                <div className="flex flex-wrap items-center gap-2">
                  {(movie.genres || []).map((genre) => (
                    <span
                      key={genre}
                      className="px-3 py-1 rounded-full bg-white/10 border border-white/10 text-xs font-semibold text-slate-200"
                    >
                      {genre}
                    </span>
                  ))}
                </div>
              </div>

              {/* Formats & Languages Badges */}
              <div className="space-y-2.5">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-[11px] font-bold uppercase tracking-wider text-slate-400 mr-1">
                    Formats:
                  </span>
                  {(effectiveMovie.formats || []).length > 0 ? (
                    (effectiveMovie.formats || []).map((fmt) => (
                      <span
                        key={fmt}
                        className="px-2.5 py-1 rounded-lg bg-[#161D2F] border border-white/15 text-xs font-bold text-slate-100"
                      >
                        {fmt}
                      </span>
                    ))
                  ) : (
                    <span className="text-xs font-mono text-slate-400">Formats TBA</span>
                  )}
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-[11px] font-bold uppercase tracking-wider text-slate-400 mr-1">
                    Languages:
                  </span>
                  {(effectiveMovie.languages || []).length > 0 ? (
                    (effectiveMovie.languages || []).map((lang) => (
                      <button
                        key={lang}
                        type="button"
                        onClick={() => {
                          setPreferredLanguage(lang);
                          setIsFormatModalOpen(true);
                        }}
                        className="px-2.5 py-1 rounded-lg bg-white/10 hover:bg-rose-500/20 border border-white/10 hover:border-rose-500/40 text-xs font-semibold text-slate-200 hover:text-white transition-colors cursor-pointer"
                      >
                        {lang}
                      </button>
                    ))
                  ) : (
                    <span className="text-xs font-mono text-slate-400">Releases TBA</span>
                  )}
                </div>
              </div>

              {/* Action CTAs: Book Tickets + Watch Official Trailer + Share */}
              <div className="flex flex-wrap items-center gap-3 pt-1">
                <button
                  type="button"
                  onClick={handleBookTicketsClick}
                  className="px-7 py-3.5 rounded-xl font-bold text-sm sm:text-base text-white bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600 hover:opacity-95 shadow-xl shadow-rose-500/30 transition-all flex items-center gap-2 cursor-pointer"
                >
                  <Ticket className="w-4 h-4 -rotate-12" />
                  <span>Book Tickets</span>
                </button>

                <button
                  type="button"
                  onClick={() => onWatchTrailer && onWatchTrailer(movie)}
                  className="px-5 py-3.5 rounded-xl font-semibold text-sm text-white bg-white/10 hover:bg-white/20 backdrop-blur-md border border-white/15 transition-all flex items-center gap-2 cursor-pointer"
                >
                  <Play className="w-4 h-4 fill-white" />
                  <span>Watch Official Trailer</span>
                </button>

                <button
                  type="button"
                  onClick={handleShareMovie}
                  aria-label={`Share ${movie.title}`}
                  className="px-4 py-3.5 rounded-xl font-semibold text-sm text-slate-200 hover:text-white bg-[#161D2F] hover:bg-white/15 border border-white/15 transition-all flex items-center gap-2 cursor-pointer"
                >
                  <Share2 className="w-4 h-4 text-rose-400" />
                  <span>Share</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Main Details Content Body */}
      <div className="w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 py-10 space-y-12">
        {/* Age Certification & Family Advisory Banner */}
        <section aria-label="Age Certification Advisory">
          <div
            className={`rounded-2xl p-5 border flex flex-col sm:flex-row sm:items-center gap-4 ${
              isAdultRated
                ? 'bg-red-500/10 border-red-500/45'
                : isUniversalRated
                ? 'bg-emerald-500/10 border-emerald-500/30'
                : 'bg-indigo-500/10 border-indigo-500/30'
            }`}
          >
            <div className="flex items-center gap-3 shrink-0">
              <span
                className={`min-w-[3.25rem] h-12 px-2.5 rounded-xl font-black text-xs sm:text-sm whitespace-nowrap flex items-center justify-center shadow-lg ${
                  isAdultRated
                    ? 'bg-red-600 text-white shadow-red-600/30'
                    : isUniversalRated
                    ? 'bg-emerald-500 text-white shadow-emerald-500/20'
                    : 'bg-indigo-500 text-white shadow-indigo-500/20'
                }`}
              >
                {movie.certification}
              </span>
              <ShieldAlert
                className={`w-5 h-5 sm:hidden ${
                  isAdultRated
                    ? 'text-red-400'
                    : isUniversalRated
                    ? 'text-emerald-400'
                    : 'text-indigo-400'
                }`}
              />
            </div>

            <div className="space-y-1">
              <h2
                className={`text-sm sm:text-base font-extrabold flex items-center gap-2 ${
                  isAdultRated
                    ? 'text-red-300'
                    : isUniversalRated
                    ? 'text-emerald-300'
                    : 'text-indigo-200'
                }`}
              >
                <span>
                  {isAdultRated
                    ? '18+ Adults Only Certification Advisory'
                    : isUniversalRated
                    ? 'Family-Friendly Certification Advisory'
                    : `${movie.certification} Viewer Advisory`}
                </span>
              </h2>
              <p className="text-xs sm:text-sm text-slate-200 leading-relaxed">
                {movie.ageAdvisory}
              </p>
            </div>
          </div>
        </section>

        {/* Synopsis ("About the Movie") */}
        <section aria-label="About the Movie" className="space-y-3">
          <h2 className="text-xl sm:text-2xl font-extrabold text-white tracking-tight">
            About the Movie
          </h2>
          <p className="text-sm sm:text-base text-slate-300 leading-relaxed max-w-4xl">
            {movie.synopsis || movie.tagline}
          </p>
        </section>

        {/* Cast & Crew with Crisp Monogram Portraits */}
        {Array.isArray(movie.cast) && movie.cast.length > 0 && (
          <section aria-label="Cast and Crew" className="space-y-4">
            <div className="flex items-center gap-2.5">
              <Users className="w-5 h-5 text-rose-400" />
              <h2 className="text-xl sm:text-2xl font-extrabold text-white tracking-tight">
                Cast &amp; Crew
              </h2>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
              {movie.cast.map((member, idx) => (
                <div
                  key={`${member.name}-${idx}`}
                  className="p-4 rounded-2xl bg-[#0F1420] border border-white/10 flex items-center gap-3.5"
                >
                  <div
                    className={`w-12 h-12 rounded-full bg-gradient-to-br ${
                      AVATAR_GRADIENTS[idx % AVATAR_GRADIENTS.length]
                    } text-white font-black text-sm flex items-center justify-center shrink-0 shadow-md border border-white/20`}
                    aria-hidden="true"
                  >
                    {getInitials(member.name)}
                  </div>
                  <div className="min-w-0">
                    <div className="text-sm font-bold text-white truncate">
                      {member.name}
                    </div>
                    <div className="text-xs text-slate-400 truncate">
                      {member.character}
                    </div>
                    <div className="text-[10px] font-semibold uppercase tracking-wider text-rose-400 mt-0.5">
                      {member.role}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </section>
        )}

        {/* "You Might Also Like" Recommendations */}
        {recommendedMovies.length > 0 && (
          <section aria-label="You Might Also Like" className="space-y-5">
            <div className="flex items-center gap-2.5">
              <Sparkles className="w-5 h-5 text-rose-400" />
              <h2 className="text-xl sm:text-2xl font-extrabold text-white tracking-tight">
                You Might Also Like
              </h2>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 sm:gap-5">
              {recommendedMovies.map((rec) => (
                <button
                  key={rec.id}
                  type="button"
                  onClick={() => onSwitchMovie && onSwitchMovie(rec)}
                  className="group text-left rounded-2xl bg-[#0F1420] border border-white/10 hover:border-rose-500/45 overflow-hidden transition-all flex flex-col cursor-pointer"
                >
                  <div className="relative aspect-[2/3] w-full overflow-hidden bg-[#161D2F]">
                    <img
                      src={rec.posterImage}
                      alt={rec.title}
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                    />
                    <div className="absolute inset-0 bg-gradient-to-t from-[#0F1420] via-transparent to-black/25" />
                    <span className="absolute top-2.5 left-2.5 px-2 py-0.5 rounded bg-black/75 border border-white/15 text-[10px] font-bold text-white">
                      {rec.certification}
                    </span>
                  </div>
                  <div className="p-3.5 space-y-1">
                    <h3 className="text-xs sm:text-sm font-bold text-white group-hover:text-rose-400 transition-colors line-clamp-1">
                      {rec.title}
                    </h3>
                    <p className="text-[11px] text-slate-400 line-clamp-1">
                      {rec.genres.join(' / ')}
                    </p>
                  </div>
                </button>
              ))}
            </div>
          </section>
        )}
      </div>

      {/* BookMyShow-Style "Select Language & Format" Modal */}
      {isFormatModalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/80 backdrop-blur-md"
          onClick={() => setIsFormatModalOpen(false)}
          role="dialog"
          aria-modal="true"
          aria-label="Select Language and Format"
        >
          <div
            className="w-full max-w-md rounded-3xl bg-[#0F1420] border border-white/15 shadow-2xl overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between px-6 py-4 border-b border-white/10">
              <div>
                <p className="text-xs font-semibold text-rose-400 uppercase tracking-wider">
                  {movie.title}
                </p>
                <h3 className="text-lg font-extrabold text-white">
                  Select Language &amp; Format
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setIsFormatModalOpen(false)}
                aria-label="Close language and format dialog"
                className="p-2 rounded-full text-slate-400 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-6 space-y-5 max-h-[70vh] overflow-y-auto">
              {(effectiveMovie.languages || []).length === 0 ? (
                <p className="text-xs text-slate-400 font-mono py-4 text-center">
                  Releases TBA for this title.
                </p>
              ) : (
                (effectiveMovie.languages || []).map((lang) => {
                  const isHighlighted = preferredLanguage === lang;
                  return (
                    <div
                      key={lang}
                      className={`p-4 rounded-2xl border space-y-3 transition-colors ${
                        isHighlighted
                          ? 'bg-rose-500/10 border-rose-500/45'
                          : 'bg-[#161D2F]/80 border-white/10'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-extrabold uppercase tracking-wider text-slate-300">
                          {lang}
                        </span>
                        {isHighlighted && (
                          <span className="text-[10px] font-bold text-rose-300 uppercase tracking-wider">
                            Selected Language
                          </span>
                        )}
                      </div>
                      <div className="flex flex-wrap gap-2">
                        <button
                          type="button"
                          onClick={() => handlePickLanguageFormat(lang, 'All')}
                          aria-label={`Select ${lang} All Formats`}
                          className="px-3.5 py-2 rounded-xl bg-indigo-500/15 hover:bg-indigo-600 border border-indigo-500/35 text-xs font-bold text-indigo-300 hover:text-white transition-all cursor-pointer"
                        >
                          All Formats
                        </button>
                        {(effectiveMovie.formats || []).length === 0 ? (
                          <span className="text-xs text-slate-400 font-mono">Formats TBA</span>
                        ) : (
                          (effectiveMovie.formats || []).map((fmt) => (
                            <button
                              key={`${lang}-${fmt}`}
                              type="button"
                              onClick={() => handlePickLanguageFormat(lang, fmt)}
                              aria-label={`Select ${lang} ${fmt}`}
                              className="px-3.5 py-2 rounded-xl bg-[#0F1420] hover:bg-rose-500 border border-rose-500/35 text-xs font-bold text-rose-300 hover:text-white transition-all cursor-pointer"
                            >
                              {fmt}
                            </button>
                          ))
                        )}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
