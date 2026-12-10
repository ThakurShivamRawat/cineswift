import React, { useState, useMemo, useEffect, useCallback } from 'react';
import { 
  Database, 
  Plus, 
  Search, 
  Edit3, 
  Power, 
  CheckCircle2, 
  XCircle, 
  Layers, 
  Languages, 
  Award, 
  MonitorPlay, 
  Calendar, 
  Clock, 
  Film, 
  X, 
  Check, 
  AlertCircle,
  Tag,
  RefreshCw
} from 'lucide-react';
import { metadataApi, movieApi } from '../services/api';

export const MetadataAndReleases = ({ triggerToast }) => {
  const [activeTab, setActiveTab] = useState('genres'); // 'genres', 'languages', 'certificates', 'formats', 'releases'
  
  // Datasets state
  const [genres, setGenres] = useState([]);
  const [languages, setLanguages] = useState([]);
  const [certificates, setCertificates] = useState([]);
  const [formats, setFormats] = useState([]);
  const [releases, setReleases] = useState([]);
  const [availableMovies, setAvailableMovies] = useState([]);
  const [isLoading, setIsLoading] = useState(false);

  // Search filter
  const [searchQuery, setSearchQuery] = useState('');

  // Metadata CRUD Modal State (for Genres, Languages, Certificates, Formats)
  const [metaModal, setMetaModal] = useState({
    isOpen: false,
    mode: 'add', // 'add' | 'edit'
    type: 'Genre', // 'Genre' | 'Language' | 'Certificate' | 'Format'
    targetId: null,
    name: '',
    extra: ''
  });

  // Movie Release Modal State
  const [isReleaseModalOpen, setIsReleaseModalOpen] = useState(false);
  const [newReleaseMovieId, setNewReleaseMovieId] = useState('');
  const [newReleaseLangId, setNewReleaseLangId] = useState('');
  const [newReleaseCertId, setNewReleaseCertId] = useState('');
  const [newReleaseDuration, setNewReleaseDuration] = useState(135);
  const [newReleaseDate, setNewReleaseDate] = useState('2026-12-01');
  const [releaseError, setReleaseError] = useState('');

  const fetchAllMetadata = useCallback(async () => {
    setIsLoading(true);
    try {
      const [gRes, lRes, cRes, pRes, mRes] = await Promise.allSettled([
        metadataApi.getGenres(),
        metadataApi.getLanguages(),
        metadataApi.getCertificates(),
        metadataApi.getProjections(),
        movieApi.getMovies({ page: 0, size: 50 }),
      ]);

      if (gRes.status === 'fulfilled') {
        const rawGenres = Array.isArray(gRes.value) ? gRes.value : (gRes.value?.content || []);
        setGenres(rawGenres.map(g => ({
          id: g.genreId || g.id,
          name: g.genreName || g.name || 'Unnamed Genre',
          status: g.genreStatus || g.status || 'ACTIVE'
        })));
      }

      if (lRes.status === 'fulfilled') {
        const rawLangs = Array.isArray(lRes.value) ? lRes.value : (lRes.value?.content || []);
        setLanguages(rawLangs.map(l => {
          const lName = l.languageName || l.name || 'English';
          return {
            id: l.languageId || l.id,
            name: lName,
            code: lName.substring(0, 2).toUpperCase(),
            status: l.languageStatus || l.status || 'ACTIVE'
          };
        }));
      }

      if (cRes.status === 'fulfilled') {
        const rawCerts = Array.isArray(cRes.value) ? cRes.value : (cRes.value?.content || []);
        setCertificates(rawCerts.map(c => ({
          id: c.certificateId || c.id,
          name: c.certificateSymbol || c.name || 'UA',
          description: c.certificateDescription || c.description || 'CBFC Certified Exhibition',
          status: c.certificateStatus || c.status || 'ACTIVE'
        })));
      }

      if (pRes.status === 'fulfilled') {
        const rawFormats = Array.isArray(pRes.value) ? pRes.value : (pRes.value?.content || []);
        setFormats(rawFormats.map(p => {
          const pName = p.projectionName || p.formatName || p.name || 'Standard Digital';
          return {
            id: p.projectionId || p.id,
            name: pName,
            spec: pName || 'Standard Digital Exhibition',
            status: p.projectionStatus || p.status || 'ACTIVE'
          };
        }));
      }

      let moviesList = [];
      if (mRes.status === 'fulfilled') {
        const rawMovies = mRes.value?.content || (Array.isArray(mRes.value) ? mRes.value : []);
        moviesList = rawMovies.map(m => ({ id: m.movieId || m.id, title: m.movieTitle || 'Untitled Movie' }));
        setAvailableMovies(moviesList);
      }

      // Fetch movie releases for each movie
      if (moviesList.length > 0) {
        const releasePromises = moviesList.map(async (mv) => {
          try {
            const rels = await metadataApi.getMovieReleases(mv.id);
            const rawRels = Array.isArray(rels) ? rels : (rels?.content || []);
            return rawRels.map(r => ({
              releaseId: r.movieReleaseId || r.id,
              movieId: r.movieId || mv.id,
              movieTitle: mv.title,
              languageId: r.language?.languageId,
              languageName: r.language?.languageName || 'Standard',
              certificateId: r.certificate?.certificateId,
              certificateName: r.certificate?.certificateSymbol || 'UA',
              movieDuration: r.movieDuration || 120,
              releaseDate: r.releaseDate || 'Now Showing',
              status: r.releaseStatus || 'ACTIVE'
            }));
          } catch {
            return [];
          }
        });
        const nested = await Promise.all(releasePromises);
        setReleases(nested.flat());
      }
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Metadata Sync Error',
        message: err.message || 'Failed to synchronize platform metadata'
      });
    } finally {
      setIsLoading(false);
    }
  }, [triggerToast]);

  useEffect(() => {
    fetchAllMetadata();
  }, [fetchAllMetadata]);

  // Set default selection when movies/languages/certificates load
  useEffect(() => {
    if (availableMovies.length > 0 && !newReleaseMovieId) {
      setNewReleaseMovieId(availableMovies[0].id);
    }
  }, [availableMovies, newReleaseMovieId]);

  useEffect(() => {
    if (languages.length > 0 && !newReleaseLangId) {
      setNewReleaseLangId(languages[0].id);
    }
  }, [languages, newReleaseLangId]);

  useEffect(() => {
    if (certificates.length > 0 && !newReleaseCertId) {
      setNewReleaseCertId(certificates[0].id);
    }
  }, [certificates, newReleaseCertId]);

  // -------------------------------------------------------------
  // METADATA CRUD HANDLERS
  // -------------------------------------------------------------
  const handleOpenAddMeta = (type) => {
    setMetaModal({
      isOpen: true,
      mode: 'add',
      type,
      targetId: null,
      name: '',
      extra: ''
    });
  };

  const handleOpenEditMeta = (type, item) => {
    setMetaModal({
      isOpen: true,
      mode: 'edit',
      type,
      targetId: item.id,
      name: item.name,
      extra: item.code || item.description || item.spec || ''
    });
  };

  const handleSaveMeta = async (e) => {
    e.preventDefault();
    if (!metaModal.name.trim()) return;

    const trimmedName = metaModal.name.trim();
    const trimmedExtra = metaModal.extra.trim();

    try {
      if (metaModal.type === 'Genre') {
        if (metaModal.mode === 'add') {
          await metadataApi.createGenre(trimmedName);
          triggerToast?.({
            type: 'success',
            title: 'Genre Created',
            message: `Genre "${trimmedName}" created successfully.`
          });
        } else {
          await metadataApi.updateGenre(metaModal.targetId, trimmedName);
          triggerToast?.({
            type: 'success',
            title: 'Genre Updated',
            message: `Genre updated to "${trimmedName}".`
          });
        }
      } else if (metaModal.type === 'Language') {
        if (metaModal.mode === 'add') {
          await metadataApi.createLanguage(trimmedName);
          triggerToast?.({
            type: 'success',
            title: 'Language Created',
            message: `Language "${trimmedName}" created successfully.`
          });
        } else {
          await metadataApi.updateLanguage(metaModal.targetId, trimmedName);
          triggerToast?.({
            type: 'success',
            title: 'Language Updated',
            message: `Language updated to "${trimmedName}".`
          });
        }
      } else if (metaModal.type === 'Certificate') {
        if (metaModal.mode === 'add') {
          await metadataApi.createCertificate({
            certificateSymbol: trimmedName,
            certificateDescription: trimmedExtra || 'CBFC Certified Exhibition'
          });
          triggerToast?.({
            type: 'success',
            title: 'Certificate Created',
            message: `Certificate "${trimmedName}" created successfully.`
          });
        } else {
          await metadataApi.updateCertificate(metaModal.targetId, {
            certificateSymbol: trimmedName,
            certificateDescription: trimmedExtra || 'CBFC Certified Exhibition'
          });
          triggerToast?.({
            type: 'success',
            title: 'Certificate Updated',
            message: `Certificate updated to "${trimmedName}".`
          });
        }
      } else if (metaModal.type === 'Format') {
        if (metaModal.mode === 'add') {
          await metadataApi.createProjection(trimmedName);
          triggerToast?.({
            type: 'success',
            title: 'Format Created',
            message: `Projection format "${trimmedName}" created successfully.`
          });
        } else {
          await metadataApi.updateProjection(metaModal.targetId, trimmedName);
          triggerToast?.({
            type: 'success',
            title: 'Format Updated',
            message: `Projection format updated to "${trimmedName}".`
          });
        }
      }

      await fetchAllMetadata();
      setMetaModal({ isOpen: false, mode: 'add', type: 'Genre', targetId: null, name: '', extra: '' });
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Operation Failed',
        message: err.message || `Failed to save ${metaModal.type}.`
      });
    }
  };

  const handleToggleStatus = async (type, item) => {
    try {
      if (type === 'Genre') {
        if (item.status === 'ACTIVE') await metadataApi.deactivateGenre(item.id);
        else await metadataApi.reactivateGenre(item.id);
      } else if (type === 'Language') {
        if (item.status === 'ACTIVE') await metadataApi.deactivateLanguage(item.id);
        else await metadataApi.reactivateLanguage(item.id);
      } else if (type === 'Certificate') {
        if (item.status === 'ACTIVE') await metadataApi.deactivateCertificate(item.id);
        else await metadataApi.reactivateCertificate(item.id);
      } else if (type === 'Format') {
        if (item.status === 'ACTIVE') await metadataApi.deactivateProjection(item.id);
        else await metadataApi.reactivateProjection(item.id);
      } else if (type === 'Release') {
        if (item.status === 'ACTIVE') await metadataApi.deactivateMovieRelease(item.movieId, item.releaseId);
        else await metadataApi.reactivateMovieRelease(item.movieId, item.releaseId);
      }

      await fetchAllMetadata();
      const nextStatus = item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
      const label = item.name || (type === 'Release' ? `Release #${item.releaseId}` : type);
      triggerToast?.({
        type: nextStatus === 'ACTIVE' ? 'success' : 'warning',
        title: `${type} Status Updated`,
        message: `${type} "${label}" is now ${nextStatus}.`
      });
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Status Update Failed',
        message: err.message || `Could not toggle status for ${item.name || item.releaseId}`
      });
    }
  };

  // -------------------------------------------------------------
  // MOVIE RELEASE HANDLER (POST /api/movies/{movieId}/releases)
  // -------------------------------------------------------------
  const handleCreateRelease = async (e) => {
    e.preventDefault();
    if (!newReleaseMovieId || !newReleaseLangId || !newReleaseCertId || !newReleaseDate) {
      setReleaseError('Please fill all mandatory release fields.');
      return;
    }

    setReleaseError('');

    try {
      await metadataApi.createMovieRelease(newReleaseMovieId, {
        languageId: Number(newReleaseLangId),
        certificateId: Number(newReleaseCertId),
        movieDuration: Number(newReleaseDuration) || 120,
        releaseDate: newReleaseDate
      });

      await fetchAllMetadata();

      triggerToast?.({
        type: 'success',
        title: 'Release Scheduled',
        message: 'Release created successfully.'
      });

      setIsReleaseModalOpen(false);
    } catch (err) {
      setReleaseError(err.message || 'Failed to create release.');
      triggerToast?.({
        type: 'error',
        title: 'Release Creation Failed',
        message: err.message || 'Could not schedule release in backend.'
      });
    }
  };

  // Filtered metadata with strict safe chaining to avoid any runtime TypeError
  const filteredGenres = useMemo(() => {
    const q = (searchQuery || '').toLowerCase().trim();
    return (genres || []).filter(g => String(g?.name || '').toLowerCase().includes(q));
  }, [genres, searchQuery]);

  const filteredLanguages = useMemo(() => {
    const q = (searchQuery || '').toLowerCase().trim();
    return (languages || []).filter(l => 
      String(l?.name || '').toLowerCase().includes(q) || 
      String(l?.code || '').toLowerCase().includes(q)
    );
  }, [languages, searchQuery]);

  const filteredCertificates = useMemo(() => {
    const q = (searchQuery || '').toLowerCase().trim();
    return (certificates || []).filter(c => 
      String(c?.name || '').toLowerCase().includes(q) || 
      String(c?.description || '').toLowerCase().includes(q)
    );
  }, [certificates, searchQuery]);

  const filteredFormats = useMemo(() => {
    const q = (searchQuery || '').toLowerCase().trim();
    return (formats || []).filter(f => 
      String(f?.name || '').toLowerCase().includes(q) || 
      String(f?.spec || '').toLowerCase().includes(q)
    );
  }, [formats, searchQuery]);

  const filteredReleases = useMemo(() => {
    const q = (searchQuery || '').toLowerCase().trim();
    return (releases || []).filter(r => 
      String(r?.movieTitle || '').toLowerCase().includes(q) ||
      String(r?.languageName || '').toLowerCase().includes(q) ||
      String(r?.certificateName || '').toLowerCase().includes(q) ||
      String(r?.releaseId || '').toLowerCase().includes(q)
    );
  }, [releases, searchQuery]);

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="p-6 rounded-2xl bg-[#090910]/90 border border-white/[0.08] backdrop-blur-xl shadow-xl flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full bg-purple-500/10 border border-purple-500/20 text-[10px] font-mono uppercase text-purple-300 font-semibold mb-2">
            <Database className="w-3.5 h-3.5" />
            <span>Metadata & DCP Releases • Central Registry</span>
          </div>
          <h2 className="text-xl sm:text-2xl font-bold tracking-tight text-white flex items-center gap-2.5">
            Metadata & Releases Manager
          </h2>
          <p className="text-xs text-gray-400 mt-1">
            Global catalog categorization, language audio mappings, CBFC censorship ratings, and theatrical release schedules.
          </p>
        </div>

        {/* Tab-Context Action CTA */}
        <div>
          {activeTab === 'genres' && (
            <button
              onClick={() => handleOpenAddMeta('Genre')}
              className="px-4 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.3)] transition-all flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              <span>+ Add Genre</span>
            </button>
          )}
          {activeTab === 'languages' && (
            <button
              onClick={() => handleOpenAddMeta('Language')}
              className="px-4 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.3)] transition-all flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              <span>+ Add Language</span>
            </button>
          )}
          {activeTab === 'certificates' && (
            <button
              onClick={() => handleOpenAddMeta('Certificate')}
              className="px-4 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.3)] transition-all flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              <span>+ Add Certificate</span>
            </button>
          )}
          {activeTab === 'formats' && (
            <button
              onClick={() => handleOpenAddMeta('Format')}
              className="px-4 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.3)] transition-all flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              <span>+ Add Format</span>
            </button>
          )}
          {activeTab === 'releases' && (
            <button
              onClick={() => setIsReleaseModalOpen(true)}
              className="px-4 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.3)] transition-all flex items-center gap-2"
            >
              <Plus className="w-4 h-4" />
              <span>+ Add Movie Release</span>
            </button>
          )}
        </div>
      </div>

      {/* Clean Tabbed Navigation Bar */}
      <div className="flex flex-wrap items-center gap-2 p-1.5 rounded-2xl bg-[#090910]/85 border border-white/[0.08] backdrop-blur-xl">
        {[
          { id: 'genres', label: 'Genres', icon: Layers, count: genres.length },
          { id: 'languages', label: 'Languages', icon: Languages, count: languages.length },
          { id: 'certificates', label: 'Certificates', icon: Award, count: certificates.length },
          { id: 'formats', label: 'Formats', icon: MonitorPlay, count: formats.length },
          { id: 'releases', label: 'Releases', icon: Calendar, count: releases.length }
        ].map((tab) => {
          const Icon = tab.icon;
          const isActive = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              onClick={() => {
                setActiveTab(tab.id);
                setSearchQuery('');
              }}
              className={`flex items-center gap-2 px-4 py-2.5 rounded-xl text-xs font-semibold transition-all duration-200 ${
                isActive
                  ? 'bg-gradient-to-r from-red-600/30 via-purple-600/25 to-red-600/10 text-white border border-red-500/40 shadow-[0_0_15px_rgba(229,9,20,0.15)]'
                  : 'text-gray-400 hover:text-gray-200 hover:bg-white/[0.04] border border-transparent'
              }`}
            >
              <Icon className={`w-4 h-4 ${isActive ? 'text-red-400' : 'text-gray-500'}`} />
              <span>{tab.label}</span>
              <span className={`px-1.5 py-0.5 rounded text-[10px] font-mono ${isActive ? 'bg-red-500/30 text-white' : 'bg-white/[0.05] text-gray-500'}`}>
                {tab.count}
              </span>
            </button>
          );
        })}

        {/* Global Tab Search Input */}
        <div className="ml-auto relative w-full sm:w-64 pr-1">
          <Search className="w-3.5 h-3.5 text-gray-500 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            placeholder={`Filter ${activeTab}...`}
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-8 pr-3 py-1.5 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-500 focus:outline-none focus:border-purple-500/80 font-mono"
          />
        </div>
      </div>

      {/* TAB CONTENT: GENRES TABLE */}
      {activeTab === 'genres' && (
        <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                  <th className="py-3.5 px-5 font-semibold">ID</th>
                  <th className="py-3.5 px-5 font-semibold">Genre Name</th>
                  <th className="py-3.5 px-5 font-semibold">Status</th>
                  <th className="py-3.5 px-5 font-semibold text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.04]">
                {filteredGenres.map((genre) => (
                  <tr key={genre.id} className="hover:bg-white/[0.02] transition-colors">
                    <td className="py-3.5 px-5 font-mono text-gray-500 font-medium">#{genre.id}</td>
                    <td className="py-3.5 px-5 font-semibold text-white tracking-wide">{genre.name}</td>
                    <td className="py-3.5 px-5">
                      <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
                        genre.status === 'ACTIVE' 
                          ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30' 
                          : 'bg-gray-500/15 text-gray-400 border-gray-500/30'
                      }`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${genre.status === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-gray-400'}`} />
                        {genre.status}
                      </span>
                    </td>
                    <td className="py-3.5 px-5 text-right">
                      <div className="inline-flex items-center gap-2 justify-end">
                        <button
                          onClick={() => handleOpenEditMeta('Genre', genre)}
                          aria-label={`Edit ${genre.name}`}
                          className="px-2.5 py-1 rounded-lg bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.08] text-[11px] font-medium text-gray-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                        >
                          <Edit3 className="w-3 h-3" />
                          <span>Edit</span>
                        </button>
                        <button
                          onClick={() => handleToggleStatus('Genre', genre)}
                          aria-label={`Toggle status for ${genre.name}`}
                          className={`px-2.5 py-1 rounded-lg border text-[11px] font-medium transition-all active:scale-95 flex items-center gap-1 ${
                            genre.status === 'ACTIVE'
                              ? 'bg-rose-500/10 hover:bg-rose-500/20 border-rose-500/30 text-rose-300 hover:text-white'
                              : 'bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/30 text-emerald-300 hover:text-white'
                          }`}
                        >
                          <Power className="w-3 h-3" />
                          <span>{genre.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'}</span>
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB CONTENT: LANGUAGES TABLE */}
      {activeTab === 'languages' && (
        <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                  <th className="py-3.5 px-5 font-semibold">ID</th>
                  <th className="py-3.5 px-5 font-semibold">Language</th>
                  <th className="py-3.5 px-5 font-semibold">ISO Code</th>
                  <th className="py-3.5 px-5 font-semibold">Status</th>
                  <th className="py-3.5 px-5 font-semibold text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.04]">
                {filteredLanguages.map((lang) => (
                  <tr key={lang.id} className="hover:bg-white/[0.02] transition-colors">
                    <td className="py-3.5 px-5 font-mono text-gray-500 font-medium">#{lang.id}</td>
                    <td className="py-3.5 px-5 font-semibold text-white tracking-wide">{lang.name}</td>
                    <td className="py-3.5 px-5 font-mono text-purple-300">{lang.code}</td>
                    <td className="py-3.5 px-5">
                      <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
                        lang.status === 'ACTIVE' 
                          ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30' 
                          : 'bg-gray-500/15 text-gray-400 border-gray-500/30'
                      }`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${lang.status === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-gray-400'}`} />
                        {lang.status}
                      </span>
                    </td>
                    <td className="py-3.5 px-5 text-right">
                      <div className="inline-flex items-center gap-2 justify-end">
                        <button
                          onClick={() => handleOpenEditMeta('Language', lang)}
                          className="px-2.5 py-1 rounded-lg bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.08] text-[11px] font-medium text-gray-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                        >
                          <Edit3 className="w-3 h-3" />
                          <span>Edit</span>
                        </button>
                        <button
                          onClick={() => handleToggleStatus('Language', lang)}
                          className={`px-2.5 py-1 rounded-lg border text-[11px] font-medium transition-all active:scale-95 flex items-center gap-1 ${
                            lang.status === 'ACTIVE'
                              ? 'bg-rose-500/10 hover:bg-rose-500/20 border-rose-500/30 text-rose-300 hover:text-white'
                              : 'bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/30 text-emerald-300 hover:text-white'
                          }`}
                        >
                          <Power className="w-3 h-3" />
                          <span>{lang.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'}</span>
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB CONTENT: CERTIFICATES TABLE */}
      {activeTab === 'certificates' && (
        <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                  <th className="py-3.5 px-5 font-semibold">ID</th>
                  <th className="py-3.5 px-5 font-semibold">Rating / Certificate</th>
                  <th className="py-3.5 px-5 font-semibold">Audience Description</th>
                  <th className="py-3.5 px-5 font-semibold">Status</th>
                  <th className="py-3.5 px-5 font-semibold text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.04]">
                {filteredCertificates.map((cert) => (
                  <tr key={cert.id} className="hover:bg-white/[0.02] transition-colors">
                    <td className="py-3.5 px-5 font-mono text-gray-500 font-medium">#{cert.id}</td>
                    <td className="py-3.5 px-5">
                      <span className="px-2.5 py-1 rounded bg-red-500/15 border border-red-500/30 font-bold text-red-300 font-mono">
                        {cert.name}
                      </span>
                    </td>
                    <td className="py-3.5 px-5 text-gray-300">{cert.description}</td>
                    <td className="py-3.5 px-5">
                      <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
                        cert.status === 'ACTIVE' 
                          ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30' 
                          : 'bg-gray-500/15 text-gray-400 border-gray-500/30'
                      }`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${cert.status === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-gray-400'}`} />
                        {cert.status}
                      </span>
                    </td>
                    <td className="py-3.5 px-5 text-right">
                      <div className="inline-flex items-center gap-2 justify-end">
                        <button
                          onClick={() => handleOpenEditMeta('Certificate', cert)}
                          className="px-2.5 py-1 rounded-lg bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.08] text-[11px] font-medium text-gray-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                        >
                          <Edit3 className="w-3 h-3" />
                          <span>Edit</span>
                        </button>
                        <button
                          onClick={() => handleToggleStatus('Certificate', cert)}
                          className={`px-2.5 py-1 rounded-lg border text-[11px] font-medium transition-all active:scale-95 flex items-center gap-1 ${
                            cert.status === 'ACTIVE'
                              ? 'bg-rose-500/10 hover:bg-rose-500/20 border-rose-500/30 text-rose-300 hover:text-white'
                              : 'bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/30 text-emerald-300 hover:text-white'
                          }`}
                        >
                          <Power className="w-3 h-3" />
                          <span>{cert.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'}</span>
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB CONTENT: PROJECTION FORMATS TABLE */}
      {activeTab === 'formats' && (
        <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                  <th className="py-3.5 px-5 font-semibold">ID</th>
                  <th className="py-3.5 px-5 font-semibold">Format Name</th>
                  <th className="py-3.5 px-5 font-semibold">Technical Specification</th>
                  <th className="py-3.5 px-5 font-semibold">Status</th>
                  <th className="py-3.5 px-5 font-semibold text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.04]">
                {filteredFormats.map((format) => (
                  <tr key={format.id} className="hover:bg-white/[0.02] transition-colors">
                    <td className="py-3.5 px-5 font-mono text-gray-500 font-medium">#{format.id}</td>
                    <td className="py-3.5 px-5 font-semibold text-white tracking-wide">{format.name}</td>
                    <td className="py-3.5 px-5 font-mono text-purple-300">{format.spec}</td>
                    <td className="py-3.5 px-5">
                      <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
                        format.status === 'ACTIVE' 
                          ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30' 
                          : 'bg-gray-500/15 text-gray-400 border-gray-500/30'
                      }`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${format.status === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-gray-400'}`} />
                        {format.status}
                      </span>
                    </td>
                    <td className="py-3.5 px-5 text-right">
                      <div className="inline-flex items-center gap-2 justify-end">
                        <button
                          onClick={() => handleOpenEditMeta('Format', format)}
                          className="px-2.5 py-1 rounded-lg bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.08] text-[11px] font-medium text-gray-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                        >
                          <Edit3 className="w-3 h-3" />
                          <span>Edit</span>
                        </button>
                        <button
                          onClick={() => handleToggleStatus('Format', format)}
                          className={`px-2.5 py-1 rounded-lg border text-[11px] font-medium transition-all active:scale-95 flex items-center gap-1 ${
                            format.status === 'ACTIVE'
                              ? 'bg-rose-500/10 hover:bg-rose-500/20 border-rose-500/30 text-rose-300 hover:text-white'
                              : 'bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/30 text-emerald-300 hover:text-white'
                          }`}
                        >
                          <Power className="w-3 h-3" />
                          <span>{format.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'}</span>
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB CONTENT: MOVIE RELEASES TABLE */}
      {activeTab === 'releases' && (
        <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                  <th className="py-3.5 px-5 font-semibold">Release ID</th>
                  <th className="py-3.5 px-5 font-semibold">Movie Title</th>
                  <th className="py-3.5 px-5 font-semibold">Language</th>
                  <th className="py-3.5 px-5 font-semibold">Certificate</th>
                  <th className="py-3.5 px-5 font-semibold">Duration</th>
                  <th className="py-3.5 px-5 font-semibold">Release Date</th>
                  <th className="py-3.5 px-5 font-semibold text-right">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.04]">
                {filteredReleases.length === 0 ? (
                  <tr>
                    <td colSpan="7" className="py-8 text-center text-gray-500 font-mono">
                      No movie releases found matching criteria.
                    </td>
                  </tr>
                ) : (
                  filteredReleases.map((rel) => (
                    <tr key={rel.releaseId} className="hover:bg-white/[0.02] transition-colors">
                      <td className="py-3.5 px-5 font-mono text-purple-400 font-medium">{rel.releaseId}</td>
                      <td className="py-3.5 px-5">
                        <div className="font-semibold text-white tracking-wide">{rel.movieTitle}</div>
                        <div className="text-[10px] font-mono text-gray-500">{rel.movieId}</div>
                      </td>
                      <td className="py-3.5 px-5 font-mono text-gray-300">{rel.languageName}</td>
                      <td className="py-3.5 px-5">
                        <span className="px-2 py-0.5 rounded bg-red-500/15 border border-red-500/30 font-bold text-red-300 font-mono text-[10px]">
                          {rel.certificateName}
                        </span>
                      </td>
                      <td className="py-3.5 px-5 font-mono text-gray-400">{rel.movieDuration} mins</td>
                      <td className="py-3.5 px-5 font-mono text-gray-300">{rel.releaseDate}</td>
                      <td className="py-3.5 px-5 text-right">
                        <div className="inline-flex items-center gap-2 justify-end">
                          <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
                            rel.status === 'ACTIVE' 
                              ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30' 
                              : 'bg-gray-500/15 text-gray-400 border-gray-500/30'
                          }`}>
                            <span className={`w-1.5 h-1.5 rounded-full ${rel.status === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-gray-400'}`} />
                            {rel.status}
                          </span>
                          <button
                            onClick={() => handleToggleStatus('Release', rel)}
                            aria-label={`Toggle release ${rel.releaseId}`}
                            className={`px-2.5 py-1 rounded-lg border text-[11px] font-medium transition-all active:scale-95 flex items-center gap-1 ${
                              rel.status === 'ACTIVE'
                                ? 'bg-rose-500/10 hover:bg-rose-500/20 border-rose-500/30 text-rose-300 hover:text-white'
                                : 'bg-emerald-500/10 hover:bg-emerald-500/20 border-emerald-500/30 text-emerald-300 hover:text-white'
                            }`}
                          >
                            <Power className="w-3 h-3" />
                            <span>{rel.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'}</span>
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* METADATA ADD / EDIT MODAL */}
      {metaModal.isOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-md rounded-2xl bg-[#0e0e16] border border-purple-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-red-600 via-rose-600 to-purple-600" />

            <div className="flex items-center justify-between mb-4">
              <h3 className="text-base font-bold text-white tracking-wide">
                {metaModal.mode === 'add' ? `Add New ${metaModal.type}` : `Edit ${metaModal.type}`}
              </h3>
              <button
                onClick={() => setMetaModal({ ...metaModal, isOpen: false })}
                className="text-gray-400 hover:text-white p-1 rounded-lg"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleSaveMeta} className="space-y-4">
              <div>
                <label 
                  htmlFor="meta-name-input"
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  {metaModal.type} Name *
                </label>
                <input
                  id="meta-name-input"
                  type="text"
                  required
                  placeholder={`Enter ${metaModal.type} name`}
                  value={metaModal.name}
                  onChange={(e) => setMetaModal({ ...metaModal, name: e.target.value })}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-purple-500/80 font-mono"
                />
              </div>

              {(metaModal.type === 'Language' || metaModal.type === 'Certificate' || metaModal.type === 'Format') && (
                <div>
                  <label 
                    htmlFor="meta-extra-input"
                    className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                  >
                    {metaModal.type === 'Language' ? 'Language Code (e.g. EN, HI)' : metaModal.type === 'Certificate' ? 'Audience Guidance' : 'Technical Spec'}
                  </label>
                  <input
                    id="meta-extra-input"
                    type="text"
                    placeholder={`Enter ${metaModal.type.toLowerCase()} detail`}
                    value={metaModal.extra}
                    onChange={(e) => setMetaModal({ ...metaModal, extra: e.target.value })}
                    className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-purple-500/80 font-mono"
                  />
                </div>
              )}

              <div className="flex items-center justify-end gap-3 pt-3 border-t border-white/[0.08]">
                <button
                  type="button"
                  onClick={() => setMetaModal({ ...metaModal, isOpen: false })}
                  className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:to-purple-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(168,85,247,0.3)] flex items-center gap-1.5"
                >
                  <Check className="w-3.5 h-3.5" />
                  <span>Save {metaModal.type}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MOVIE RELEASE MODAL (POST /api/movies/{movieId}/releases) */}
      {isReleaseModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-lg rounded-2xl bg-[#0e0e16] border border-red-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-red-600 via-rose-600 to-purple-600" />

            <div className="flex items-center justify-between mb-4">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl bg-red-500/10 border border-red-500/20 flex items-center justify-center text-red-400">
                  <Calendar className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-white tracking-wide">
                    Add Movie Release
                  </h3>
                  <p className="text-[11px] text-gray-400 font-mono">
                    POST /api/movies/{'{movieId}'}/releases • CreateMovieReleaseRequest
                  </p>
                </div>
              </div>
              <button
                onClick={() => setIsReleaseModalOpen(false)}
                className="text-gray-400 hover:text-white p-1 rounded-lg"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {releaseError && (
              <div className="mb-4 p-3 rounded-lg bg-rose-950/40 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
                <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
                <span>{releaseError}</span>
              </div>
            )}

            <form onSubmit={handleCreateRelease} className="space-y-4">
              {/* movieId Dropdown */}
              <div>
                <label 
                  htmlFor="release-movie-select"
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Movie Title *
                </label>
                <select
                  id="release-movie-select"
                  value={newReleaseMovieId}
                  onChange={(e) => setNewReleaseMovieId(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-red-500/80 font-mono"
                >
                  {availableMovies.length === 0 ? (
                    <option value="">No movies available</option>
                  ) : availableMovies.map((movie) => (
                    <option key={movie.id} value={movie.id}>
                      {movie.title} ({movie.id})
                    </option>
                  ))}
                </select>
              </div>

              {/* languageId & certificateId Dropdowns */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label 
                    htmlFor="release-lang-select"
                    className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                  >
                    Audio Language *
                  </label>
                  <select
                    id="release-lang-select"
                    value={newReleaseLangId}
                    onChange={(e) => setNewReleaseLangId(Number(e.target.value))}
                    className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-red-500/80 font-mono"
                  >
                    {languages.filter(l => l.status === 'ACTIVE').map((lang) => (
                      <option key={lang.id} value={lang.id}>
                        {lang.name} ({lang.code})
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label 
                    htmlFor="release-cert-select"
                    className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                  >
                    CBFC Certificate *
                  </label>
                  <select
                    id="release-cert-select"
                    value={newReleaseCertId}
                    onChange={(e) => setNewReleaseCertId(Number(e.target.value))}
                    className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-red-500/80 font-mono"
                  >
                    {certificates.filter(c => c.status === 'ACTIVE').map((cert) => (
                      <option key={cert.id} value={cert.id}>
                        {cert.name} - {cert.description.substring(0, 24)}...
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              {/* movieDuration & releaseDate */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label 
                    htmlFor="release-duration-input"
                    className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                  >
                    Duration (Minutes) *
                  </label>
                  <input
                    id="release-duration-input"
                    type="number"
                    min={1}
                    required
                    value={newReleaseDuration}
                    onChange={(e) => setNewReleaseDuration(e.target.value)}
                    className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-red-500/80 font-mono"
                  />
                </div>

                <div>
                  <label 
                    htmlFor="release-date-input"
                    className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                  >
                    Theatrical Release Date *
                  </label>
                  <input
                    id="release-date-input"
                    type="date"
                    required
                    value={newReleaseDate}
                    onChange={(e) => setNewReleaseDate(e.target.value)}
                    className="w-full px-3.5 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-red-500/80 font-mono"
                  />
                </div>
              </div>

              <div className="flex items-center justify-end gap-3 pt-4 border-t border-white/[0.08]">
                <button
                  type="button"
                  onClick={() => setIsReleaseModalOpen(false)}
                  className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:to-purple-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(229,9,20,0.35)] flex items-center gap-1.5"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Create Release</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default MetadataAndReleases;
