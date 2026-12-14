import React, { useState, useMemo, useEffect, useCallback } from 'react';
import { 
  Film, 
  Plus, 
  Search, 
  Image as ImageIcon, 
  Upload, 
  X, 
  CheckCircle2, 
  Clock, 
  Tag, 
  Sparkles, 
  AlertCircle, 
  FileUp, 
  ExternalLink,
  Layers,
  SlidersHorizontal,
  ChevronRight,
  RefreshCw,
  Power,
  Edit3,
  Trash2
} from 'lucide-react';
import { movieApi, metadataApi } from '../services/api';

const normalizeMovie = (m) => ({
  movieId: m.movieId,
  movieTitle: m.movieTitle || 'Untitled Movie',
  movieDescription: m.movieDescription || '',
  movieStatus: m.movieStatus || 'ACTIVE',
  genreIds: Array.isArray(m.genres) ? m.genres.map(g => (typeof g === 'object' ? (g.genreId || g.id) : g)) : (m.genreIds || []),
  genres: Array.isArray(m.genres) ? m.genres : [],
  trailerUrls: Array.isArray(m.trailerUrls) ? m.trailerUrls : [],
  posterUrls: Array.isArray(m.posterUrls) ? m.posterUrls : [],
  durationMinutes: m.durationMinutes || 135,
  releaseDate: m.releaseDate || 'Now Showing',
  createdAt: m.createdAt || new Date().toISOString(),
});

export const MasterMovieCatalog = ({ triggerToast }) => {
  const [movies, setMovies] = useState([]);
  const [genres, setGenres] = useState([]);
  const [projections, setProjections] = useState([]);
  const [isLoading, setIsLoading] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');

  // Create Movie Modal State
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [newTitle, setNewTitle] = useState('');
  const [newDescription, setNewDescription] = useState('');
  const [newTrailers, setNewTrailers] = useState('');
  const [selectedGenres, setSelectedGenres] = useState([]);
  const [selectedCreateProjectionIds, setSelectedCreateProjectionIds] = useState([]);
  const [isSubmittingMovie, setIsSubmittingMovie] = useState(false);
  const [createError, setCreateError] = useState('');

  // Edit Movie Modal State
  const [editTargetMovie, setEditTargetMovie] = useState(null);
  const [editTitle, setEditTitle] = useState('');
  const [editDescription, setEditDescription] = useState('');
  const [editTrailers, setEditTrailers] = useState('');
  const [editSelectedGenres, setEditSelectedGenres] = useState([]);
  const [editSelectedProjections, setEditSelectedProjections] = useState([]);
  const [originalProjections, setOriginalProjections] = useState([]);
  const [isLoadingEditData, setIsLoadingEditData] = useState(false);
  const [isSubmittingEdit, setIsSubmittingEdit] = useState(false);
  const [editError, setEditError] = useState('');

  // Poster Management Modal State
  const [posterTargetMovie, setPosterTargetMovie] = useState(null);
  const [posterRecords, setPosterRecords] = useState([]);
  const [isUploadingPoster, setIsUploadingPoster] = useState(false);
  const [posterError, setPosterError] = useState('');
  const [dragActive, setDragActive] = useState(false);

  const openPosterModal = async (movie) => {
    setPosterTargetMovie(movie);
    setPosterError('');
    setPosterRecords([]);
    try {
      const list = await movieApi.getPosters(movie.movieId);
      setPosterRecords(Array.isArray(list) ? list : []);
    } catch {
      setPosterRecords([]);
    }
  };

  const fetchCatalogData = useCallback(async () => {
    setIsLoading(true);
    try {
      const [moviesRes, genresRes, projRes] = await Promise.allSettled([
        movieApi.getMovies({ page: 0, size: 50 }),
        metadataApi.getGenres(),
        metadataApi.getProjections(),
      ]);

      if (moviesRes.status === 'fulfilled') {
        const rawMovies = moviesRes.value?.content || (Array.isArray(moviesRes.value) ? moviesRes.value : []);
        setMovies(rawMovies.map(normalizeMovie));
      }

      if (genresRes.status === 'fulfilled' && Array.isArray(genresRes.value)) {
        setGenres(genresRes.value.map(g => ({
          id: g.genreId || g.id,
          name: g.genreName || g.name,
          status: g.genreStatus || g.status || 'ACTIVE'
        })));
      }

      if (projRes.status === 'fulfilled' && Array.isArray(projRes.value)) {
        setProjections(projRes.value.map(p => ({
          id: p.projectionId || p.id,
          name: p.projectionName || p.formatName || p.name,
          status: p.projectionStatus || p.status || 'ACTIVE'
        })));
      }
    } catch (err) {
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Catalog Sync Error',
          message: err.message || 'Unable to load movie catalog',
        });
      }
    } finally {
      setIsLoading(false);
    }
  }, [triggerToast]);

  useEffect(() => {
    fetchCatalogData();
  }, [fetchCatalogData]);

  // Active Projections & Genres (Strict active records only)
  const activeProjections = useMemo(() => {
    return projections.filter((p) => String(p.status || '').toUpperCase() === 'ACTIVE');
  }, [projections]);

  const activeGenres = useMemo(() => {
    return genres.filter((g) => String(g.status || '').toUpperCase() === 'ACTIVE');
  }, [genres]);

  // Filtered movies
  const filteredMovies = useMemo(() => {
    return movies.filter((movie) => {
      const matchesSearch = movie.movieTitle
        .toLowerCase()
        .includes(searchQuery.trim().toLowerCase());
      const matchesStatus =
        statusFilter === 'ALL' || movie.movieStatus === statusFilter;
      return matchesSearch && matchesStatus;
    });
  }, [movies, searchQuery, statusFilter]);

  // Handler: Create Movie (POST /api/movies) & Link Projections (POST /api/movies/{movieId}/projections)
  const handleCreateMovieSubmit = async (e) => {
    e.preventDefault();
    if (!newTitle.trim()) {
      setCreateError('Movie title is required.');
      return;
    }

    setIsSubmittingMovie(true);
    setCreateError('');

    try {
      const trailerList = newTrailers
        ? newTrailers.split(',').map((t) => t.trim()).filter(Boolean)
        : [];

      // 1. Call POST /api/movies to create the movie
      const createdMovie = await movieApi.createMovie({
        movieTitle: newTitle.trim(),
        movieDescription: newDescription.trim() || null,
        posterUrls: [],
        trailerUrls: trailerList,
        genreIds: selectedGenres,
      });

      const newId = createdMovie?.movieId || createdMovie?.id;

      // 2. Link each selected projection format to newly created movie via POST /api/movies/{movieId}/projections
      if (newId && selectedCreateProjectionIds.length > 0) {
        for (const projId of selectedCreateProjectionIds) {
          await metadataApi.addMovieProjection(newId, projId);
        }
      }

      await fetchCatalogData();

      if (triggerToast) {
        triggerToast({
          type: 'success',
          title: 'Movie Created',
          message: `Movie "${newTitle.trim()}" created successfully${
            selectedCreateProjectionIds.length > 0
              ? ` with ${selectedCreateProjectionIds.length} projection format${selectedCreateProjectionIds.length > 1 ? 's' : ''}.`
              : '.'
          }`,
        });
      }

      setIsCreateModalOpen(false);
      setNewTitle('');
      setNewDescription('');
      setNewTrailers('');
      setSelectedGenres([]);
      setSelectedCreateProjectionIds([]);
    } catch (err) {
      setCreateError(err.message || 'Failed to create movie.');
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Movie Creation Failed',
          message: err.message || 'Failed to save movie to catalog.'
        });
      }
    } finally {
      setIsSubmittingMovie(false);
    }
  };

  // Handler: Poster Upload
  const handlePosterUpload = async (file) => {
    if (!file || !posterTargetMovie) return;

    const MAX_SIZE = 5 * 1024 * 1024;
    if (file.size > MAX_SIZE) {
      setPosterError('File size exceeds the 5MB limit.');
      return;
    }

    const validTypes = ['image/jpeg', 'image/png'];
    if (!validTypes.includes(file.type)) {
      setPosterError('Only JPEG and PNG formats are accepted.');
      return;
    }

    setPosterError('');
    setIsUploadingPoster(true);

    try {
      const uploaded = await movieApi.uploadPoster(posterTargetMovie.movieId, file);
      await fetchCatalogData();

      if (uploaded && uploaded.posterUrl) {
        setPosterTargetMovie((prev) => ({
          ...prev,
          posterUrls: [...(prev.posterUrls || []), uploaded.posterUrl]
        }));
        setPosterRecords((prev) => [...prev, uploaded]);
      }

      if (triggerToast) {
        triggerToast({
          type: 'success',
          title: 'Poster Uploaded',
          message: 'Poster uploaded and synchronized with Cloudinary storage.'
        });
      }
    } catch (err) {
      setPosterError(err.message || 'Poster upload failed.');
      triggerToast?.({
        type: 'error',
        title: 'Poster Upload Failed',
        message: err.message || 'Could not upload poster image.'
      });
    } finally {
      setIsUploadingPoster(false);
    }
  };

  const handleDeletePoster = async (posterId, posterUrl) => {
    if (!posterTargetMovie) return;
    try {
      await movieApi.deletePoster(posterTargetMovie.movieId, posterId);
      setPosterRecords((prev) => prev.filter((p) => p.posterId !== posterId));
      setPosterTargetMovie((prev) => ({
        ...prev,
        posterUrls: (prev.posterUrls || []).filter((u) => u !== posterUrl)
      }));
      await fetchCatalogData();
      triggerToast?.({
        type: 'info',
        title: 'Poster Removed',
        message: 'Poster deleted cleanly from catalog.'
      });
    } catch (err) {
      setPosterError(err.message || 'Failed to delete poster.');
    }
  };

  const handleDeleteMovie = async (movie) => {
    try {
      await movieApi.deleteMovie(movie.movieId);
      triggerToast?.({
        type: 'warning',
        title: 'Movie Deleted',
        message: `${movie.movieTitle} deleted from catalog.`
      });
      await fetchCatalogData();
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Delete Failed',
        message: err.message || 'Cannot delete movie.'
      });
    }
  };

  const handleToggleMovieStatus = async (movie) => {
    try {
      if (movie.movieStatus === 'ACTIVE') {
        await movieApi.deactivateMovie(movie.movieId);
        triggerToast?.({
          type: 'warning',
          title: 'Movie Deactivated',
          message: `${movie.movieTitle} deactivated.`
        });
      } else {
        await movieApi.reactivateMovie(movie.movieId);
        triggerToast?.({
          type: 'success',
          title: 'Movie Reactivated',
          message: `${movie.movieTitle} reactivated.`
        });
      }
      await fetchCatalogData();
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Status Update Failed',
        message: err.message
      });
    }
  };

  const handleDrag = (e) => {
    e.preventDefault();
    e.stopPropagation();
    if (e.type === 'dragenter' || e.type === 'dragover') {
      setDragActive(true);
    } else if (e.type === 'dragleave') {
      setDragActive(false);
    }
  };

  const handleDrop = (e) => {
    e.preventDefault();
    e.stopPropagation();
    setDragActive(false);
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      handlePosterUpload(e.dataTransfer.files[0]);
    }
  };

  const toggleGenre = (genreId) => {
    setSelectedGenres((prev) =>
      prev.includes(genreId)
        ? prev.filter((id) => id !== genreId)
        : [...prev, genreId]
    );
  };

  const toggleCreateProjection = (projId) => {
    setSelectedCreateProjectionIds((prev) =>
      prev.includes(projId) ? prev.filter((id) => id !== projId) : [...prev, projId]
    );
  };

  const handleOpenEditMovie = async (movie) => {
    setEditTargetMovie(movie);
    setEditTitle(movie.movieTitle || '');
    setEditDescription(movie.movieDescription || '');
    setEditTrailers(Array.isArray(movie.trailerUrls) ? movie.trailerUrls.join(', ') : '');
    setEditSelectedGenres([...(movie.genreIds || [])]);
    setEditError('');
    setIsLoadingEditData(true);
    try {
      const projRes = await metadataApi.getMovieProjections(movie.movieId);
      const linkedIds = Array.isArray(projRes) ? projRes.map((p) => p.projectionId || p.id) : [];
      setEditSelectedProjections(linkedIds);
      setOriginalProjections(linkedIds);
    } catch (err) {
      console.warn('Failed to fetch movie projections for edit:', err);
      setEditSelectedProjections([]);
      setOriginalProjections([]);
    } finally {
      setIsLoadingEditData(false);
    }
  };

  const toggleEditGenre = (genreId) => {
    setEditSelectedGenres((prev) =>
      prev.includes(genreId) ? prev.filter((id) => id !== genreId) : [...prev, genreId]
    );
  };

  const toggleEditProjection = (projId) => {
    setEditSelectedProjections((prev) =>
      prev.includes(projId) ? prev.filter((id) => id !== projId) : [...prev, projId]
    );
  };

  const handleSaveMovieEdit = async (e) => {
    e.preventDefault();
    if (!editTitle.trim()) {
      setEditError('Movie title is required.');
      return;
    }
    if (!editTargetMovie) return;

    setIsSubmittingEdit(true);
    setEditError('');

    try {
      const trailerList = editTrailers
        ? editTrailers.split(',').map((t) => t.trim()).filter(Boolean)
        : [];

      // 1. Update movie basic metadata via PUT /api/movies/{movieId}
      await movieApi.updateMovie(editTargetMovie.movieId, {
        movieTitle: editTitle.trim(),
        movieDescription: editDescription.trim() || null,
        posterUrls: editTargetMovie.posterUrls || [],
        trailerUrls: trailerList,
        genreIds: editSelectedGenres,
      });

      // 2. Synchronize Projections:
      // Add newly selected projections
      const toAdd = editSelectedProjections.filter((id) => !originalProjections.includes(id));
      for (const projId of toAdd) {
        await metadataApi.addMovieProjection(editTargetMovie.movieId, projId);
      }

      // Remove unselected projections
      const toRemove = originalProjections.filter((id) => !editSelectedProjections.includes(id));
      for (const projId of toRemove) {
        await metadataApi.removeMovieProjection(editTargetMovie.movieId, projId);
      }

      if (triggerToast) {
        triggerToast({
          type: 'success',
          title: 'Movie Updated',
          message: `Movie "${editTitle.trim()}" and projections updated successfully.`,
        });
      }

      setEditTargetMovie(null);
      await fetchCatalogData();
    } catch (err) {
      setEditError(err.message || 'Failed to update movie.');
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Update Failed',
          message: err.message || 'Failed to update movie.',
        });
      }
    } finally {
      setIsSubmittingEdit(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Top Banner and Actions */}
      <div className="p-6 rounded-2xl bg-[#090910]/90 border border-white/[0.08] backdrop-blur-xl shadow-xl flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full bg-red-500/10 border border-red-500/20 text-[10px] font-mono uppercase text-red-400 font-semibold mb-2">
            <Film className="w-3.5 h-3.5" />
            <span>Master Catalog • MovieController</span>
          </div>
          <h2 className="text-xl sm:text-2xl font-bold tracking-tight text-white flex items-center gap-2.5">
            Master Movie Catalog
          </h2>
          <p className="text-xs text-gray-400 mt-1">
            Centralized metadata, DCP release registry, active theatrical titles, and high-resolution poster storage.
          </p>
        </div>

        {/* CTA: Add New Movie Button */}
        <div className="flex items-center gap-3">
          <button
            onClick={fetchCatalogData}
            disabled={isLoading}
            title="Refresh movie catalog from backend"
            className="p-2.5 rounded-xl bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.08] text-gray-400 hover:text-white transition-all disabled:opacity-50"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin text-red-400' : ''}`} />
          </button>
          <button
            onClick={() => setIsCreateModalOpen(true)}
            className="px-4 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.35)] transition-all flex items-center gap-2"
          >
            <Plus className="w-4 h-4" />
            <span>+ Add New Movie</span>
          </button>
        </div>
      </div>

      {/* Search and Filters Bar */}
      <div className="p-4 rounded-xl bg-[#090910]/85 border border-white/[0.08] backdrop-blur-xl flex flex-col sm:flex-row gap-3 items-center justify-between">
        {/* Search Bar */}
        <div className="relative w-full sm:w-80">
          <Search className="w-4 h-4 text-gray-500 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            placeholder="Search by movie title..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-10 pr-4 py-2 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-500 focus:outline-none focus:border-red-500/80 transition-all font-mono"
          />
          {searchQuery && (
            <button
              onClick={() => setSearchQuery('')}
              className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-500 hover:text-gray-300"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          )}
        </div>

        {/* Status Filter */}
        <div className="flex items-center gap-3 w-full sm:w-auto">
          <span className="text-[11px] font-mono text-gray-400 whitespace-nowrap hidden sm:inline">
            Status:
          </span>
          <select
            aria-label="Filter Movie Status"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="w-full sm:w-36 px-3 py-2 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-gray-200 focus:outline-none focus:border-red-500/80 font-mono"
          >
            <option value="ALL">All Status</option>
            <option value="ACTIVE">ACTIVE</option>
            <option value="INACTIVE">INACTIVE</option>
            <option value="DELETED">DELETED</option>
          </select>
        </div>
      </div>

      {/* Movie Catalog Grid */}
      {filteredMovies.length === 0 ? (
        <div className="p-12 text-center rounded-2xl bg-[#090910]/90 border border-white/[0.08] backdrop-blur-xl font-mono text-gray-500">
          <Film className="w-10 h-10 mx-auto mb-2 opacity-30 text-gray-400" />
          <span>No movies found matching current filter.</span>
        </div>
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6">
          {filteredMovies.map((movie) => {
            const hasPoster = movie.posterUrls && movie.posterUrls.length > 0;
            const primaryPoster = hasPoster ? movie.posterUrls[0] : null;

            // Status Badge Styling
            let statusBadge = 'bg-gray-500/15 text-gray-300 border-gray-500/30';
            if (movie.movieStatus === 'ACTIVE') {
              statusBadge = 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30';
            } else if (movie.movieStatus === 'INACTIVE') {
              statusBadge = 'bg-amber-500/15 text-amber-300 border-amber-500/30';
            } else if (movie.movieStatus === 'DELETED') {
              statusBadge = 'bg-rose-500/15 text-rose-400 border-rose-500/30';
            }

            const genreCount = movie.genreIds ? movie.genreIds.length : 0;
            const genreNames = (movie.genreIds || [])
              .map((id) => genres.find((g) => g.id === id)?.name || movie.genres?.find(g => (g.genreId || g.id) === id)?.genreName)
              .filter(Boolean);

            return (
              <div
                key={movie.movieId}
                className="group rounded-2xl bg-[#090910]/90 border border-white/[0.08] hover:border-red-500/40 transition-all duration-300 overflow-hidden shadow-xl flex flex-col justify-between"
              >
                <div>
                  {/* Card Poster Container */}
                  <div className="relative h-56 w-full bg-[#050508] overflow-hidden">
                    {primaryPoster ? (
                      <img
                        src={primaryPoster}
                        alt={movie.movieTitle}
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                        onError={(e) => {
                          e.target.style.display = 'none';
                        }}
                      />
                    ) : (
                      <div className="w-full h-full flex flex-col items-center justify-center bg-gradient-to-br from-[#0c0c14] to-[#140b1a] text-gray-500">
                        <Film className="w-10 h-10 mb-2 opacity-40 text-purple-400" />
                        <span className="text-xs font-mono">No Poster Attached</span>
                      </div>
                    )}

                    {/* Gradient Overlay */}
                    <div className="absolute inset-0 bg-gradient-to-t from-[#090910] via-transparent to-black/50" />

                    {/* Movie Status Pill */}
                    <div className="absolute top-3 left-3">
                      <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-bold uppercase border backdrop-blur-md ${statusBadge}`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${movie.movieStatus === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-gray-400'}`} />
                        {movie.movieStatus}
                      </span>
                    </div>

                    {/* Active Genres Count Badge */}
                    <div className="absolute top-3 right-3">
                      <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-purple-500/20 text-purple-300 border border-purple-500/30 backdrop-blur-md">
                        <Tag className="w-3 h-3" />
                        <span>{genreCount} {genreCount === 1 ? 'Genre' : 'Genres'}</span>
                      </span>
                    </div>

                    {/* Identifier Tag */}
                    <div className="absolute bottom-2 left-3 font-mono text-[10px] text-gray-400">
                      {movie.movieId}
                    </div>
                  </div>

                  {/* Card Content */}
                  <div className="p-5">
                    <h3 className="text-base font-bold text-white tracking-wide group-hover:text-red-400 transition-colors line-clamp-1">
                      {movie.movieTitle}
                    </h3>
                    <p className="text-xs text-gray-400 mt-2 line-clamp-2 leading-relaxed">
                      {movie.movieDescription || 'No description provided.'}
                    </p>

                    {/* Genre Tags Preview */}
                    <div className="mt-3 flex flex-wrap gap-1.5">
                      {genreNames.map((name) => (
                        <span
                          key={name}
                          className="px-2 py-0.5 rounded bg-white/[0.04] border border-white/[0.06] text-[10px] font-mono text-gray-300"
                        >
                          {name}
                        </span>
                      ))}
                    </div>
                  </div>
                </div>

                {/* Card Footer Actions */}
                <div className="p-3.5 border-t border-white/[0.06] bg-white/[0.01] flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <button
                      id={`btn-toggle-status-${movie.movieId}`}
                      data-testid={`btn-toggle-status-${movie.movieId}`}
                      onClick={() => handleToggleMovieStatus(movie)}
                      title={movie.movieStatus === 'ACTIVE' ? 'Deactivate movie' : 'Reactivate movie'}
                      className={`px-2.5 py-1.5 rounded-xl border text-xs font-medium transition-all active:scale-95 flex items-center gap-1.5 ${
                        movie.movieStatus === 'ACTIVE'
                          ? 'bg-amber-500/10 hover:bg-amber-500/20 border-amber-500/30 text-amber-300'
                          : 'bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/30 text-emerald-400'
                      }`}
                    >
                      <Power className="w-3.5 h-3.5" />
                      <span>{movie.movieStatus === 'ACTIVE' ? 'Deactivate' : 'Activate'}</span>
                    </button>
                    <span className="text-[11px] font-mono text-gray-500 hidden sm:inline">
                      {movie.posterUrls?.length || 0} Posters
                    </span>
                  </div>

                  <div className="flex items-center gap-2">
                    <button
                      id={`btn-edit-movie-${movie.movieId}`}
                      data-testid={`btn-edit-movie-${movie.movieId}`}
                      onClick={() => handleOpenEditMovie(movie)}
                      className="px-2.5 py-1.5 rounded-xl bg-blue-500/10 hover:bg-blue-500/20 border border-blue-500/30 text-xs font-medium text-blue-300 hover:text-white transition-all active:scale-95 flex items-center gap-1.5"
                    >
                      <Edit3 className="w-3.5 h-3.5" />
                      <span>Edit Movie</span>
                    </button>
                    <button
                      id={`btn-upload-poster-${movie.movieId}`}
                      data-testid={`btn-upload-poster-${movie.movieId}`}
                      onClick={() => openPosterModal(movie)}
                      aria-label={`Upload poster for ${movie.movieTitle}`}
                      className="px-2.5 py-1.5 rounded-xl bg-purple-500/10 hover:bg-purple-500/20 border border-purple-500/30 text-xs font-medium text-purple-300 hover:text-white transition-all active:scale-95 flex items-center gap-1.5"
                    >
                      <ImageIcon className="w-3.5 h-3.5" />
                      <span>Upload Poster</span>
                    </button>
                    {movie.movieStatus !== 'DELETED' && (
                      <button
                        id={`btn-delete-movie-${movie.movieId}`}
                        data-testid={`btn-delete-movie-${movie.movieId}`}
                        onClick={() => handleDeleteMovie(movie)}
                        aria-label={`Delete movie ${movie.movieTitle}`}
                        className="p-1.5 rounded-xl bg-white/[0.04] hover:bg-rose-500/20 border border-white/[0.08] hover:border-rose-500/30 text-gray-400 hover:text-rose-300 transition-all active:scale-95"
                        title="Delete movie"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    )}
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* CREATE NEW MOVIE MODAL (POST /api/movies) */}
      {isCreateModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-lg rounded-2xl bg-[#0e0e16] border border-red-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-red-600 via-rose-600 to-purple-600" />

            <div className="flex items-center justify-between mb-4">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl bg-red-500/10 border border-red-500/20 flex items-center justify-center text-red-400">
                  <Film className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-white tracking-wide">
                    Add New Movie
                  </h3>
                  <p className="text-[11px] text-gray-400 font-mono">
                    POST /api/movies • CreateMovieRequest
                  </p>
                </div>
              </div>
              <button
                onClick={() => {
                  setIsCreateModalOpen(false);
                  setSelectedCreateProjectionIds([]);
                }}
                className="text-gray-400 hover:text-white p-1 rounded-lg"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleCreateMovieSubmit} className="space-y-4">
              {createError && (
                <div className="p-3 rounded-lg bg-rose-950/40 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
                  <span>{createError}</span>
                </div>
              )}

              {/* movieTitle */}
              <div>
                <label 
                  htmlFor="movie-title-input" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Movie Title *
                </label>
                <input
                  id="movie-title-input"
                  type="text"
                  required
                  placeholder="e.g. Dune: Part Three"
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-red-500/80 font-mono"
                />
              </div>

              {/* movieDescription */}
              <div>
                <label 
                  htmlFor="movie-desc-input" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Movie Description
                </label>
                <textarea
                  id="movie-desc-input"
                  rows={3}
                  placeholder="Comprehensive synopsis and thematic description..."
                  value={newDescription}
                  onChange={(e) => setNewDescription(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-red-500/80 font-mono resize-none"
                />
              </div>

              {/* trailerUrls */}
              <div>
                <label 
                  htmlFor="movie-trailer-input" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Trailer URLs (Comma-separated)
                </label>
                <input
                  id="movie-trailer-input"
                  type="text"
                  placeholder="https://youtube.com/watch?v=..., https://..."
                  value={newTrailers}
                  onChange={(e) => setNewTrailers(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-red-500/80 font-mono"
                />
              </div>

              {/* genreIds Multi-select */}
              <div>
                <label className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5">
                  Genres (Multi-select)
                </label>
                <div className="flex flex-wrap gap-2">
                  {activeGenres.length === 0 ? (
                    <span className="text-xs text-gray-500 font-mono">No active genres found. Create one in Metadata first.</span>
                  ) : activeGenres.map((genre) => {
                    const isSelected = selectedGenres.includes(genre.id);
                    return (
                      <button
                        key={genre.id}
                        type="button"
                        onClick={() => toggleGenre(genre.id)}
                        className={`px-3 py-1.5 rounded-lg text-xs font-mono font-medium border transition-all ${
                          isSelected
                            ? 'bg-red-500/20 text-red-300 border-red-500/40 shadow-[0_0_10px_rgba(229,9,20,0.2)]'
                            : 'bg-white/[0.03] text-gray-400 border-white/[0.06] hover:bg-white/[0.06]'
                        }`}
                      >
                        {genre.name}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* projectionIds Multi-select */}
              <div>
                <label className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5">
                  Projection Formats (Multi-select)
                </label>
                <div className="flex flex-wrap gap-2">
                  {activeProjections.length === 0 ? (
                    <span className="text-xs text-gray-500 font-mono">
                      No active projection formats available. Create or activate one in Metadata first.
                    </span>
                  ) : (
                    activeProjections.map((proj) => {
                      const isSelected = selectedCreateProjectionIds.includes(proj.id);
                      return (
                        <button
                          key={proj.id}
                          type="button"
                          onClick={() => toggleCreateProjection(proj.id)}
                          className={`px-3 py-1.5 rounded-lg text-xs font-mono font-medium border transition-all ${
                            isSelected
                              ? 'bg-indigo-500/20 text-indigo-300 border-indigo-500/40 shadow-[0_0_10px_rgba(99,102,241,0.2)]'
                              : 'bg-white/[0.03] text-gray-400 border-white/[0.06] hover:bg-white/[0.06]'
                          }`}
                        >
                          {proj.name}
                        </button>
                      );
                    })
                  )}
                </div>
              </div>

              {/* Actions */}
              <div className="flex items-center justify-end gap-3 pt-4 border-t border-white/[0.08]">
                <button
                  type="button"
                  onClick={() => {
                    setIsCreateModalOpen(false);
                    setSelectedCreateProjectionIds([]);
                  }}
                  disabled={isSubmittingMovie}
                  className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isSubmittingMovie}
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:to-purple-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(229,9,20,0.35)] disabled:opacity-50 flex items-center gap-1.5"
                >
                  {isSubmittingMovie ? (
                    <>
                      <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                      <span>Creating Movie...</span>
                    </>
                  ) : (
                    <>
                      <Plus className="w-3.5 h-3.5" />
                      <span>Create Movie</span>
                    </>
                  )}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* POSTER MANAGEMENT MODAL (POST /api/movies/{movieId}/posters) */}
      {posterTargetMovie && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-lg rounded-2xl bg-[#0e0e16] border border-purple-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-purple-600 via-rose-600 to-red-600" />

            <div className="flex items-center justify-between mb-4">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl bg-purple-500/10 border border-purple-500/20 flex items-center justify-center text-purple-400">
                  <ImageIcon className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-white tracking-wide">
                    Poster Management
                  </h3>
                  <p className="text-[11px] text-gray-400 font-mono truncate max-w-xs">
                    {posterTargetMovie.movieId} • {posterTargetMovie.movieTitle}
                  </p>
                </div>
              </div>
              <button
                onClick={() => setPosterTargetMovie(null)}
                className="text-gray-400 hover:text-white p-1 rounded-lg"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {posterError && (
              <div className="mb-4 p-3 rounded-lg bg-rose-950/40 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
                <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
                <span>{posterError}</span>
              </div>
            )}

            {/* Drag & Drop Upload Zone (multipart/form-data) */}
            <div
              onDragEnter={handleDrag}
              onDragLeave={handleDrag}
              onDragOver={handleDrag}
              onDrop={handleDrop}
              className={`p-6 border-2 border-dashed rounded-xl flex flex-col items-center justify-center text-center transition-all ${
                dragActive
                  ? 'border-purple-500 bg-purple-500/10'
                  : 'border-white/[0.1] bg-[#07070c] hover:border-purple-500/50'
              }`}
            >
              <FileUp className="w-8 h-8 text-purple-400 mb-2 opacity-80" />
              <p className="text-xs font-semibold text-white">
                Drag and drop your poster image here
              </p>
              <p className="text-[10px] text-gray-400 mt-1 font-mono">
                JPEG, PNG • Max file size: 5MB
              </p>

              {/* Native File Input Trigger */}
              <label 
                htmlFor="poster-file-input"
                className="mt-4 px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] border border-white/[0.1] text-xs font-medium text-purple-300 hover:text-white cursor-pointer transition-all active:scale-95 inline-flex items-center gap-2"
              >
                <Upload className="w-3.5 h-3.5" />
                <span>Browse Files</span>
              </label>
              <input
                id="poster-file-input"
                type="file"
                accept="image/jpeg,image/png"
                disabled={isUploadingPoster}
                onChange={(e) => {
                  if (e.target.files && e.target.files[0]) {
                    handlePosterUpload(e.target.files[0]);
                  }
                }}
                className="hidden"
              />

              {isUploadingPoster && (
                <div className="mt-4 flex items-center gap-2 text-xs font-mono text-purple-300">
                  <span className="w-3.5 h-3.5 border-2 border-purple-400/20 border-t-purple-400 rounded-full animate-spin" />
                  <span>Uploading to Cloudinary storage...</span>
                </div>
              )}
            </div>

            {/* Existing Posters Gallery (Thumbnails) */}
            <div className="mt-6">
              <h4 className="text-xs font-semibold uppercase tracking-wider text-gray-300 mb-2.5 flex items-center justify-between">
                <span>Attached Posters</span>
                <span className="font-mono text-gray-500 text-[11px]">
                  {posterTargetMovie.posterUrls?.length || 0} active
                </span>
              </h4>

              {posterRecords.length > 0 ? (
                <div className="grid grid-cols-3 sm:grid-cols-4 gap-2.5 max-h-40 overflow-y-auto pr-1">
                  {posterRecords.map((poster, index) => (
                    <div
                      key={poster.posterId || index}
                      className="relative rounded-lg overflow-hidden border border-white/[0.1] aspect-[2/3] bg-[#050508] group"
                    >
                      <img
                        src={poster.posterUrl}
                        alt={`Poster thumbnail ${index + 1}`}
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                        onError={(e) => {
                          e.target.style.display = 'none';
                        }}
                      />
                      <button
                        type="button"
                        aria-label={`Delete poster ${poster.posterId}`}
                        onClick={() => handleDeletePoster(poster.posterId, poster.posterUrl)}
                        className="absolute top-1.5 right-1.5 p-1 rounded bg-rose-600/80 hover:bg-rose-500 text-white opacity-0 group-hover:opacity-100 transition-opacity"
                      >
                        <Trash2 className="w-3 h-3" />
                      </button>
                    </div>
                  ))}
                </div>
              ) : posterTargetMovie.posterUrls && posterTargetMovie.posterUrls.length > 0 ? (
                <div className="grid grid-cols-3 sm:grid-cols-4 gap-2.5 max-h-40 overflow-y-auto pr-1">
                  {posterTargetMovie.posterUrls.map((url, index) => (
                    <div
                      key={index}
                      className="relative rounded-lg overflow-hidden border border-white/[0.1] aspect-[2/3] bg-[#050508] group"
                    >
                      <img
                        src={url}
                        alt={`Poster thumbnail ${index + 1}`}
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                        onError={(e) => {
                          e.target.style.display = 'none';
                        }}
                      />
                      <div className="absolute inset-0 bg-black/40 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center">
                        <span className="text-[10px] font-mono text-white bg-black/60 px-1.5 py-0.5 rounded">
                          #{index + 1}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              ) : (
                <div className="p-4 rounded-lg bg-white/[0.02] border border-white/[0.05] text-center text-[11px] font-mono text-gray-500">
                  No posters attached yet. Upload the first key art above.
                </div>
              )}
            </div>

            {/* Modal Footer */}
            <div className="mt-6 pt-3 border-t border-white/[0.08] flex items-center justify-end">
              <button
                type="button"
                onClick={() => setPosterTargetMovie(null)}
                className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* EDIT MOVIE MODAL (PUT /api/movies/{movieId} & Projections Sync) */}
      {editTargetMovie && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-lg rounded-2xl bg-[#0e0e16] border border-blue-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden max-h-[90vh] flex flex-col">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-blue-600 via-indigo-600 to-purple-600" />

            <div className="flex items-center justify-between mb-4 shrink-0">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl bg-blue-500/10 border border-blue-500/20 flex items-center justify-center text-blue-400">
                  <Edit3 className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-white tracking-wide">
                    Edit Movie Details & Formats
                  </h3>
                  <p className="text-[11px] text-gray-400 font-mono">
                    PUT /api/movies/{editTargetMovie.movieId} • UpdateMovieRequest
                  </p>
                </div>
              </div>
              <button
                onClick={() => setEditTargetMovie(null)}
                className="text-gray-400 hover:text-white p-1 rounded-lg"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleSaveMovieEdit} className="space-y-4 overflow-y-auto pr-1">
              {editError && (
                <div className="p-3 rounded-lg bg-rose-950/40 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
                  <span>{editError}</span>
                </div>
              )}

              {/* movieTitle */}
              <div>
                <label 
                  htmlFor="edit-movie-title" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Movie Title *
                </label>
                <input
                  id="edit-movie-title"
                  type="text"
                  required
                  placeholder="e.g. Dune: Part Three"
                  value={editTitle}
                  onChange={(e) => setEditTitle(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-blue-500/80 font-mono"
                />
              </div>

              {/* movieDescription */}
              <div>
                <label 
                  htmlFor="edit-movie-description" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Movie Description
                </label>
                <textarea
                  id="edit-movie-description"
                  rows={3}
                  placeholder="Comprehensive synopsis and thematic description..."
                  value={editDescription}
                  onChange={(e) => setEditDescription(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-blue-500/80 font-mono resize-none"
                />
              </div>

              {/* trailerUrls */}
              <div>
                <label 
                  htmlFor="edit-movie-trailers" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Trailer URLs (Comma-separated)
                </label>
                <input
                  id="edit-movie-trailers"
                  type="text"
                  placeholder="https://youtube.com/watch?v=..., https://..."
                  value={editTrailers}
                  onChange={(e) => setEditTrailers(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-blue-500/80 font-mono"
                />
              </div>

              {/* genreIds Multi-select */}
              <div>
                <label className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5">
                  Genres (Multi-select)
                </label>
                <div className="flex flex-wrap gap-2">
                  {activeGenres.length === 0 ? (
                    <span className="text-xs text-gray-500 font-mono">No active genres found.</span>
                  ) : activeGenres.map((genre) => {
                    const isSelected = editSelectedGenres.includes(genre.id);
                    return (
                      <button
                        key={genre.id}
                        type="button"
                        onClick={() => toggleEditGenre(genre.id)}
                        className={`px-3 py-1.5 rounded-lg text-xs font-mono font-medium border transition-all ${
                          isSelected
                            ? 'bg-blue-500/20 text-blue-300 border-blue-500/40 shadow-[0_0_10px_rgba(59,130,246,0.2)]'
                            : 'bg-white/[0.03] text-gray-400 border-white/[0.06] hover:bg-white/[0.06]'
                        }`}
                      >
                        {genre.name}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* projectionIds Multi-select */}
              <div>
                <div className="flex items-center justify-between mb-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wider text-gray-300">
                    Projection Formats (Sync to Movie)
                  </label>
                  {isLoadingEditData && (
                    <span className="text-[10px] font-mono text-blue-400 flex items-center gap-1">
                      <RefreshCw className="w-3 h-3 animate-spin" /> Loading linked formats...
                    </span>
                  )}
                </div>
                <div className="flex flex-wrap gap-2">
                  {activeProjections.length === 0 ? (
                    <span className="text-xs text-gray-500 font-mono">No active projection formats available.</span>
                  ) : activeProjections.map((proj) => {
                    const isSelected = editSelectedProjections.includes(proj.id);
                    return (
                      <button
                        key={proj.id}
                        type="button"
                        onClick={() => toggleEditProjection(proj.id)}
                        className={`px-3 py-1.5 rounded-lg text-xs font-mono font-medium border transition-all ${
                          isSelected
                            ? 'bg-indigo-500/20 text-indigo-300 border-indigo-500/40 shadow-[0_0_10px_rgba(99,102,241,0.2)]'
                            : 'bg-white/[0.03] text-gray-400 border-white/[0.06] hover:bg-white/[0.06]'
                        }`}
                      >
                        {proj.name}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Actions */}
              <div className="flex items-center justify-end gap-3 pt-4 border-t border-white/[0.08]">
                <button
                  type="button"
                  onClick={() => setEditTargetMovie(null)}
                  disabled={isSubmittingEdit}
                  className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
                >
                  Cancel
                </button>
                <button
                  id="btn-save-movie-edit"
                  type="submit"
                  disabled={isSubmittingEdit || isLoadingEditData}
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 via-indigo-600 to-purple-600 hover:from-blue-500 hover:to-purple-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(59,130,246,0.35)] disabled:opacity-50 flex items-center gap-1.5"
                >
                  {isSubmittingEdit ? (
                    <>
                      <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                      <span>Saving Changes...</span>
                    </>
                  ) : (
                    <>
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      <span>Save Changes</span>
                    </>
                  )}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default MasterMovieCatalog;
