import React from 'react';
import {
  Ticket,
  Play,
  Clock,
  Film,
  RotateCcw,
} from 'lucide-react';

/**
 * Consumer Now Showing Movie Grid & Zero-Match Empty State
 */
export default function MovieGrid({
  movies = [],
  selectedCity = 'Gwalior',
  onWatchTrailer,
  onSelectMovieForBooking,
  onResetFilters,
}) {
  if (movies.length === 0) {
    return (
      <div
        role="status"
        className="rounded-3xl bg-[#0F1420] border border-white/10 px-6 py-14 text-center space-y-4"
      >
        <div className="w-14 h-14 rounded-2xl bg-rose-500/15 border border-rose-500/30 text-rose-400 flex items-center justify-center mx-auto">
          <Film className="w-7 h-7" />
        </div>
        <div className="space-y-1.5 max-w-md mx-auto">
          <h3 className="text-lg sm:text-xl font-bold text-white">
            No movies match your selected filters in {selectedCity}
          </h3>
          <p className="text-xs sm:text-sm text-slate-400 leading-relaxed">
            Try switching to a different language, screening format, or genre to explore all shows available today.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onResetFilters && onResetFilters()}
          className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-rose-500 hover:bg-rose-600 text-white text-xs sm:text-sm font-bold shadow-lg shadow-rose-500/25 transition-colors cursor-pointer"
        >
          <RotateCcw className="w-4 h-4" />
          <span>Reset All Filters</span>
        </button>
      </div>
    );
  }

  return (
    <div className="grid grid-cols-1 xs:grid-cols-2 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-5 sm:gap-6">
      {movies.map((movie) => {
        const topFormat = movie.formats?.[0] || null;
        return (
          <article
            key={movie.id}
            className="group rounded-2xl bg-[#0F1420] border border-white/10 hover:border-rose-500/40 overflow-hidden transition-all duration-300 flex flex-col shadow-lg shadow-black/25"
          >
            {/* Poster Artwork Container (Click Opens MovieDetails) */}
            <div
              onClick={() =>
                onSelectMovieForBooking && onSelectMovieForBooking(movie)
              }
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  onSelectMovieForBooking && onSelectMovieForBooking(movie);
                }
              }}
              aria-label={`View details for ${movie.title}`}
              className="relative aspect-[2/3] overflow-hidden bg-[#161D2F] cursor-pointer"
            >
              <img
                src={movie.posterImage}
                alt={movie.title}
                className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
              />
              <div className="absolute inset-0 bg-gradient-to-t from-[#0F1420] via-transparent to-black/30 opacity-90" />

              {/* Top Badges: Certification & Lead Format */}
              <div className="absolute top-3 left-3 right-3 flex items-center justify-between gap-2">
                <span className="px-2 py-0.5 rounded-md bg-black/75 backdrop-blur-md border border-white/15 text-[10px] font-bold text-white">
                  {movie.certification}
                </span>
                {topFormat && (
                  <span className="px-2 py-0.5 rounded-md bg-indigo-500/85 backdrop-blur-md border border-indigo-300/30 text-[10px] font-extrabold text-white tracking-wide uppercase">
                    {topFormat}
                  </span>
                )}
              </div>
            </div>

            {/* Movie Metadata & CTAs */}
            <div className="p-4 flex-1 flex flex-col justify-between gap-3.5">
              <div className="space-y-1.5">
                <h3
                  onClick={() =>
                    onSelectMovieForBooking && onSelectMovieForBooking(movie)
                  }
                  className="text-sm sm:text-base font-bold text-white group-hover:text-rose-400 transition-colors line-clamp-1 cursor-pointer"
                >
                  {movie.title}
                </h3>

                <p className="text-xs text-slate-300 font-medium line-clamp-1">
                  {movie.genres.join(' / ')}
                </p>

                <div className="flex items-center justify-between gap-2 text-[11px] text-slate-400">
                  <span className="truncate">
                    {movie.languages && movie.languages.length > 0
                      ? movie.languages.join(', ')
                      : 'Releases TBA'}
                  </span>
                  <span className="inline-flex items-center gap-1 shrink-0 text-slate-300 font-medium">
                    <Clock className="w-3 h-3 text-rose-400" />
                    {movie.duration}
                  </span>
                </div>

                <p className="text-[10px] text-slate-500 font-semibold truncate">
                  {movie.formats && movie.formats.length > 0
                    ? movie.formats.join(' • ')
                    : 'Formats TBA'}
                </p>
              </div>

              {/* Card Action Buttons */}
              <div className="flex items-center gap-2 pt-1">
                <button
                  type="button"
                  onClick={() =>
                    onSelectMovieForBooking && onSelectMovieForBooking(movie)
                  }
                  className="flex-1 py-2.5 px-3 rounded-xl bg-rose-500/15 hover:bg-rose-500 text-rose-300 hover:text-white border border-rose-500/35 text-xs font-bold transition-all flex items-center justify-center gap-1.5 cursor-pointer"
                >
                  <Ticket className="w-3.5 h-3.5 -rotate-12" />
                  <span>Book Tickets</span>
                </button>

                <button
                  type="button"
                  onClick={() => onWatchTrailer && onWatchTrailer(movie)}
                  aria-label={`Watch ${movie.title} trailer`}
                  title="Watch Trailer"
                  className="px-3 py-2.5 rounded-xl bg-white/5 hover:bg-white/15 text-slate-200 hover:text-white border border-white/10 text-xs font-semibold transition-colors inline-flex items-center gap-1 cursor-pointer shrink-0"
                >
                  <Play className="w-3.5 h-3.5 fill-current text-rose-400" />
                  <span className="hidden xl:inline">Trailer</span>
                </button>
              </div>
            </div>
          </article>
        );
      })}
    </div>
  );
}
