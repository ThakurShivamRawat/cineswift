import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  Tv,
  Plus,
  Save,
  CheckCircle,
  Settings,
  X,
  Trash2,
  Armchair,
  Layers,
  Edit2,
  Power,
  ChevronRight,
  AlertTriangle,
} from 'lucide-react';
import { generateGridSeats, getRowLetter } from '../utils/seatUtils';
import { theatreHierarchyApi } from '../services/api';

export default function ScreensModule({
  selectedVenueId,
  venues = [],
  targetScreenId,
  venueScreens,
  onUpdateScreens,
  showToast,
}) {
  const activeVenuesList = Array.isArray(venues) ? venues : [];
  const defaultVenue = useMemo(() => {
    return (
      activeVenuesList.find((v) => String(v.id) === String(selectedVenueId)) ||
      activeVenuesList[0] ||
      null
    );
  }, [activeVenuesList, selectedVenueId]);

  const [screens, setScreens] = useState([]);
  const [activeScreenId, setActiveScreenId] = useState(null);
  const [loading, setLoading] = useState(false);

  // Load real auditoriums & their sections from backend
  const loadAuditoriums = async () => {
    if (!selectedVenueId || isNaN(Number(selectedVenueId))) {
      setScreens([]);
      setActiveScreenId(null);
      return;
    }

    setLoading(true);
    try {
      const audis = await theatreHierarchyApi.getAuditoriumsByTheatre(selectedVenueId);
      if (!Array.isArray(audis)) {
        setScreens([]);
        setActiveScreenId(null);
        setLoading(false);
        return;
      }

      const normalizedList = await Promise.all(
        audis.map(async (a) => {
          let backendSecs = [];
          try {
            backendSecs = await theatreHierarchyApi.getSectionsByAuditorium(a.auditoriumId);
          } catch {
            backendSecs = [];
          }

          const rows = Math.max(1, Number(a.rows) || 8);
          const columns = Math.max(1, Number(a.columns) || 12);

          // Fetch seats for each section to determine individual seat statuses
          const sections = [];
          const allSeats = [];

          if (Array.isArray(backendSecs) && backendSecs.length > 0) {
            let currentRowCursor = 0;
            for (let idx = 0; idx < backendSecs.length; idx++) {
              const sec = backendSecs[idx];
              let secSeats = [];
              try {
                secSeats = await theatreHierarchyApi.getSeatsBySection(sec.sectionId);
              } catch {
                secSeats = [];
              }

              // Determine row bounds for this section
              let sRow = currentRowCursor;
              let eRow = currentRowCursor;
              if (secSeats.length > 0) {
                const rowIndices = secSeats.map((st) =>
                  st.gridRow !== undefined && st.gridRow !== null
                    ? Number(st.gridRow)
                    : st.rowName ? st.rowName.charCodeAt(0) - 65 : 0
                );
                sRow = Math.min(...rowIndices);
                eRow = Math.max(...rowIndices);
              } else {
                sRow = Math.min(currentRowCursor, rows - 1);
                eRow = Math.min(sRow + 1, rows - 1);
                currentRowCursor = eRow + 1;
              }

              sections.push({
                sectionId: sec.sectionId,
                auditoriumId: a.auditoriumId,
                sectionName: sec.sectionName,
                sectionStatus: sec.sectionStatus || 'ACTIVE',
                startRow: sRow,
                endRow: eRow,
              });

              if (Array.isArray(secSeats)) {
                secSeats.forEach((st) => {
                  allSeats.push({
                    id: String(st.seatId),
                    seatId: st.seatId,
                    label: `${st.rowName}${st.seatPosition}`,
                    sectionId: sec.sectionId,
                    sectionName: sec.sectionName,
                    rowName: st.rowName,
                    seatPosition: st.seatPosition,
                    gridRow: st.gridRow,
                    gridCol: st.gridCol,
                    status: st.seatStatus || 'ACTIVE',
                    seatStatus: st.seatStatus || 'ACTIVE',
                  });
                });
              }
            }
          }

          // If allSeats is empty but sections exist, generate seats from sections
          const resolvedSeatMap =
            allSeats.length > 0
              ? allSeats
              : generateGridSeats(rows, columns, [], sections, a.auditoriumId);

          return {
            id: String(a.auditoriumId),
            auditoriumId: a.auditoriumId,
            theatreId: selectedVenueId,
            name: a.auditoriumName,
            auditoriumName: a.auditoriumName,
            rows,
            columns,
            auditoriumStatus: a.auditoriumStatus || 'ACTIVE',
            capacity: rows * columns,
            occupiedSeats: 0,
            sections, // starts as [] if no sections on backend!
            seatMap: resolvedSeatMap,
          };
        })
      );

      setScreens(normalizedList);
      if (normalizedList.length > 0) {
        if (targetScreenId && normalizedList.some((s) => s.id === targetScreenId)) {
          setActiveScreenId(targetScreenId);
        } else if (!activeScreenId || !normalizedList.some((s) => s.id === activeScreenId)) {
          setActiveScreenId(normalizedList[0].id);
        }
      } else {
        setActiveScreenId(null);
      }
      if (onUpdateScreens) onUpdateScreens(selectedVenueId, normalizedList);
    } catch (err) {
      console.warn('Error loading auditoriums:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAuditoriums();
  }, [selectedVenueId]);

  // TargetScreenId navigation
  useEffect(() => {
    if (targetScreenId && screens.some((s) => s.id === targetScreenId)) {
      setActiveScreenId(targetScreenId);
    }
  }, [targetScreenId, screens]);

  const activeScreen = useMemo(() => {
    return screens.find((s) => s.id === activeScreenId) || screens[0] || null;
  }, [screens, activeScreenId]);

  // Controlled form state for the currently selected auditorium
  const [formData, setFormData] = useState({
    auditoriumName: '',
    rows: 8,
    columns: 12,
    auditoriumStatus: 'ACTIVE',
    sections: [],
    seatMap: [],
  });

  // Keep form data in sync when active screen switches
  useEffect(() => {
    if (activeScreen) {
      setFormData({
        auditoriumName: activeScreen.auditoriumName || activeScreen.name || '',
        rows: Number(activeScreen.rows) || 8,
        columns: Number(activeScreen.columns) || 12,
        auditoriumStatus: activeScreen.auditoriumStatus === 'INACTIVE' ? 'INACTIVE' : 'ACTIVE',
        sections: Array.isArray(activeScreen.sections) ? activeScreen.sections : [],
        seatMap: Array.isArray(activeScreen.seatMap) ? activeScreen.seatMap : [],
      });
    } else {
      setFormData({
        auditoriumName: '',
        rows: 8,
        columns: 12,
        auditoriumStatus: 'ACTIVE',
        sections: [],
        seatMap: [],
      });
    }
  }, [activeScreenId, activeScreen]);

  // FIX 3: Compute assigned and available row ranges without overlapping
  const totalRows = Math.max(1, Number(formData.rows) || 8);

  const assignedRows = useMemo(() => {
    const set = new Set();
    (formData.sections || []).forEach((sec) => {
      const s = Math.max(0, Number(sec.startRow) || 0);
      const e = Math.min(totalRows - 1, Number(sec.endRow) || 0);
      for (let r = s; r <= e; r++) {
        set.add(r);
      }
    });
    return set;
  }, [formData.sections, totalRows]);

  const availableRows = useMemo(() => {
    const list = [];
    for (let r = 0; r < totalRows; r++) {
      if (!assignedRows.has(r)) {
        list.push(r);
      }
    }
    return list;
  }, [assignedRows, totalRows]);

  // Format unassigned rows badge string
  const availableRowsBadge = useMemo(() => {
    if (availableRows.length === 0) {
      return 'All rows are currently assigned';
    }
    // Find contiguous spans
    const spans = [];
    let start = availableRows[0];
    let prev = availableRows[0];
    for (let i = 1; i < availableRows.length; i++) {
      const curr = availableRows[i];
      if (curr === prev + 1) {
        prev = curr;
      } else {
        spans.push(start === prev ? `Row ${getRowLetter(start)}` : `Row ${getRowLetter(start)}–Row ${getRowLetter(prev)}`);
        start = curr;
        prev = curr;
      }
    }
    spans.push(start === prev ? `Row ${getRowLetter(start)}` : `Row ${getRowLetter(start)}–Row ${getRowLetter(prev)}`);
    return `Available unassigned rows: ${spans.join(', ')}`;
  }, [availableRows]);

  // Section Modal State
  const [showAddSectionModal, setShowAddSectionModal] = useState(false);
  const [newSectionData, setNewSectionData] = useState({
    sectionName: 'Royal Lounger',
    startRow: 0,
    endRow: 0,
  });
  const [editingSectionId, setEditingSectionId] = useState(null);
  const [editingSectionName, setEditingSectionName] = useState('');

  // When opening add section modal, set startRow to first available row
  useEffect(() => {
    if (showAddSectionModal) {
      const firstAvailable = availableRows[0] !== undefined ? availableRows[0] : 0;
      setNewSectionData({
        sectionName: 'Royal Lounger',
        startRow: firstAvailable,
        endRow: firstAvailable,
      });
    }
  }, [showAddSectionModal, availableRows]);

  // For chosen startRow, calculate valid contiguous endRow options
  const validEndRowOptions = useMemo(() => {
    const s = Number(newSectionData.startRow);
    if (isNaN(s)) return [];

    // Find the next assigned row that comes after startRow
    let maxEnd = totalRows - 1;
    for (let r = s; r < totalRows; r++) {
      if (assignedRows.has(r)) {
        maxEnd = r - 1;
        break;
      }
    }

    const options = [];
    for (let r = s; r <= maxEnd; r++) {
      options.push(r);
    }
    return options;
  }, [newSectionData.startRow, totalRows, assignedRows]);

  // Synchronize endRow if it exceeds valid range
  useEffect(() => {
    if (validEndRowOptions.length > 0) {
      if (!validEndRowOptions.includes(Number(newSectionData.endRow))) {
        setNewSectionData((prev) => ({ ...prev, endRow: validEndRowOptions[0] }));
      }
    }
  }, [validEndRowOptions]);

  // Modal state for "+ Add Auditorium"
  const [showAddModal, setShowAddModal] = useState(false);
  const [newScreenData, setNewScreenData] = useState({
    auditoriumName: 'Audi 1',
    rows: 8,
    columns: 12,
    auditoriumStatus: 'ACTIVE',
  });

  // Dimension changes in Specification form
  const handleDimensionChange = (field, value) => {
    const num = Math.max(1, Math.min(field === 'rows' ? 26 : 30, Number(value) || 1));
    const nextRows = field === 'rows' ? num : formData.rows;
    const nextCols = field === 'columns' ? num : formData.columns;

    // Filter out sections whose startRow is now out of bounds
    const validSections = (formData.sections || [])
      .filter((s) => s.startRow < nextRows)
      .map((s) => ({
        ...s,
        endRow: Math.min(s.endRow, nextRows - 1),
      }));

    const updatedSeats = generateGridSeats(
      nextRows,
      nextCols,
      formData.seatMap,
      validSections,
      activeScreen?.auditoriumId
    );

    setFormData((prev) => ({
      ...prev,
      [field]: num,
      sections: validSections,
      seatMap: updatedSeats,
    }));
  };

  // FIX 4.1: Save Auditorium Configuration (PUT /api/auditoriums/{auditoriumId})
  const handleSaveConfiguration = async (e) => {
    if (e) e.preventDefault();
    if (!activeScreen) return;

    const screenName = formData.auditoriumName.trim() || activeScreen.name;
    const rows = Number(formData.rows) || 8;
    const columns = Number(formData.columns) || 12;

    try {
      if (activeScreen.auditoriumId && !isNaN(Number(activeScreen.auditoriumId))) {
        await theatreHierarchyApi.updateAuditorium(activeScreen.auditoriumId, {
          auditoriumName: screenName,
          rows,
          columns,
        });
      }

      const updatedScreens = screens.map((screen) => {
        if (screen.id !== activeScreenId) return screen;
        return {
          ...screen,
          name: screenName,
          auditoriumName: screenName,
          rows,
          columns,
          capacity: rows * columns,
          auditoriumStatus: formData.auditoriumStatus,
          sections: formData.sections,
          seatMap: formData.seatMap,
        };
      });

      setScreens(updatedScreens);
      if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);
      showToast(`Saved layout & configuration for ${screenName}`, 'success');
    } catch (err) {
      showToast(err.message || 'Failed to update auditorium specifications', 'error');
    }
  };

  // FIX 4.2: Individual Seat Toggle between ACTIVE & INACTIVE
  const handleToggleSeat = async (seatId) => {
    const currentSeats = formData.seatMap || [];
    const targetSeat = currentSeats.find((s) => String(s.id) === String(seatId) || String(s.seatId) === String(seatId));
    if (!targetSeat) return;

    // Check if parent section is inactive
    const parentSec = (formData.sections || []).find((s) => String(s.sectionId) === String(targetSeat.sectionId));
    if (parentSec?.sectionStatus === 'INACTIVE') {
      showToast(`Activate section '${parentSec.sectionName}' first to enable individual seats`, 'warning');
      return;
    }

    const nextStatus = (targetSeat.status === 'ACTIVE' || targetSeat.seatStatus === 'ACTIVE') ? 'INACTIVE' : 'ACTIVE';

    try {
      if (targetSeat.seatId && !isNaN(Number(targetSeat.seatId))) {
        if (nextStatus === 'INACTIVE') {
          await theatreHierarchyApi.deactivateSeat(targetSeat.seatId);
        } else {
          await theatreHierarchyApi.reactivateSeat(targetSeat.seatId);
        }
      }

      const nextSeats = currentSeats.map((seat) => {
        if (String(seat.id) !== String(seatId) && String(seat.seatId) !== String(seatId)) return seat;
        return {
          ...seat,
          status: nextStatus,
          seatStatus: nextStatus,
        };
      });

      setFormData((prev) => ({
        ...prev,
        seatMap: nextSeats,
      }));

      const updatedScreens = screens.map((s) => {
        if (s.id !== activeScreenId) return s;
        return { ...s, seatMap: nextSeats };
      });
      setScreens(updatedScreens);
      if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);

      showToast(`Seat ${targetSeat.label || targetSeat.id} is now ${nextStatus}`, 'info');
    } catch (err) {
      showToast(err.message || 'Failed to update seat status', 'error');
    }
  };

  // FIX 4.3: Toggle Section Status (ACTIVE <-> INACTIVE) without deleting
  const handleToggleSectionStatus = async (sectionId) => {
    const targetSection = (formData.sections || []).find((s) => String(s.sectionId) === String(sectionId));
    if (!targetSection) return;

    const nextStatus = targetSection.sectionStatus === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';

    try {
      if (targetSection.sectionId && !isNaN(Number(targetSection.sectionId))) {
        if (nextStatus === 'INACTIVE') {
          await theatreHierarchyApi.deactivateSection(targetSection.sectionId);
        } else {
          await theatreHierarchyApi.reactivateSection(targetSection.sectionId);
        }
      }

      const updatedSections = formData.sections.map((sec) => {
        if (String(sec.sectionId) !== String(sectionId)) return sec;
        return { ...sec, sectionStatus: nextStatus };
      });

      // Synchronize seats belonging to this section
      const updatedSeats = (formData.seatMap || []).map((seat) => {
        if (String(seat.sectionId) !== String(sectionId)) return seat;
        return {
          ...seat,
          status: nextStatus,
          seatStatus: nextStatus,
        };
      });

      setFormData((prev) => ({
        ...prev,
        sections: updatedSections,
        seatMap: updatedSeats,
      }));

      const updatedScreens = screens.map((s) => {
        if (s.id !== activeScreenId) return s;
        return {
          ...s,
          sections: updatedSections,
          seatMap: updatedSeats,
        };
      });
      setScreens(updatedScreens);
      if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);

      showToast(
        `Section "${targetSection.sectionName}" is now ${nextStatus}`,
        nextStatus === 'ACTIVE' ? 'success' : 'warning'
      );
    } catch (err) {
      showToast(err.message || 'Failed to toggle section status', 'error');
    }
  };

  // Add Section in Auditorium
  const handleAddSection = async (e) => {
    e.preventDefault();
    const cleanName = newSectionData.sectionName.trim();
    if (!cleanName) return;

    if (availableRows.length === 0) {
      showToast('All rows are currently assigned to sections', 'warning');
      return;
    }

    const startR = Number(newSectionData.startRow);
    const endR = Number(newSectionData.endRow);

    if (isNaN(startR) || isNaN(endR) || startR > endR) {
      showToast('Invalid row range', 'error');
      return;
    }

    let backendSecId = null;
    const isBackendAudi = activeScreen?.auditoriumId && !isNaN(Number(activeScreen.auditoriumId));

    try {
      if (isBackendAudi) {
        const createdSec = await theatreHierarchyApi.createSection(Number(activeScreen.auditoriumId), {
          sectionName: cleanName,
        });
        backendSecId = createdSec.sectionId;

        // Create seats for this section in the database
        const cols = Number(formData.columns) || 12;
        for (let r = startR; r <= endR; r++) {
          const rowLetter = getRowLetter(r);
          for (let c = 1; c <= cols; c++) {
            await theatreHierarchyApi.createSeat(backendSecId, {
              rowName: rowLetter,
              seatPosition: c,
              gridRow: r,
              gridCol: c - 1,
            });
          }
        }
      }
    } catch (err) {
      showToast(err.message || 'Failed to create section on backend', 'error');
      return;
    }

    if (isBackendAudi) {
      await loadAuditoriums();
      setShowAddSectionModal(false);
      showToast(`Added section "${cleanName}" (Rows ${getRowLetter(startR)}–${getRowLetter(endR)})`, 'success');
      return;
    }

    const newSec = {
      sectionId: backendSecId || `sec-${activeScreen.id}-${Date.now().toString(36)}`,
      auditoriumId: activeScreen.auditoriumId,
      sectionName: cleanName,
      startRow: startR,
      endRow: endR,
      sectionStatus: 'ACTIVE',
    };

    const nextSections = [...formData.sections, newSec];
    const updatedSeats = generateGridSeats(
      formData.rows,
      formData.columns,
      formData.seatMap,
      nextSections,
      activeScreen.auditoriumId
    );

    setFormData((prev) => ({
      ...prev,
      sections: nextSections,
      seatMap: updatedSeats,
    }));

    const updatedScreens = screens.map((s) => {
      if (s.id !== activeScreenId) return s;
      return {
        ...s,
        sections: nextSections,
        seatMap: updatedSeats,
      };
    });
    setScreens(updatedScreens);
    if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);

    setShowAddSectionModal(false);
    showToast(`Added section "${cleanName}" (Rows ${getRowLetter(startR)}–${getRowLetter(endR)})`, 'success');
  };

  // Rename Section
  const handleSaveSectionRename = async (sectionId) => {
    if (!editingSectionName.trim()) {
      setEditingSectionId(null);
      return;
    }
    const cleanName = editingSectionName.trim();

    try {
      if (sectionId && !isNaN(Number(sectionId))) {
        await theatreHierarchyApi.updateSection(sectionId, { sectionName: cleanName });
      }

      const updatedSections = formData.sections.map((sec) => {
        if (String(sec.sectionId) !== String(sectionId)) return sec;
        return { ...sec, sectionName: cleanName };
      });

      const updatedSeats = (formData.seatMap || []).map((seat) => {
        if (String(seat.sectionId) !== String(sectionId)) return seat;
        return { ...seat, sectionName: cleanName };
      });

      setFormData((prev) => ({
        ...prev,
        sections: updatedSections,
        seatMap: updatedSeats,
      }));

      const updatedScreens = screens.map((s) => {
        if (s.id !== activeScreenId) return s;
        return { ...s, sections: updatedSections, seatMap: updatedSeats };
      });
      setScreens(updatedScreens);
      if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);

      setEditingSectionId(null);
      showToast(`Renamed section to "${cleanName}"`, 'success');
    } catch (err) {
      showToast(err.message || 'Failed to rename section', 'error');
    }
  };

  // Delete Section
  const handleDeleteSection = async (sectionId) => {
    try {
      if (sectionId && !isNaN(Number(sectionId))) {
        await theatreHierarchyApi.deleteSection(Number(sectionId));
      }
    } catch (err) {
      showToast(err.message || 'Failed to delete section', 'error');
      return;
    }

    const remainingSections = formData.sections.filter((s) => String(s.sectionId) !== String(sectionId));
    const updatedSeats = generateGridSeats(
      formData.rows,
      formData.columns,
      formData.seatMap.filter((s) => String(s.sectionId) !== String(sectionId)),
      remainingSections,
      activeScreen.auditoriumId
    );

    setFormData((prev) => ({
      ...prev,
      sections: remainingSections,
      seatMap: updatedSeats,
    }));

    const updatedScreens = screens.map((s) => {
      if (s.id !== activeScreenId) return s;
      return { ...s, sections: remainingSections, seatMap: updatedSeats };
    });
    setScreens(updatedScreens);
    if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);

    showToast('Deleted section from auditorium', 'info');
  };

  // FIX 2: Create brand new auditorium with 0 default sections!
  const handleCreateNewScreen = async (e) => {
    e.preventDefault();
    const rows = Math.max(1, Math.min(26, Number(newScreenData.rows) || 8));
    const columns = Math.max(1, Math.min(30, Number(newScreenData.columns) || 12));
    const totalCap = rows * columns;
    const screenName = newScreenData.auditoriumName.trim() || `Audi ${screens.length + 1}`;

    let backendAudiId = null;
    const isBackendVenue = !isNaN(Number(selectedVenueId));

    if (isBackendVenue) {
      try {
        const createdAudi = await theatreHierarchyApi.createAuditorium(Number(selectedVenueId), {
          auditoriumName: screenName,
          rows,
          columns,
        });
        backendAudiId = createdAudi.auditoriumId;
      } catch (err) {
        showToast(err.message || 'Failed to create auditorium on backend', 'error');
        return;
      }
    }

    const newId = backendAudiId ? String(backendAudiId) : `screen-${selectedVenueId}-${Date.now().toString(36)}`;

    // FIX 2: sections MUST start as [] (zero auto-created sections)!
    const newScreen = {
      id: newId,
      auditoriumId: backendAudiId || newId,
      theatreId: selectedVenueId,
      name: screenName,
      auditoriumName: screenName,
      rows,
      columns,
      auditoriumStatus: newScreenData.auditoriumStatus || 'ACTIVE',
      capacity: totalCap,
      occupiedSeats: 0,
      sections: [], // Starts as clean empty array!
      seatMap: [],  // Starts as clean empty array!
    };

    const nextScreens = [...screens, newScreen];
    setScreens(nextScreens);
    if (onUpdateScreens) onUpdateScreens(selectedVenueId, nextScreens);

    setActiveScreenId(newId);
    setFormData({
      auditoriumName: newScreen.auditoriumName,
      rows: newScreen.rows,
      columns: newScreen.columns,
      auditoriumStatus: newScreen.auditoriumStatus,
      sections: [],
      seatMap: [],
    });
    setShowAddModal(false);
    showToast(`Added new auditorium: ${newScreen.name} (0 sections configured)`, 'success');
  };

  // Remove active screen
  const handleRemoveActiveScreen = async () => {
    if (screens.length <= 1) {
      showToast('Cannot remove the only remaining auditorium', 'warning');
      return;
    }

    const targetScreen = activeScreen;
    try {
      if (targetScreen.auditoriumId && !isNaN(Number(targetScreen.auditoriumId))) {
        await theatreHierarchyApi.deleteAuditorium(targetScreen.auditoriumId);
      }
    } catch (err) {
      showToast(err.message || 'Failed to delete auditorium', 'error');
      return;
    }

    const remaining = screens.filter((s) => s.id !== activeScreenId);
    setScreens(remaining);
    if (onUpdateScreens) onUpdateScreens(selectedVenueId, remaining);

    const nextActive = remaining[0];
    setActiveScreenId(nextActive.id);
    showToast(`Removed auditorium "${targetScreen.name}"`, 'info');
  };

  // Toggle Auditorium Status (ACTIVE <-> INACTIVE)
  const handleToggleAudiStatus = async () => {
    if (!activeScreen) return;
    const nextStatus = formData.auditoriumStatus === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';

    try {
      if (activeScreen.auditoriumId && !isNaN(Number(activeScreen.auditoriumId))) {
        if (nextStatus === 'INACTIVE') {
          await theatreHierarchyApi.deactivateAuditorium(activeScreen.auditoriumId);
        } else {
          await theatreHierarchyApi.reactivateAuditorium(activeScreen.auditoriumId);
        }
      }

      setFormData((prev) => ({
        ...prev,
        auditoriumStatus: nextStatus,
      }));

      const updatedScreens = screens.map((s) => {
        if (s.id !== activeScreenId) return s;
        return { ...s, auditoriumStatus: nextStatus };
      });
      setScreens(updatedScreens);
      if (onUpdateScreens) onUpdateScreens(selectedVenueId, updatedScreens);

      showToast(`Auditorium ${formData.auditoriumName || activeScreen.name} is now ${nextStatus}`, 'info');
    } catch (err) {
      showToast(err.message || 'Failed to toggle auditorium status', 'error');
    }
  };

  // Seat status counts
  const seatList = formData.seatMap || [];
  const activeCount = seatList.filter((s) => s.status === 'ACTIVE' || s.seatStatus === 'ACTIVE').length;
  const inactiveCount = seatList.filter((s) => s.status === 'INACTIVE' || s.seatStatus === 'INACTIVE').length;

  // Group seats by section for structured rendering
  const seatsGroupedBySection = useMemo(() => {
    const sectionsList = formData.sections || [];
    return sectionsList.map((sec) => {
      const secSeats = seatList.filter((s) => String(s.sectionId) === String(sec.sectionId));
      const rowsMap = new Map();
      secSeats.forEach((seat) => {
        const r = seat.rowName || 'A';
        if (!rowsMap.has(r)) rowsMap.set(r, []);
        rowsMap.get(r).push(seat);
      });
      return {
        section: sec,
        rows: Array.from(rowsMap.entries()),
      };
    });
  }, [formData.sections, seatList]);

  if (!defaultVenue) {
    return (
      <div className="p-12 text-center rounded-3xl bg-[#0F1420] border border-white/10 space-y-4">
        <Tv className="w-16 h-16 text-slate-600 mx-auto" />
        <h2 className="text-xl font-bold text-white">No Multiplex Selected</h2>
        <p className="text-sm text-slate-400">
          Please select or register a cinema facility to view and configure auditoriums.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-6 animate-in fade-in duration-300">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-extrabold text-white flex items-center gap-2">
            <Tv className="w-6 h-6 text-emerald-400" />
            <span>Auditorium &amp; Seat Map Designer</span>
          </h1>
          <p className="text-xs text-slate-400 mt-1">
            Row-and-column layout, section hierarchy &amp; maintenance blockers for{' '}
            <strong className="text-slate-200">{defaultVenue.theatreName || defaultVenue.name}</strong>.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          {screens.length > 1 && (
            <button
              type="button"
              id="btn-remove-screen"
              onClick={handleRemoveActiveScreen}
              className="px-3.5 py-2.5 rounded-xl bg-rose-500/10 hover:bg-rose-500/20 text-rose-300 border border-rose-500/30 text-xs font-semibold flex items-center gap-1.5 transition-all cursor-pointer"
              title="Delete current auditorium"
            >
              <Trash2 className="w-4 h-4 text-rose-400" />
              <span>Remove Screen</span>
            </button>
          )}

          <button
            type="button"
            id="btn-add-screen"
            onClick={() => setShowAddModal(true)}
            className="px-3.5 py-2.5 rounded-xl bg-white/10 hover:bg-white/15 text-white text-xs font-semibold border border-white/10 flex items-center gap-1.5 transition-all cursor-pointer"
          >
            <Plus className="w-4 h-4 text-emerald-400" />
            <span>+ Add New Screen</span>
          </button>

          <button
            type="button"
            id="btn-save-screen-config"
            onClick={handleSaveConfiguration}
            className="px-4 py-2.5 rounded-xl bg-gradient-to-r from-emerald-500 to-teal-600 hover:from-emerald-400 hover:to-teal-500 text-white text-xs font-semibold shadow-lg shadow-emerald-500/20 flex items-center gap-1.5 transition-all cursor-pointer"
          >
            <Save className="w-4 h-4" />
            <span>Save Configuration</span>
          </button>
        </div>
      </div>

      {/* Screen Selector Tabs Bar */}
      {screens.length > 0 && (
        <div className="flex items-center gap-2 overflow-x-auto pb-1">
          {screens.map((screen) => {
            const isSelected = screen.id === activeScreenId;
            const totalSeats = (screen.rows && screen.columns) ? screen.rows * screen.columns : screen.capacity;
            const isInactive = screen.auditoriumStatus === 'INACTIVE';
            return (
              <button
                key={screen.id}
                type="button"
                id={`tab-screen-${screen.id}`}
                onClick={() => setActiveScreenId(screen.id)}
                className={`px-4 py-2.5 rounded-xl text-xs font-bold whitespace-nowrap transition-all cursor-pointer flex items-center gap-2 ${
                  isSelected
                    ? 'bg-emerald-500/15 border border-emerald-500/40 text-emerald-400 shadow-md shadow-emerald-500/10'
                    : 'bg-white/5 hover:bg-white/10 text-slate-400 hover:text-white border border-white/5'
                }`}
              >
                <span>{screen.auditoriumName || screen.name}</span>
                <span className="text-[10px] px-1.5 py-0.2 rounded bg-white/10 text-slate-300">
                  {totalSeats} seats
                </span>
                {isInactive && (
                  <span className="text-[9px] px-1.5 py-0.2 rounded bg-amber-500/20 text-amber-300 border border-amber-500/30">
                    INACTIVE
                  </span>
                )}
              </button>
            );
          })}
        </div>
      )}

      {/* When 0 screens exist in theatre */}
      {screens.length === 0 ? (
        <div className="p-12 text-center rounded-3xl bg-[#0F1420] border border-white/10 space-y-4">
          <Tv className="w-16 h-16 text-slate-600 mx-auto" />
          <h2 className="text-xl font-bold text-white">No Screens Configured</h2>
          <p className="text-sm text-slate-400 max-w-md mx-auto">
            This cinema facility currently has 0 auditoriums. Click &ldquo;+ Add New Screen&rdquo; to build your first screen.
          </p>
          <button
            type="button"
            id="btn-add-first-screen"
            onClick={() => setShowAddModal(true)}
            className="px-4 py-2 rounded-xl bg-emerald-500 text-white font-bold text-xs inline-flex items-center gap-2"
          >
            <Plus className="w-4 h-4" />
            <span>+ Add First Screen</span>
          </button>
        </div>
      ) : (
        /* Main Designer Grid */
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          {/* Left: Visual Interactive Seat Map */}
          <div className="lg:col-span-8 p-6 rounded-3xl bg-[#0F1420] border border-white/10 space-y-6 shadow-xl">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-white/10 pb-4">
              <div>
                <div className="flex items-center gap-2">
                  <h2 className="text-base font-bold text-white">
                    {formData.auditoriumName || activeScreen?.name}
                  </h2>
                  <span
                    id="badge-audi-status"
                    className={`text-xs px-2 py-0.5 rounded-full font-semibold border ${
                      formData.auditoriumStatus === 'ACTIVE'
                        ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20'
                        : 'bg-amber-500/10 text-amber-300 border-amber-500/20'
                    }`}
                  >
                    AUDITORIUM: {formData.auditoriumStatus}
                  </span>
                  <span className="text-xs px-2 py-0.5 rounded-full bg-indigo-500/10 text-indigo-300 border border-indigo-500/20 font-semibold">
                    {formData.rows} × {formData.columns} ({formData.rows * formData.columns} Matrix Grid)
                  </span>
                </div>
                {/* Dynamic Live Counter */}
                <p id="seat-status-counter" className="text-xs text-slate-300 font-medium mt-1">
                  Active Bookable Seats: <strong className="text-emerald-400">{activeCount}</strong> | Inactive (Maintenance): <strong className="text-rose-400">{inactiveCount}</strong>
                </p>
              </div>

              <div className="flex items-center gap-2">
                <button
                  type="button"
                  id="btn-toggle-audi-status"
                  onClick={handleToggleAudiStatus}
                  className={`px-3 py-1.5 rounded-xl text-xs font-bold border transition-all cursor-pointer ${
                    formData.auditoriumStatus === 'ACTIVE'
                      ? 'bg-amber-500/10 hover:bg-amber-500/20 text-amber-300 border-amber-500/30'
                      : 'bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-300 border-emerald-500/30'
                  }`}
                >
                  {formData.auditoriumStatus === 'ACTIVE' ? 'Deactivate Screen' : 'Reactivate Screen'}
                </button>
              </div>
            </div>

            {/* Curved Projection Screen Display */}
            <div className="py-2">
              <div className="w-4/5 mx-auto h-2 bg-gradient-to-r from-indigo-500 via-emerald-400 to-indigo-500 rounded-full shadow-[0_0_20px_rgba(16,185,129,0.4)]" />
              <p className="text-center text-[10px] text-slate-400 uppercase tracking-widest mt-2 font-semibold">
                CURVED SCREEN PROJECTION DIRECTION
              </p>
            </div>

            {/* FIX 2: Visual Designer: If 0 sections exist, show clean canvas prompting "+ Add Section" */}
            {formData.sections.length === 0 ? (
              <div className="py-14 px-6 text-center space-y-3 bg-[#0A0D14]/80 rounded-2xl border border-dashed border-white/10">
                <Armchair className="w-12 h-12 text-slate-600 mx-auto" />
                <h3 className="text-base font-bold text-slate-200">No Sections Configured in this Auditorium</h3>
                <p className="text-xs text-slate-400 max-w-sm mx-auto">
                  This auditorium grid ({formData.rows} rows × {formData.columns} columns) has 0 seating tiers defined. Click &ldquo;+ Add Section&rdquo; on the right to assign rows (e.g. Royal Lounger, Platinum, Gold).
                </p>
                <button
                  type="button"
                  id="btn-empty-add-section"
                  onClick={() => setShowAddSectionModal(true)}
                  className="px-4 py-2 rounded-xl bg-emerald-500/20 hover:bg-emerald-500/30 text-emerald-300 border border-emerald-500/40 text-xs font-bold inline-flex items-center gap-1.5 transition-all cursor-pointer"
                >
                  <Plus className="w-4 h-4" />
                  <span>+ Add First Section</span>
                </button>
              </div>
            ) : (
              /* Physical Seats Grouped by Parent Section */
              <div className="space-y-5 py-4 px-3 bg-[#0A0D14]/80 rounded-2xl border border-white/5 max-h-[520px] overflow-y-auto overflow-x-auto">
                {seatsGroupedBySection.map(({ section, rows }) => {
                  const isSecInactive = section.sectionStatus === 'INACTIVE';
                  return (
                    <div key={section.sectionId} className="space-y-2 border-b border-white/5 pb-4 last:border-b-0">
                      {/* Section Header */}
                      <div className="flex items-center justify-between text-xs px-2 mb-2">
                        <span className="font-bold text-slate-200 flex items-center gap-1.5">
                          <Armchair className="w-3.5 h-3.5 text-emerald-400" />
                          <span>Section: {section.sectionName}</span>
                          <span className="text-[10px] text-slate-400">
                            (Rows {getRowLetter(section.startRow)}–{getRowLetter(section.endRow)})
                          </span>
                        </span>
                        <span
                          className={`text-[10px] px-2 py-0.5 rounded font-bold border ${
                            isSecInactive
                              ? 'bg-rose-500/15 text-rose-300 border-rose-500/30'
                              : 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30'
                          }`}
                        >
                          Status: {section.sectionStatus}
                        </span>
                      </div>

                      {/* Rows inside this section */}
                      {rows.map(([rowName, rowSeats]) => (
                        <div key={rowName} className="flex items-center gap-2 justify-center py-1">
                          <span className="w-8 text-center text-xs font-bold text-slate-400 select-none shrink-0 sticky left-0 bg-[#0A0D14] py-1 z-10">
                            Row {rowName}
                          </span>

                          <div className="flex items-center gap-1.5 flex-nowrap min-w-max">
                            {rowSeats.map((seat) => {
                              const isInactive = seat.status === 'INACTIVE' || seat.seatStatus === 'INACTIVE';
                              return (
                                <button
                                  key={seat.id}
                                  type="button"
                                  id={`seat-${seat.id}`}
                                  data-seat-id={seat.id}
                                  data-seat-status={isInactive ? 'INACTIVE' : 'ACTIVE'}
                                  data-section-id={section.sectionId}
                                  onClick={() => handleToggleSeat(seat.id)}
                                  title={`Seat ${seat.label || seat.id} (${isInactive ? 'INACTIVE' : 'ACTIVE'}) - Click to toggle status`}
                                  className={`w-7 h-7 shrink-0 rounded-lg flex items-center justify-center text-[10px] font-bold transition-all cursor-pointer ${
                                    isInactive
                                      ? 'bg-slate-700/60 border border-slate-600 text-slate-400 line-through'
                                      : 'bg-emerald-500/20 border border-emerald-500/40 text-emerald-200 hover:bg-emerald-500/35 hover:scale-105'
                                  }`}
                                >
                                  {isInactive ? <X className="w-3.5 h-3.5 text-rose-400" /> : seat.seatPosition}
                                </button>
                              );
                            })}
                          </div>

                          <span className="w-8 text-center text-xs font-bold text-slate-400 select-none shrink-0 py-1">
                            Row {rowName}
                          </span>
                        </div>
                      ))}
                    </div>
                  );
                })}
              </div>
            )}

            {/* Legend */}
            <div className="flex flex-wrap items-center justify-center gap-8 text-xs text-slate-400 pt-2 border-t border-white/5">
              <span className="flex items-center gap-2">
                <span className="w-3.5 h-3.5 rounded bg-emerald-500/30 border border-emerald-500/50" />
                Active (Available)
              </span>
              <span className="flex items-center gap-2">
                <span className="w-3.5 h-3.5 rounded bg-slate-700/60 border border-slate-600 flex items-center justify-center text-[8px] text-rose-400 font-bold">
                  ✕
                </span>
                Inactive (Maintenance Blocked)
              </span>
            </div>
          </div>

          {/* Right: Controlled Auditorium Specs & Section Management */}
          <div className="lg:col-span-4 space-y-5">
            {/* Section Management Panel */}
            <div id="panel-sections" className="p-5 rounded-3xl bg-[#0F1420] border border-white/10 space-y-4 shadow-xl">
              <div className="flex items-center justify-between pb-2 border-b border-white/10">
                <h3 className="text-sm font-bold text-white flex items-center gap-2">
                  <Layers className="w-4 h-4 text-emerald-400" />
                  <span>Sections in Auditorium</span>
                </h3>
                <button
                  type="button"
                  id="btn-add-section"
                  onClick={() => setShowAddSectionModal(true)}
                  className="px-2.5 py-1 rounded-lg bg-emerald-500/10 hover:bg-emerald-500/20 border border-emerald-500/30 text-emerald-300 text-xs font-bold transition-all flex items-center gap-1 cursor-pointer"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>+ Add Section</span>
                </button>
              </div>

              {/* FIX 3: Available Unassigned Rows Helper Badge */}
              <div
                id="badge-available-rows"
                className={`p-2.5 rounded-xl text-xs font-semibold border ${
                  availableRows.length > 0
                    ? 'bg-teal-500/10 border-teal-500/25 text-teal-300'
                    : 'bg-amber-500/10 border-amber-500/25 text-amber-300'
                }`}
              >
                {availableRowsBadge}
              </div>

              <div className="space-y-2.5 text-xs">
                {formData.sections.length === 0 ? (
                  <p className="text-slate-500 text-xs py-3 text-center">
                    No sections added yet. Click &ldquo;+ Add Section&rdquo; above.
                  </p>
                ) : (
                  formData.sections.map((sec) => {
                    const isSecInactive = sec.sectionStatus === 'INACTIVE';
                    const isEditing = editingSectionId === sec.sectionId;

                    return (
                      <div
                        key={sec.sectionId}
                        id={`section-item-${sec.sectionId}`}
                        className="p-3 rounded-2xl bg-[#0A0D14] border border-white/5 flex flex-col gap-2"
                      >
                        <div className="flex items-center justify-between">
                          {isEditing ? (
                            <div className="flex items-center gap-1 flex-1 mr-2">
                              <input
                                type="text"
                                id={`input-section-name-${sec.sectionId}`}
                                value={editingSectionName}
                                onChange={(e) => setEditingSectionName(e.target.value)}
                                className="px-2 py-1 bg-[#0F1420] border border-emerald-500 rounded-lg text-white text-xs w-full"
                              />
                              <button
                                type="button"
                                id={`btn-save-section-name-${sec.sectionId}`}
                                onClick={() => handleSaveSectionRename(sec.sectionId)}
                                className="p-1 rounded bg-emerald-500 text-white text-[10px]"
                              >
                                <Save className="w-3.5 h-3.5" />
                              </button>
                            </div>
                          ) : (
                            <div className="flex items-center gap-1.5">
                              <span className="font-bold text-white">{sec.sectionName}</span>
                              <button
                                type="button"
                                id={`btn-rename-section-${sec.sectionId}`}
                                onClick={() => {
                                  setEditingSectionId(sec.sectionId);
                                  setEditingSectionName(sec.sectionName);
                                }}
                                className="text-slate-400 hover:text-white p-0.5"
                                title="Rename Section"
                              >
                                <Edit2 className="w-3 h-3" />
                              </button>
                            </div>
                          )}

                          <span
                            className={`text-[10px] px-2 py-0.5 rounded font-bold border ${
                              isSecInactive
                                ? 'bg-rose-500/15 text-rose-300 border-rose-500/30'
                                : 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30'
                            }`}
                          >
                            {isSecInactive ? 'INACTIVE (Maintenance)' : 'ACTIVE'}
                          </span>
                        </div>

                        <div className="flex items-center justify-between text-[11px] text-slate-400 pt-1 border-t border-white/5">
                          <span>
                            Rows: <strong>{getRowLetter(sec.startRow)}–{getRowLetter(sec.endRow)}</strong>
                          </span>
                          <div className="flex items-center gap-2">
                            {/* Deactivate / Reactivate button (does NOT delete) */}
                            <button
                              type="button"
                              id={`btn-toggle-section-${sec.sectionId}`}
                              onClick={() => handleToggleSectionStatus(sec.sectionId)}
                              className={`px-2 py-0.5 rounded text-[10px] font-bold transition-colors cursor-pointer ${
                                isSecInactive
                                  ? 'bg-emerald-500/20 text-emerald-300 hover:bg-emerald-500/30'
                                  : 'bg-amber-500/20 text-amber-300 hover:bg-amber-500/30'
                              }`}
                            >
                              {isSecInactive ? 'Activate' : 'Deactivate'}
                            </button>

                            {/* Separate Delete button */}
                            <button
                              type="button"
                              id={`btn-delete-section-${sec.sectionId}`}
                              onClick={() => handleDeleteSection(sec.sectionId)}
                              className="text-slate-500 hover:text-rose-400 transition-colors p-1"
                              title="Delete Section"
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                            </button>
                          </div>
                        </div>
                      </div>
                    );
                  })
                )}
              </div>
            </div>

            {/* Auditorium Spec Form */}
            <form
              id="form-screen-specs"
              onSubmit={handleSaveConfiguration}
              className="p-5 rounded-3xl bg-[#0F1420] border border-white/10 space-y-4 shadow-xl"
            >
              <div className="flex items-center justify-between pb-2 border-b border-white/10">
                <h3 className="text-sm font-bold text-white flex items-center gap-2">
                  <Settings className="w-4 h-4 text-emerald-400" />
                  <span>Auditorium Specification</span>
                </h3>
              </div>

              <div className="space-y-3.5 text-xs">
                <div>
                  <label htmlFor="input-screen-name" className="text-slate-300 font-medium block mb-1">
                    Auditorium Name
                  </label>
                  <input
                    type="text"
                    id="input-screen-name"
                    name="auditoriumName"
                    value={formData.auditoriumName}
                    onChange={(e) => setFormData({ ...formData, auditoriumName: e.target.value })}
                    placeholder="e.g. Audi 1"
                    className="w-full px-3 py-2 rounded-xl bg-[#0A0D14] border border-white/10 focus:border-emerald-500 text-white font-semibold transition-colors focus:outline-none"
                  />
                </div>

                {/* Grid Dimensions */}
                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="input-screen-rows" className="text-slate-300 font-medium block mb-1">
                      Grid Rows (A..Z)
                    </label>
                    <input
                      type="number"
                      id="input-screen-rows"
                      name="rows"
                      min="1"
                      max="26"
                      value={formData.rows}
                      onChange={(e) => handleDimensionChange('rows', e.target.value)}
                      className="w-full px-3 py-2 rounded-xl bg-[#0A0D14] border border-white/10 focus:border-emerald-500 text-white font-bold transition-colors focus:outline-none"
                    />
                  </div>

                  <div>
                    <label htmlFor="input-screen-columns" className="text-slate-300 font-medium block mb-1">
                      Grid Columns (1..30)
                    </label>
                    <input
                      type="number"
                      id="input-screen-columns"
                      name="columns"
                      min="1"
                      max="30"
                      value={formData.columns}
                      onChange={(e) => handleDimensionChange('columns', e.target.value)}
                      className="w-full px-3 py-2 rounded-xl bg-[#0A0D14] border border-white/10 focus:border-emerald-500 text-white font-bold transition-colors focus:outline-none"
                    />
                  </div>
                </div>

                <div>
                  <label htmlFor="select-screen-status" className="text-slate-300 font-medium block mb-1">
                    Auditorium Status
                  </label>
                  <select
                    id="select-screen-status"
                    name="auditoriumStatus"
                    value={formData.auditoriumStatus}
                    onChange={(e) => setFormData({ ...formData, auditoriumStatus: e.target.value })}
                    className="w-full px-3 py-2 rounded-xl bg-[#0A0D14] border border-white/10 focus:border-emerald-500 text-emerald-400 font-semibold transition-colors focus:outline-none cursor-pointer"
                  >
                    <option value="ACTIVE">ACTIVE</option>
                    <option value="INACTIVE">INACTIVE</option>
                  </select>
                </div>

                <div className="p-3 rounded-xl bg-white/5 border border-white/5 flex items-center justify-between text-xs">
                  <span className="text-slate-400">Total Matrix Capacity:</span>
                  <span className="text-emerald-400 font-bold">
                    {formData.rows * formData.columns} Seats ({formData.rows} rows × {formData.columns} cols)
                  </span>
                </div>

                <button
                  type="submit"
                  id="btn-save-specs-panel"
                  className="w-full py-2.5 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-white font-bold text-xs shadow-lg shadow-emerald-500/20 transition-all cursor-pointer flex items-center justify-center gap-1.5"
                >
                  <Save className="w-4 h-4" />
                  <span>Save Auditorium Configuration</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* FIX 3: Modal for "+ Add Section" with Non-Overlapping Row Protection */}
      {showAddSectionModal && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-sm bg-[#0F1420] border border-white/15 rounded-3xl p-5 shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-sm font-bold text-white flex items-center gap-2">
                <Layers className="w-4 h-4 text-emerald-400" />
                <span>Add Section in Auditorium</span>
              </h3>
              <button
                type="button"
                onClick={() => setShowAddSectionModal(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {availableRows.length === 0 ? (
              <div className="p-4 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs text-center space-y-2">
                <AlertTriangle className="w-6 h-6 mx-auto text-amber-400" />
                <p className="font-bold">All rows are currently assigned</p>
                <p className="text-[11px] text-slate-400">
                  Every row in this auditorium is already allocated to a section. Increase grid rows or delete an existing section first.
                </p>
                <button
                  type="button"
                  onClick={() => setShowAddSectionModal(false)}
                  className="mt-2 px-4 py-1.5 rounded-xl bg-white/10 text-white text-xs font-semibold"
                >
                  Close
                </button>
              </div>
            ) : (
              <form onSubmit={handleAddSection} className="space-y-3 text-xs">
                <div>
                  <label className="text-slate-300 font-semibold block mb-1">
                    Section Name <span className="text-rose-400">*</span>
                  </label>
                  <input
                    type="text"
                    required
                    id="input-new-section-name"
                    value={newSectionData.sectionName}
                    onChange={(e) => setNewSectionData({ ...newSectionData, sectionName: e.target.value })}
                    placeholder="e.g. Royal Lounger"
                    className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 font-semibold"
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="text-slate-300 font-semibold block mb-1">Start Row</label>
                    <select
                      id="select-section-start-row"
                      value={newSectionData.startRow}
                      onChange={(e) => {
                        const val = Number(e.target.value);
                        setNewSectionData((prev) => ({
                          ...prev,
                          startRow: val,
                          endRow: val,
                        }));
                      }}
                      className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 cursor-pointer"
                    >
                      {availableRows.map((r) => (
                        <option key={r} value={r}>
                          Row {getRowLetter(r)}
                        </option>
                      ))}
                    </select>
                  </div>

                  <div>
                    <label className="text-slate-300 font-semibold block mb-1">End Row</label>
                    <select
                      id="select-section-end-row"
                      value={newSectionData.endRow}
                      onChange={(e) => setNewSectionData({ ...newSectionData, endRow: Number(e.target.value) })}
                      className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 cursor-pointer"
                    >
                      {validEndRowOptions.map((r) => (
                        <option key={r} value={r}>
                          Row {getRowLetter(r)}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>

                <div className="p-2.5 rounded-xl bg-white/5 border border-white/5 text-[11px] text-slate-400">
                  Range: <strong>Row {getRowLetter(newSectionData.startRow)} – Row {getRowLetter(newSectionData.endRow)}</strong> ({Number(newSectionData.endRow) - Number(newSectionData.startRow) + 1} rows, {(Number(newSectionData.endRow) - Number(newSectionData.startRow) + 1) * formData.columns} seats)
                </div>

                <div className="flex items-center justify-end gap-2 pt-2">
                  <button
                    type="button"
                    onClick={() => setShowAddSectionModal(false)}
                    className="px-3 py-1.5 rounded-xl text-slate-400 hover:text-white"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    id="btn-confirm-add-section"
                    className="px-4 py-1.5 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-white font-bold cursor-pointer"
                  >
                    Add Section
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      )}

      {/* Modal for "+ Add New Screen" (Auditorium) */}
      {showAddModal && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-md bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-5">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <Plus className="w-5 h-5 text-emerald-400" />
                <span>Add New Auditorium</span>
              </h3>
              <button
                type="button"
                onClick={() => setShowAddModal(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white hover:bg-white/10"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleCreateNewScreen} className="space-y-4 text-xs">
              <div>
                <label className="text-slate-300 font-semibold block mb-1">
                  Auditorium Name <span className="text-rose-400">*</span>
                </label>
                <input
                  type="text"
                  required
                  id="modal-new-screen-name"
                  value={newScreenData.auditoriumName}
                  onChange={(e) => setNewScreenData({ ...newScreenData, auditoriumName: e.target.value })}
                  placeholder="e.g. Audi 1"
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 font-semibold"
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-slate-300 font-semibold block mb-1">Grid Rows</label>
                  <input
                    type="number"
                    min="1"
                    max="26"
                    id="modal-new-screen-rows"
                    value={newScreenData.rows}
                    onChange={(e) => setNewScreenData({ ...newScreenData, rows: e.target.value })}
                    className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 font-bold"
                  />
                </div>

                <div>
                  <label className="text-slate-300 font-semibold block mb-1">Grid Columns</label>
                  <input
                    type="number"
                    min="1"
                    max="30"
                    id="modal-new-screen-columns"
                    value={newScreenData.columns}
                    onChange={(e) => setNewScreenData({ ...newScreenData, columns: e.target.value })}
                    className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 font-bold"
                  />
                </div>
              </div>

              <div>
                <label className="text-slate-300 font-semibold block mb-1">Auditorium Status</label>
                <select
                  id="modal-select-status"
                  value={newScreenData.auditoriumStatus}
                  onChange={(e) => setNewScreenData({ ...newScreenData, auditoriumStatus: e.target.value })}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-emerald-400 focus:outline-none focus:border-emerald-500 font-semibold cursor-pointer"
                >
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="INACTIVE">INACTIVE</option>
                </select>
              </div>

              <div className="p-3 rounded-xl bg-white/5 border border-white/5 text-[11px] text-slate-400 flex items-center justify-between">
                <span>Calculated Initial Capacity:</span>
                <span className="text-emerald-400 font-bold">
                  {(Number(newScreenData.rows) || 8) * (Number(newScreenData.columns) || 12)} Seats (0 Sections)
                </span>
              </div>

              <div className="flex items-center justify-end gap-2.5 pt-2">
                <button
                  type="button"
                  onClick={() => setShowAddModal(false)}
                  className="px-4 py-2 rounded-xl text-slate-400 hover:text-white hover:bg-white/5"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  id="modal-btn-confirm-add"
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-emerald-500 to-teal-600 hover:from-emerald-400 hover:to-teal-500 text-white font-bold shadow-lg shadow-emerald-500/20 cursor-pointer"
                >
                  Add Auditorium
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
