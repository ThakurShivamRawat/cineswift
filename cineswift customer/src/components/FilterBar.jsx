import React from 'react';
import {
  SlidersHorizontal,
  ArrowUpDown,
  X,
  RotateCcw,
  Film,
  Languages,
  Sparkles,
} from 'lucide-react';

export const LANGUAGE_OPTIONS = [
  'All',
  'Hindi',
  'English',
  'Telugu',
  'Tamil',
  'Kannada',
  'Malayalam',
];

export const FORMAT_OPTIONS = [
  'All',
  'IMAX 3D',
  'IMAX 2D',
  '4DX',
  'Dolby Atmos',
  '3D',
  '2D',
];

export const GENRE_OPTIONS = [
  'All',
  'Action',
  'Thriller',
  'Sci-Fi',
  'Mythology',
  'Drama',
  'Comedy',
  'Crime',
  'Adventure',
];

export const SORT_OPTIONS = [
  { value: 'popularity', label: 'Popularity' },
  { value: 'duration', label: 'Shortest Runtime' },
];

const PREMIUM_FORMATS = new Set(['IMAX 3D', 'IMAX 2D', '4DX']);

/**
 * Consumer Filter & Sort Bar (BookMyShow-Style)
 * Filters Now Showing movies by Language, Format, Genre, and Sort mode,
 * with active filter summary bar, removable chips, and one-click reset.
 */
export default function FilterBar({
  languageOptions = ['All'],
  formatOptions = ['All'],
  genreOptions = ['All'],
  selectedLanguage = 'All',
  onLanguageChange,
  selectedFormat = 'All',
  onFormatChange,
  selectedGenre = 'All',
  onGenreChange,
  sortBy = 'popularity',
  onSortChange,
  searchQuery = '',
  onClearSearch,
  activeCategory = 'Movies',
  onResetCategory,
  totalCount = 8,
  filteredCount = 8,
  selectedCity = 'Gwalior',
  onResetFilters,
}) {
  const isImaxMode = activeCategory === 'IMAX & 4DX';
  const trimmedSearch = searchQuery.trim();

  const activeChips = [];
  if (isImaxMode && selectedFormat === 'All') {
    activeChips.push({
      key: 'experience',
      label: 'Experience: IMAX & 4DX',
      onRemove: () => onResetCategory && onResetCategory(),
    });
  }
  if (selectedLanguage !== 'All') {
    activeChips.push({
      key: 'language',
      label: `Language: ${selectedLanguage}`,
      onRemove: () => onLanguageChange && onLanguageChange('All'),
    });
  }
  if (selectedFormat !== 'All') {
    activeChips.push({
      key: 'format',
      label: `Format: ${selectedFormat}`,
      onRemove: () => onFormatChange && onFormatChange('All'),
    });
  }
  if (selectedGenre !== 'All') {
    activeChips.push({
      key: 'genre',
      label: `Genre: ${selectedGenre}`,
      onRemove: () => onGenreChange && onGenreChange('All'),
    });
  }
  if (trimmedSearch !== '') {
    activeChips.push({
      key: 'search',
      label: `Search: "${trimmedSearch}"`,
      onRemove: () => onClearSearch && onClearSearch(),
    });
  }

  const hasActiveFilters = activeChips.length > 0;

  return (
    <section
      aria-label="Filter and Sort Movies"
      className="rounded-2xl bg-[#0F1420]/90 border border-white/10 p-4 sm:p-5 space-y-4 shadow-lg shadow-black/20"
    >
      {/* Top Row: Filter Header + Consumer Sort Controls */}
      <div className="flex flex-wrap items-center justify-between gap-3 pb-3 border-b border-white/5">
        <div className="flex items-center gap-2 text-xs sm:text-sm font-bold text-white">
          <span className="w-7 h-7 rounded-lg bg-rose-500/15 border border-rose-500/30 text-rose-400 flex items-center justify-center">
            <SlidersHorizontal className="w-3.5 h-3.5" />
          </span>
          <span>Filter Movies</span>
          <span className="text-[11px] font-medium text-slate-400 hidden sm:inline">
            • {selectedCity}
          </span>
        </div>

        {/* Sort Segmented Control */}
        <div className="flex items-center gap-2 flex-wrap">
          <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
            <ArrowUpDown className="w-3 h-3 text-rose-400" />
            <span>Sort By:</span>
          </span>
          <div
            role="group"
            aria-label="Sort movies"
            className="inline-flex items-center p-1 rounded-xl bg-[#161D2F] border border-white/10 gap-1"
          >
            {SORT_OPTIONS.map((opt) => {
              const isSelected = sortBy === opt.value;
              return (
                <button
                  key={opt.value}
                  type="button"
                  aria-pressed={isSelected}
                  onClick={() => onSortChange && onSortChange(opt.value)}
                  className={`px-2.5 sm:px-3 py-1 rounded-lg text-[11px] sm:text-xs font-semibold transition-all cursor-pointer whitespace-nowrap ${
                    isSelected
                      ? 'bg-rose-500 text-white shadow-sm shadow-rose-500/30'
                      : 'text-slate-300 hover:text-white hover:bg-white/5'
                  }`}
                >
                  {opt.label}
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* Filter Rows: Language, Format, Genre */}
      <div className="space-y-3">
        {/* Languages Row */}
        <div className="flex items-start sm:items-center gap-2.5 flex-col sm:flex-row">
          <div className="flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400 sm:w-24 shrink-0">
            <Languages className="w-3.5 h-3.5 text-indigo-400" />
            <span>Language</span>
          </div>
          <div
            role="group"
            aria-label="Filter by language"
            className="flex flex-wrap items-center gap-1.5"
          >
            {(languageOptions || ['All']).map((lang) => {
              const isActive = selectedLanguage === lang;
              return (
                <button
                  key={lang}
                  type="button"
                  aria-pressed={isActive}
                  onClick={() =>
                    onLanguageChange &&
                    onLanguageChange(
                      isActive && lang !== 'All' ? 'All' : lang
                    )
                  }
                  className={`px-3 py-1 rounded-full text-xs font-semibold border transition-all cursor-pointer ${
                    isActive
                      ? 'bg-rose-500 border-rose-500 text-white shadow-sm shadow-rose-500/25'
                      : 'bg-[#161D2F] border-white/10 text-slate-300 hover:border-white/25 hover:text-white'
                  }`}
                >
                  {lang}
                </button>
              );
            })}
          </div>
        </div>

        {/* Formats Row */}
        <div className="flex items-start sm:items-center gap-2.5 flex-col sm:flex-row">
          <div className="flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400 sm:w-24 shrink-0">
            <Sparkles className="w-3.5 h-3.5 text-rose-400" />
            <span>Format</span>
          </div>
          <div
            role="group"
            aria-label="Filter by format"
            className="flex flex-wrap items-center gap-1.5"
          >
            {(formatOptions || ['All']).map((fmt) => {
              const isExplicitActive = selectedFormat === fmt;
              const isImaxHighlighted =
                isImaxMode &&
                selectedFormat === 'All' &&
                PREMIUM_FORMATS.has(fmt);

              return (
                <button
                  key={fmt}
                  type="button"
                  aria-pressed={isExplicitActive}
                  onClick={() =>
                    onFormatChange &&
                    onFormatChange(
                      isExplicitActive && fmt !== 'All' ? 'All' : fmt
                    )
                  }
                  className={`px-3 py-1 rounded-full text-xs font-semibold border transition-all cursor-pointer ${
                    isExplicitActive
                      ? 'bg-indigo-500 border-indigo-400 text-white shadow-sm shadow-indigo-500/25'
                      : isImaxHighlighted
                      ? 'bg-rose-500/15 border-rose-500/50 text-rose-200 hover:bg-rose-500/25'
                      : 'bg-[#161D2F] border-white/10 text-slate-300 hover:border-white/25 hover:text-white'
                  }`}
                >
                  {fmt}
                </button>
              );
            })}
          </div>
        </div>

        {/* Genres Row */}
        <div className="flex items-start sm:items-center gap-2.5 flex-col sm:flex-row">
          <div className="flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400 sm:w-24 shrink-0">
            <Film className="w-3.5 h-3.5 text-amber-400" />
            <span>Genre</span>
          </div>
          <div
            role="group"
            aria-label="Filter by genre"
            className="flex flex-wrap items-center gap-1.5"
          >
            {(genreOptions || ['All']).map((genre) => {
              const isActive = selectedGenre === genre;
              return (
                <button
                  key={genre}
                  type="button"
                  aria-pressed={isActive}
                  onClick={() =>
                    onGenreChange &&
                    onGenreChange(
                      isActive && genre !== 'All' ? 'All' : genre
                    )
                  }
                  className={`px-3 py-1 rounded-full text-xs font-semibold border transition-all cursor-pointer ${
                    isActive
                      ? 'bg-rose-500 border-rose-500 text-white shadow-sm shadow-rose-500/25'
                      : 'bg-[#161D2F] border-white/10 text-slate-300 hover:border-white/25 hover:text-white'
                  }`}
                >
                  {genre}
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* Active Filters Summary Bar (Visible Whenever Any Filter or Search Is Active) */}
      {hasActiveFilters && (
        <div
          aria-label="Active filters summary"
          className="pt-3 border-t border-white/10 flex flex-wrap items-center justify-between gap-3"
        >
          <div className="flex flex-wrap items-center gap-2">
            {/* Live Count Badge */}
            <span className="px-3 py-1 rounded-lg bg-white/10 border border-white/15 text-xs font-bold text-white">
              Showing {filteredCount} of {totalCount} Movies in {selectedCity}
            </span>

            {/* Removable Filter Chips */}
            {activeChips.map((chip) => (
              <span
                key={chip.key}
                className="inline-flex items-center gap-1.5 pl-2.5 pr-1.5 py-1 rounded-full bg-rose-500/15 border border-rose-500/35 text-xs font-semibold text-rose-200"
              >
                <span>{chip.label}</span>
                <button
                  type="button"
                  onClick={chip.onRemove}
                  aria-label={`Remove ${chip.label} filter`}
                  className="p-0.5 rounded-full hover:bg-rose-500/40 text-rose-200 hover:text-white transition-colors cursor-pointer"
                >
                  <X className="w-3 h-3" />
                </button>
              </span>
            ))}
          </div>

          {/* One-Click Reset CTA */}
          <button
            type="button"
            onClick={() => onResetFilters && onResetFilters()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white/5 hover:bg-rose-500/20 border border-white/10 hover:border-rose-500/40 text-xs font-bold text-slate-200 hover:text-rose-200 transition-colors cursor-pointer shrink-0"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Clear All Filters</span>
          </button>
        </div>
      )}
    </section>
  );
}
