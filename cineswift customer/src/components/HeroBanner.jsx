import React, { useState, useEffect, useCallback } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Play,
  Ticket,
  Clock,
  Volume2,
} from 'lucide-react';
import TrailerModal from './TrailerModal';

/**
 * Widescreen Blockbuster Showcase Carousel
 * Auto-advances every 5 seconds, supports prev/next arrows, dot indicators,
 * Book Tickets trigger, and shares the 4K-loading TrailerModal.
 */
export default function HeroBanner({
  slides = [],
  selectedCity = 'Gwalior',
  onBookTickets,
  onWatchTrailer,
}) {
  const [currentIndex, setCurrentIndex] = useState(0);
  const [isPaused, setIsPaused] = useState(false);
  const [internalTrailerMovie, setInternalTrailerMovie] = useState(null);

  const handleNextSlide = useCallback(() => {
    setCurrentIndex((prev) => (prev + 1) % slides.length);
  }, [slides.length]);

  const handlePrevSlide = useCallback(() => {
    setCurrentIndex((prev) => (prev - 1 + slides.length) % slides.length);
  }, [slides.length]);

  const handleGoToSlide = (index) => {
    setCurrentIndex(index);
  };

  // Auto-advance every 5 seconds unless hovered or internal trailer modal is open
  useEffect(() => {
    if (isPaused || internalTrailerMovie || slides.length <= 1) return;
    const timer = setInterval(() => {
      handleNextSlide();
    }, 5000);
    return () => clearInterval(timer);
  }, [isPaused, internalTrailerMovie, slides.length, handleNextSlide]);

  const handleWatchClick = (movie) => {
    if (onWatchTrailer) {
      onWatchTrailer(movie);
    } else {
      setInternalTrailerMovie(movie);
    }
  };

  const currentMovie = slides?.[currentIndex] || slides?.[0];

  if (!slides || slides.length === 0 || !currentMovie) {
    return null;
  }

  return (
    <>
      <section
        aria-label="Featured Movies Showcase"
        onMouseEnter={() => setIsPaused(true)}
        onMouseLeave={() => setIsPaused(false)}
        className="relative w-full h-[460px] sm:h-[520px] lg:h-[560px] overflow-hidden bg-[#0A0D14] border-b border-white/10 group"
      >
        {/* Background Widescreen Slides */}
        {slides.map((movie, index) => {
          const isActive = index === currentIndex;
          return (
            <div
              key={movie.id}
              aria-hidden={!isActive}
              className={`absolute inset-0 transition-opacity duration-700 ease-out ${
                isActive ? 'opacity-100 z-10' : 'opacity-0 z-0 pointer-events-none'
              }`}
            >
              <img
                src={movie.heroImage}
                alt={movie.title}
                className={`w-full h-full object-cover object-center transition-transform duration-[6000ms] ease-out ${
                  isActive ? 'scale-105' : 'scale-100'
                }`}
              />
              {/* Atmospheric Cinema Gradient Overlays */}
              <div className="absolute inset-0 bg-gradient-to-r from-[#0A0D14] via-[#0A0D14]/80 to-transparent" />
              <div className="absolute inset-0 bg-gradient-to-t from-[#0A0D14] via-[#0A0D14]/35 to-[#0A0D14]/40" />
            </div>
          );
        })}

        {/* Foreground Content Container */}
        <div className="relative z-20 h-full w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 flex flex-col justify-end pb-14 sm:pb-16">
          <div className="max-w-2xl space-y-4">
            {/* Location Status Badge */}
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-rose-500/20 border border-rose-500/40 backdrop-blur-md text-[11px] sm:text-xs font-bold tracking-wider uppercase text-rose-300">
              <span className="w-2 h-2 rounded-full bg-rose-500 animate-pulse" />
              <span>NOW SHOWING IN {selectedCity.toUpperCase()}</span>
            </div>

            {/* Movie Title */}
            <h1 className="text-3xl sm:text-5xl lg:text-6xl font-black text-white tracking-tight leading-[1.08] drop-shadow-xl">
              {currentMovie.title}
            </h1>

            {/* Duration & Genres */}
            <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-xs sm:text-sm text-slate-200 font-medium">
              <span className="inline-flex items-center gap-1.5 text-slate-300">
                <Clock className="w-3.5 h-3.5 text-slate-400" />
                {currentMovie.duration}
              </span>

              <span className="text-slate-300">
                {currentMovie.genres.join(' • ')}
              </span>
            </div>

            {/* Certification, Formats & Languages Pills */}
            <div className="flex flex-wrap items-center gap-2">
              <span className="px-2 py-0.5 rounded bg-white/15 border border-white/20 text-[11px] font-bold text-white">
                {currentMovie.certification}
              </span>

              {currentMovie.formats && currentMovie.formats.length > 0 ? (
                currentMovie.formats.map((format) => (
                  <span
                    key={format}
                    className="px-2.5 py-0.5 rounded bg-[#161D2F]/90 border border-white/15 text-[11px] font-semibold text-slate-200 flex items-center gap-1"
                  >
                    {format}
                  </span>
                ))
              ) : (
                <span className="px-2.5 py-0.5 rounded bg-[#161D2F]/90 border border-white/15 text-[11px] font-semibold text-slate-400">
                  Formats TBA
                </span>
              )}

              <span className="px-2.5 py-0.5 rounded bg-white/5 border border-white/10 text-[11px] font-medium text-slate-300">
                {currentMovie.languages && currentMovie.languages.length > 0
                  ? currentMovie.languages.join(' • ')
                  : 'Releases TBA'}
              </span>
            </div>

            {/* Tagline */}
            <p className="text-xs sm:text-sm text-slate-300 max-w-xl leading-relaxed line-clamp-2">
              {currentMovie.tagline}
            </p>

            {/* Primary CTAs */}
            <div className="flex flex-wrap items-center gap-3 pt-1">
              <button
                type="button"
                onClick={() => onBookTickets && onBookTickets(currentMovie)}
                className="px-6 py-3 rounded-xl font-bold text-sm text-white bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600 hover:opacity-95 shadow-xl shadow-rose-500/30 transition-all flex items-center gap-2 cursor-pointer"
              >
                <Ticket className="w-4 h-4 -rotate-12" />
                <span>Book Tickets</span>
              </button>

              <button
                type="button"
                onClick={() => handleWatchClick(currentMovie)}
                className="px-5 py-3 rounded-xl font-semibold text-sm text-white bg-white/10 hover:bg-white/20 backdrop-blur-md border border-white/20 transition-all flex items-center gap-2 cursor-pointer"
              >
                <Play className="w-4 h-4 fill-white" />
                <span>Watch Trailer</span>
              </button>
            </div>
          </div>
        </div>

        {/* Left / Right Carousel Chevrons */}
        <button
          type="button"
          onClick={handlePrevSlide}
          aria-label="Previous featured movie"
          className="absolute left-3 sm:left-5 top-1/2 -translate-y-1/2 z-30 w-10 h-10 sm:w-11 sm:h-11 rounded-full bg-black/50 hover:bg-black/80 backdrop-blur-md border border-white/15 text-white flex items-center justify-center transition-all opacity-80 sm:opacity-0 sm:group-hover:opacity-100 cursor-pointer"
        >
          <ChevronLeft className="w-5 h-5" />
        </button>

        <button
          type="button"
          onClick={handleNextSlide}
          aria-label="Next featured movie"
          className="absolute right-3 sm:right-5 top-1/2 -translate-y-1/2 z-30 w-10 h-10 sm:w-11 sm:h-11 rounded-full bg-black/50 hover:bg-black/80 backdrop-blur-md border border-white/15 text-white flex items-center justify-center transition-all opacity-80 sm:opacity-0 sm:group-hover:opacity-100 cursor-pointer"
        >
          <ChevronRight className="w-5 h-5" />
        </button>

        {/* Bottom Slide Indicator Dots */}
        <div
          className="absolute bottom-5 left-1/2 -translate-x-1/2 z-30 flex items-center gap-2"
          role="tablist"
          aria-label="Hero showcase slides"
        >
          {slides.map((movie, idx) => {
            const isActive = idx === currentIndex;
            return (
              <button
                key={movie.id}
                type="button"
                role="tab"
                aria-selected={isActive}
                aria-label={`Show ${movie.title}`}
                onClick={() => handleGoToSlide(idx)}
                className={`h-2 rounded-full transition-all duration-300 cursor-pointer ${
                  isActive
                    ? 'w-8 bg-rose-500 shadow-md shadow-rose-500/50'
                    : 'w-2 bg-white/40 hover:bg-white/70'
                }`}
              />
            );
          })}
        </div>
      </section>

      {/* Fallback standalone trailer modal if used without parent handler */}
      {!onWatchTrailer && (
        <TrailerModal
          movie={internalTrailerMovie}
          selectedCity={selectedCity}
          onClose={() => setInternalTrailerMovie(null)}
          onBookTickets={onBookTickets}
        />
      )}
    </>
  );
}
