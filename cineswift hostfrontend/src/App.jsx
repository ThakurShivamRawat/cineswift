import React, { useState, useEffect, useCallback, useMemo } from 'react';
import HostAuthGateway from './components/HostAuthGateway';
import HostNavbar from './components/HostNavbar';
import HostSidebar from './components/HostSidebar';
import OverviewDashboard from './components/OverviewDashboard';
import ScreensModule from './components/ScreensModule';
import ShowtimeModule from './components/ShowtimeModule';
import OccupancyModule from './components/OccupancyModule';
import Toast from './components/Toast';
import OnboardVenueModal from './components/OnboardVenueModal';
import TheatreModal from './components/TheatreModal';
import HostProfileModal from './components/HostProfileModal';
import { hostAuthApi, theatreHierarchyApi, clearHostSession, onUnauthorized } from './services/api';

// Authoritative storage schema version for CineSwift Theater Host Portal
export const SCHEMA_VERSION = 'v4.0';

// FIX 1: Auto-migrate & purge stale mock localStorage objects on boot
function sanitizeStorageOnBoot() {
  try {
    // Purge legacy/stale mock screen, show, and schedule objects unconditionally
    localStorage.removeItem('cineswift_host_screens');
    localStorage.removeItem('cineswift_host_shows_by_venue_date');
    localStorage.removeItem('cineswift_host_shows_by_venue');
    localStorage.removeItem('cineswift_host_schedules');
    localStorage.removeItem('cineswift_venue_statuses');
    localStorage.removeItem('cineswift_checked_in_tickets');
    localStorage.removeItem('cineswift_gate_scan_history');
    localStorage.removeItem('cineswift_host_venues');
    localStorage.removeItem('cineswift_host_movies');
    localStorage.setItem('cineswift_host_schema_version', SCHEMA_VERSION);
  } catch (e) {
    console.warn('Storage migration skipped:', e);
  }
}
sanitizeStorageOnBoot();

export default function App() {
  // Session check on boot
  const [currentHost, setCurrentHost] = useState(() => {
    try {
      const stored = localStorage.getItem('cineswift_host_session');
      return stored ? JSON.parse(stored) : null;
    } catch {
      return null;
    }
  });

  // Venues List strictly from backend
  const [venues, setVenues] = useState([]);

  // Selected venue
  const [selectedVenueId, setSelectedVenueId] = useState(() => {
    return localStorage.getItem('cineswift_selected_venue') || null;
  });

  // Active venue object
  const currentVenue = useMemo(() => {
    if (!venues || venues.length === 0) return null;
    return venues.find((v) => String(v.id) === String(selectedVenueId)) || venues[0] || null;
  }, [venues, selectedVenueId]);

  // Modal open states
  const [isAddVenueModalOpen, setIsAddVenueModalOpen] = useState(false);
  const [isEditVenueModalOpen, setIsEditVenueModalOpen] = useState(false);
  const [isProfileModalOpen, setIsProfileModalOpen] = useState(false);

  // Navigation tab & target screen
  const [activeTab, setActiveTab] = useState('overview');
  const [targetScreenId, setTargetScreenId] = useState(null);

  // Floating Toast notification state
  const [toast, setToast] = useState(null);

  const showToast = useCallback((message, type = 'success') => {
    setToast({
      id: Date.now(),
      message,
      type,
    });
  }, []);

  // Sync Host Theatres from Backend
  const fetchHostTheatres = useCallback(async (preferredVenueId = null) => {
    if (!currentHost) return;
    try {
      const res = await theatreHierarchyApi.getMyTheatres();
      if (Array.isArray(res) && res.length > 0) {
        const mapped = res.map((t) => ({
          id: String(t.theatreId),
          theatreId: t.theatreId,
          name: t.theatreName,
          theatreName: t.theatreName,
          city: t.city,
          state: t.state,
          address: t.addressLine,
          addressLine: t.addressLine,
          locality: t.locality,
          pincode: t.pincode,
          theatreLatitude: t.theatreLatitude,
          theatreLongitude: t.theatreLongitude,
          theatreStatus: t.theatreStatus || 'ACTIVE',
        }));
        setVenues(mapped);
        const targetId = preferredVenueId || selectedVenueId;
        if (targetId && mapped.some((v) => String(v.id) === String(targetId))) {
          setSelectedVenueId(String(targetId));
        } else {
          setSelectedVenueId(mapped[0].id);
        }
      } else {
        setVenues([]);
        setSelectedVenueId(null);
      }
    } catch {
      setVenues([]);
    }
  }, [currentHost, selectedVenueId]);

  useEffect(() => {
    fetchHostTheatres();
  }, [fetchHostTheatres]);

  useEffect(() => {
    const unsub = onUnauthorized(() => {
      setCurrentHost(null);
      clearHostSession();
      showToast('Host session expired. Please sign in again.', 'warning');
    });
    return unsub;
  }, [showToast]);

  const handleAuthSuccess = (session, welcomeMsg) => {
    setCurrentHost(session);
    showToast(welcomeMsg || `Welcome to CineSwift Host Console, ${session.fullName}!`, 'success');
  };

  const handleSignOut = () => {
    clearHostSession();
    setCurrentHost(null);
    setVenues([]);
    setSelectedVenueId(null);
    setActiveTab('overview');
    showToast('Signed out of CineSwift Host Console', 'info');
  };

  const handleVenueSelect = (venueId) => {
    setSelectedVenueId(venueId);
    localStorage.setItem('cineswift_selected_venue', venueId);
    const venue = venues.find((v) => String(v.id) === String(venueId));
    showToast(`Switched active multiplex to ${venue?.theatreName || venue?.name || venueId}`, 'info');
  };

  // Theatre Lifecycle Status Toggle ('ACTIVE' <-> 'INACTIVE')
  const handleToggleTheatreStatus = async () => {
    if (!currentVenue) return;
    const currentStatus = currentVenue.theatreStatus || 'ACTIVE';
    const nextStatus = currentStatus === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';

    try {
      if (nextStatus === 'INACTIVE') {
        await theatreHierarchyApi.deactivateTheatre(currentVenue.theatreId);
      } else {
        await theatreHierarchyApi.reactivateTheatre(currentVenue.theatreId);
      }
      showToast(`${currentVenue.theatreName} is now ${nextStatus}`, nextStatus === 'ACTIVE' ? 'success' : 'warning');
      fetchHostTheatres();
    } catch (err) {
      showToast(err.message || 'Failed to update theatre status', 'error');
    }
  };

  // Edit Theatre Details
  const handleEditTheatre = async (updatedData) => {
    if (!currentVenue) return;
    try {
      await theatreHierarchyApi.updateTheatre(currentVenue.theatreId, {
        theatreName: updatedData.theatreName,
        theatreLatitude: Number(updatedData.theatreLatitude),
        theatreLongitude: Number(updatedData.theatreLongitude),
        state: updatedData.state,
        addressLine: updatedData.addressLine,
        locality: updatedData.locality,
        pincode: updatedData.pincode,
        city: updatedData.city,
      });

      setIsEditVenueModalOpen(false);
      showToast(`Theatre details updated for ${updatedData.theatreName}`, 'success');
      fetchHostTheatres();
    } catch (err) {
      showToast(err.message || 'Failed to update theatre details', 'error');
    }
  };

  // Delete Theatre
  const handleDeleteTheatre = async (venueId) => {
    if (venues.length <= 1) {
      showToast('Cannot delete the only active theatre facility', 'error');
      return;
    }

    try {
      await theatreHierarchyApi.deleteTheatre(venueId);
      showToast('Theatre removed successfully', 'info');
      fetchHostTheatres();
    } catch (err) {
      showToast(err.message || 'Failed to delete theatre', 'error');
    }
  };

  // Host Profile: Update Phone Number
  const handleUpdatePhoneNumber = async (newPhone) => {
    if (!currentHost) return;
    const hasExistingPhone = Boolean(currentHost.phoneNumber && String(currentHost.phoneNumber).trim());
    const updatedUser = hasExistingPhone
      ? await hostAuthApi.updateProfile({ phoneNumber: newPhone })
      : await hostAuthApi.updatePhoneNumber(newPhone);
    const updatedHost = {
      ...currentHost,
      ...(updatedUser || {}),
      phoneNumber: updatedUser?.phoneNumber ?? newPhone,
      accessToken: currentHost.accessToken,
    };
    setCurrentHost(updatedHost);
    try {
      localStorage.setItem('cineswift_host_session', JSON.stringify(updatedHost));
    } catch {}
    return updatedHost;
  };

  // Host Profile: Change Password
  const handleChangePassword = async (curPass, newPass) => {
    if (!currentHost) return false;
    await hostAuthApi.changePassword({ currentPassword: curPass, newPassword: newPass });
    clearHostSession();
    setCurrentHost(null);
    setVenues([]);
    setSelectedVenueId(null);
    setIsProfileModalOpen(false);
    showToast('Password updated successfully. Session revoked. Please sign in with your new password.', 'success');
    return true;
  };

  // Host Profile: Self-Deactivate Account
  const handleDeactivateAccount = async () => {
    if (!currentHost) return;
    try {
      await hostAuthApi.deactivateAccount();
      clearHostSession();
      setCurrentHost(null);
      setVenues([]);
      setSelectedVenueId(null);
      setIsProfileModalOpen(false);
      showToast('Host account has been deactivated (DISABLED).', 'info');
    } catch (err) {
      showToast(err.message || 'Failed to deactivate host account', 'error');
    }
  };

  const handleNavigateToScreens = (screenId) => {
    setTargetScreenId(screenId || null);
    setActiveTab('screens');
  };

  // FIX 2: Onboard New Multiplex Property with ZERO starter screens & ZERO default sections!
  const handleAddVenue = async (newVenueData) => {
    const rawName = (newVenueData.theatreName || newVenueData.name || 'New Multiplex').trim();
    const rawAddress = newVenueData.addressLine || newVenueData.address || 'Civil Lines';
    const rawLocality = newVenueData.locality || 'Central District';
    const rawCity = newVenueData.city || 'Gwalior';
    const rawState = newVenueData.state || 'Madhya Pradesh';
    const rawPincode = (newVenueData.pincode || '474001').toString();
    const rawLat = Number(newVenueData.theatreLatitude) || 26.2183;
    const rawLng = Number(newVenueData.theatreLongitude) || 78.1828;

    try {
      const created = await theatreHierarchyApi.createTheatre({
        theatreName: rawName,
        theatreLatitude: rawLat,
        theatreLongitude: rawLng,
        state: rawState,
        addressLine: rawAddress,
        locality: rawLocality,
        pincode: rawPincode,
        city: rawCity,
      });

      showToast(`Multiplex ${rawName} (${rawCity}) registered!`, 'success');
      const newId = created?.theatreId ? String(created.theatreId) : null;
      if (newId) {
        setSelectedVenueId(newId);
        localStorage.setItem('cineswift_selected_venue', newId);
      }
      await fetchHostTheatres(newId);
    } catch (err) {
      showToast(err.message || 'Failed to register theatre', 'error');
    }
  };

  // STRICT AUTH-FIRST GATEWAY
  if (!currentHost) {
    return (
      <main className="min-h-screen bg-[#0A0D14]">
        <HostAuthGateway
          onAuthSuccess={handleAuthSuccess}
          showToast={showToast}
        />
        <Toast toast={toast} onClose={() => setToast(null)} />
      </main>
    );
  }

  // UNLOCKED HOST CONSOLE
  return (
    <div className="min-h-screen bg-[#0A0D14] text-slate-100 flex flex-col font-sans selection:bg-emerald-500/30 selection:text-emerald-300">
      {/* Top Host Partner Navbar */}
      <HostNavbar
        currentHost={currentHost}
        venues={venues}
        selectedVenueId={selectedVenueId}
        onVenueSelect={handleVenueSelect}
        onOpenAddVenueModal={() => setIsAddVenueModalOpen(true)}
        onOpenEditVenueModal={() => setIsEditVenueModalOpen(true)}
        onDeleteVenue={handleDeleteTheatre}
        onOpenProfileModal={() => setIsProfileModalOpen(true)}
        theatreStatus={currentVenue?.theatreStatus || 'ACTIVE'}
        onToggleTheatreStatus={handleToggleTheatreStatus}
        onSignOut={handleSignOut}
      />

      <div className="flex-1 flex flex-col md:flex-row max-w-7xl w-full mx-auto">
        {/* Navigation Sidebar */}
        <HostSidebar
          activeTab={activeTab}
          onTabSelect={(tab) => setActiveTab(tab)}
        />

        {/* Dynamic Partner Module Content */}
        <main className="flex-1 p-4 sm:p-6 md:p-8 min-w-0">
          {activeTab === 'overview' && (
            <OverviewDashboard
              selectedVenueId={selectedVenueId}
              venues={venues}
              venueStatus={currentVenue?.theatreStatus || 'ACTIVE'}
              onNavigateToScreens={handleNavigateToScreens}
              onOpenAddVenueModal={() => setIsAddVenueModalOpen(true)}
            />
          )}

          {activeTab === 'screens' && (
            <ScreensModule
              selectedVenueId={selectedVenueId}
              venues={venues}
              targetScreenId={targetScreenId}
              onUpdateScreens={() => {}}
              showToast={showToast}
            />
          )}

          {activeTab === 'showtimes' && (
            <ShowtimeModule
              selectedVenueId={selectedVenueId}
              venues={venues}
              showToast={showToast}
            />
          )}

          {activeTab === 'occupancy' && (
            <OccupancyModule
              selectedVenueId={selectedVenueId}
              venues={venues}
              showToast={showToast}
            />
          )}
        </main>
      </div>

      {/* Onboard Venue Modal (Create) */}
      <OnboardVenueModal
        isOpen={isAddVenueModalOpen}
        onClose={() => setIsAddVenueModalOpen(false)}
        onAddVenue={handleAddVenue}
        showToast={showToast}
      />

      {/* Edit Theatre Modal */}
      <TheatreModal
        isOpen={isEditVenueModalOpen}
        mode="edit"
        theatreData={currentVenue}
        onClose={() => setIsEditVenueModalOpen(false)}
        onSubmit={handleEditTheatre}
        showToast={showToast}
      />

      {/* Host Profile & Security Modal */}
      <HostProfileModal
        isOpen={isProfileModalOpen}
        onClose={() => setIsProfileModalOpen(false)}
        currentHost={currentHost}
        onUpdatePhoneNumber={handleUpdatePhoneNumber}
        onChangePassword={handleChangePassword}
        onDeactivateAccount={handleDeactivateAccount}
        showToast={showToast}
      />

      {/* Floating Bottom-Right Toast */}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}
