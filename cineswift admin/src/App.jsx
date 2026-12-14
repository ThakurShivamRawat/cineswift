import React, { useCallback, useState, useEffect } from 'react';
import AdminAuthGateway from './components/AdminAuthGateway';
import AdminNavbar from './components/AdminNavbar';
import AdminSidebar from './components/AdminSidebar';
import PlatformDashboard from './components/PlatformDashboard';
import UserAccessControl from './components/UserAccessControl';
import MasterMovieCatalog from './components/MasterMovieCatalog';
import MetadataAndReleases from './components/MetadataAndReleases';
import SystemAndFinancials from './components/SystemAndFinancials';
import Toast from './components/Toast';
import { clearAdminSession, onUnauthorized } from './services/api';

export function App() {
  const [currentAdmin, setCurrentAdmin] = useState(() => {
    try {
      const stored = localStorage.getItem('cineswift_admin_session');
      return stored ? JSON.parse(stored) : null;
    } catch (e) {
      return null;
    }
  });

  const [activeTab, setActiveTab] = useState('dashboard');
  const [toast, setToast] = useState(null);

  useEffect(() => {
    const unsub = onUnauthorized(() => {
      setCurrentAdmin(null);
      setToast({
        type: 'warning',
        title: 'Session Expired',
        message: 'Your administrator session has expired or token was revoked. Please log in again.'
      });
    });
    return unsub;
  }, []);

  const triggerToast = useCallback((toastConfig) => {
    setToast(toastConfig);
  }, []);

  const handleLoginSuccess = (adminSession) => {
    setCurrentAdmin(adminSession);
    setActiveTab('dashboard');
  };

  const handleSignOut = () => {
    clearAdminSession();
    setCurrentAdmin(null);
    triggerToast({
      type: 'info',
      title: 'Session Terminated',
      message: 'You have been securely signed out. The administrative portal is locked.'
    });
  };

  /* CRITICAL RULE 1: STRICT AUTH-FIRST GATEWAY (LOGIN ONLY) */
  /* If currentAdmin is null, DO NOT render the navbar, sidebar, or dashboard */
  if (!currentAdmin) {
    return (
      <main className="min-h-screen bg-[#050505]">
        <AdminAuthGateway 
          onLoginSuccess={handleLoginSuccess}
          triggerToast={triggerToast}
        />
        <Toast toast={toast} onClose={() => setToast(null)} />
      </main>
    );
  }

  /* Render authenticated Super Admin portal layout */
  return (
    <div className="min-h-screen bg-[#050505] text-gray-100 flex flex-col font-sans">
      <AdminNavbar 
        currentAdmin={currentAdmin} 
        onSignOut={handleSignOut} 
      />

      <div className="flex-1 flex overflow-hidden">
        <AdminSidebar 
          activeTab={activeTab} 
          onSelectTab={setActiveTab} 
        />

        <main className="flex-1 overflow-y-auto p-4 sm:p-6 lg:p-8 bg-gradient-to-b from-[#050505] via-[#08080d] to-[#050505]">
          <div className="max-w-7xl mx-auto">
            {activeTab === 'dashboard' && (
              <PlatformDashboard triggerToast={triggerToast} />
            )}
            {activeTab === 'users' && <UserAccessControl triggerToast={triggerToast} />}
            {activeTab === 'catalog' && <MasterMovieCatalog triggerToast={triggerToast} />}
            {activeTab === 'metadata' && <MetadataAndReleases triggerToast={triggerToast} />}
            {activeTab === 'settings' && <SystemAndFinancials triggerToast={triggerToast} />}
          </div>
        </main>
      </div>

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

export default App;
