import React, { useState, useMemo, useEffect, useCallback } from 'react';
import { 
  Users, 
  Search, 
  Filter, 
  ShieldAlert, 
  CheckCircle2, 
  UserCheck, 
  KeyRound, 
  X, 
  AlertTriangle, 
  Eye, 
  EyeOff, 
  RefreshCw,
  UserX,
  Lock,
  Mail,
  Shield,
  Clock,
  Sparkles,
  Edit3,
  Trash2
} from 'lucide-react';
import { userApi, getAdminSession, clearAdminSession } from '../services/api';

const normalizeUser = (u) => ({
  userId: u.userId,
  name: u.fullName || u.name || 'Unnamed User',
  fullName: u.fullName || u.name || 'Unnamed User',
  dob: u.dob || '1995-01-01',
  email: u.email,
  phoneNumber: u.phoneNumber || '',
  role: u.role,
  accountStatus: u.accountStatus,
  authVersion: u.authVersion != null ? u.authVersion : 1,
  createdAt: u.createdAt ? (typeof u.createdAt === 'string' && u.createdAt.includes('T') ? u.createdAt.split('T')[0] : u.createdAt) : '2026-01-01',
  lastLogin: u.updatedAt ? new Date(u.updatedAt).toLocaleTimeString() : 'Active',
});

export const UserAccessControl = ({ triggerToast }) => {
  const [users, setUsers] = useState([]);
  const [isLoadingUsers, setIsLoadingUsers] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');

  // Confirmation Modal State for Suspend
  const [suspendTargetUser, setSuspendTargetUser] = useState(null);
  const [isSuspending, setIsSuspending] = useState(false);

  // Reset Password Modal State
  const [resetTargetUser, setResetTargetUser] = useState(null);
  const [newPassword, setNewPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [isResetting, setIsResetting] = useState(false);
  const [passwordError, setPasswordError] = useState('');

  // Edit User Modal State (PUT /api/users/:userId)
  const [editTargetUser, setEditTargetUser] = useState(null);
  const [editForm, setEditForm] = useState({ fullName: '', dob: '', email: '', phoneNumber: '' });
  const [isUpdatingUser, setIsUpdatingUser] = useState(false);
  const [editUserError, setEditUserError] = useState('');

  // Delete User Modal State (DELETE /api/users/:userId)
  const [deleteTargetUser, setDeleteTargetUser] = useState(null);
  const [isDeletingUser, setIsDeletingUser] = useState(false);

  const fetchUsers = useCallback(async () => {
    setIsLoadingUsers(true);
    try {
      const res = await userApi.getUsers();
      if (Array.isArray(res)) {
        setUsers(res.map(normalizeUser));
      }
    } catch (err) {
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Failed to load users',
          message: err.message || 'Unable to retrieve user directory'
        });
      }
    } finally {
      setIsLoadingUsers(false);
    }
  }, [triggerToast]);

  useEffect(() => {
    fetchUsers();
  }, [fetchUsers]);

  // Filtered users calculation
  const filteredUsers = useMemo(() => {
    return users.filter(user => {
      const query = searchQuery.trim().toLowerCase();
      const matchesSearch = query === '' || 
        user.name.toLowerCase().includes(query) || 
        user.email.toLowerCase().includes(query) ||
        user.userId.toString().includes(query);

      const matchesRole = roleFilter === 'ALL' || user.role === roleFilter;
      const matchesStatus = statusFilter === 'ALL' || user.accountStatus === statusFilter;

      return matchesSearch && matchesRole && matchesStatus;
    });
  }, [users, searchQuery, roleFilter, statusFilter]);

  // Handler: Confirm Suspend (PUT /api/users/{userId}/suspend)
  const handleConfirmSuspend = async () => {
    if (!suspendTargetUser) return;
    setIsSuspending(true);

    try {
      await userApi.suspendUser(suspendTargetUser.userId);
      await fetchUsers();

      if (triggerToast) {
        triggerToast({
          type: 'warning',
          title: 'User Suspended',
          message: `User ${suspendTargetUser.email} has been suspended. Active sessions revoked.`
        });
      }
      setSuspendTargetUser(null);
    } catch (err) {
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Suspend Failed',
          message: err.message || 'Unable to suspend user account.'
        });
      }
    } finally {
      setIsSuspending(false);
    }
  };

  // Handler: Reactivate (PUT /api/users/{userId}/reactivate)
  const handleReactivate = async (user) => {
    try {
      await userApi.reactivateUser(user.userId);
      await fetchUsers();

      if (triggerToast) {
        triggerToast({
          type: 'success',
          title: 'User Reactivated',
          message: `User ${user.email} has been successfully reactivated.`
        });
      }
    } catch (err) {
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Reactivation Failed',
          message: err.message || 'Unable to reactivate user account.'
        });
      }
    }
  };

  // Handler: Reset Password (POST /api/users/{userId}/reset-password)
  const handleResetPasswordSubmit = async (e) => {
    e.preventDefault();
    if (!resetTargetUser) return;

    if (!newPassword || newPassword.length < 8) {
      setPasswordError('New password must be at least 8 characters long.');
      return;
    }

    setIsResetting(true);
    setPasswordError('');

    try {
      await userApi.resetPassword(resetTargetUser.userId, newPassword);
      await fetchUsers();

      const currentStoredUser = getAdminSession() || {};

      const isSelf = currentStoredUser?.userId === resetTargetUser.userId || 
                     currentStoredUser?.email === resetTargetUser.email;

      if (triggerToast) {
        triggerToast({
          type: 'success',
          title: 'Password Reset & Sessions Revoked',
          message: `Password reset successfully for ${resetTargetUser.email}. Auth version incremented and all active sessions revoked.`
        });
      }

      setResetTargetUser(null);
      setNewPassword('');

      if (isSelf) {
        setTimeout(() => {
          clearAdminSession();
          window.location.reload();
        }, 1200);
      }
    } catch (err) {
      setPasswordError(err.message || 'Failed to securely reset password.');
      if (triggerToast) {
        triggerToast({
          type: 'error',
          title: 'Password Reset Failed',
          message: err.message || 'Unable to reset user password.'
        });
      }
    } finally {
      setIsResetting(false);
    }
  };

  // Handler: Edit User (PUT /api/users/{userId})
  const handleOpenEditUser = (user) => {
    setEditTargetUser(user);
    setEditForm({
      fullName: user.fullName || '',
      dob: user.dob || '1995-01-01',
      email: user.email || '',
      phoneNumber: user.phoneNumber || '',
    });
    setEditUserError('');
  };

  const handleEditUserSubmit = async (e) => {
    e.preventDefault();
    if (!editTargetUser) return;
    setIsUpdatingUser(true);
    setEditUserError('');
    try {
      await userApi.updateUser(editTargetUser.userId, {
        fullName: editForm.fullName.trim(),
        dob: editForm.dob.trim(),
        email: editForm.email.trim(),
        phoneNumber: editForm.phoneNumber.trim() || null,
      });
      await fetchUsers();
      triggerToast?.({
        type: 'success',
        title: 'User Updated',
        message: `Profile updated for USR-${editTargetUser.userId}.`,
      });
      setEditTargetUser(null);
    } catch (err) {
      setEditUserError(err.message || 'Failed to update user.');
      triggerToast?.({
        type: 'error',
        title: 'Update Failed',
        message: err.message || 'Unable to update user profile.',
      });
    } finally {
      setIsUpdatingUser(false);
    }
  };

  // Handler: Delete User (DELETE /api/users/{userId})
  const handleConfirmDeleteUser = async () => {
    if (!deleteTargetUser) return;
    setIsDeletingUser(true);
    try {
      await userApi.deleteUser(deleteTargetUser.userId);
      await fetchUsers();
      triggerToast?.({
        type: 'warning',
        title: 'User Deleted',
        message: `User ${deleteTargetUser.email} transitioned to DISABLED and active tokens revoked.`,
      });
      setDeleteTargetUser(null);
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Delete Failed',
        message: err.message || 'Unable to delete user.',
      });
    } finally {
      setIsDeletingUser(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Header and Summary Bar */}
      <div className="p-6 rounded-2xl bg-[#090910]/90 border border-white/[0.08] backdrop-blur-xl shadow-xl flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full bg-purple-500/10 border border-purple-500/20 text-[10px] font-mono uppercase text-purple-300 font-semibold mb-2">
            <Users className="w-3.5 h-3.5" />
            <span>IAM Operations • UserController</span>
          </div>
          <h2 className="text-xl sm:text-2xl font-bold tracking-tight text-white flex items-center gap-2.5">
            User Moderation & Access Control
          </h2>
          <p className="text-xs text-gray-400 mt-1">
            Enterprise RBAC governing CineSwift customers, theatrical venue hosts, and root administrators.
          </p>
        </div>

        {/* Quick Stat Counter Pills */}
        <div className="flex items-center gap-2.5">
          <div className="px-3 py-1.5 rounded-xl bg-white/[0.03] border border-white/[0.06] text-center">
            <div className="text-[10px] font-mono text-gray-500 uppercase">Total Users</div>
            <div className="text-sm font-bold text-white font-mono">{users.length}</div>
          </div>
          <div className="px-3 py-1.5 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-center">
            <div className="text-[10px] font-mono text-emerald-400 uppercase">Active</div>
            <div className="text-sm font-bold text-emerald-400 font-mono">
              {users.filter(u => u.accountStatus === 'ACTIVE').length}
            </div>
          </div>
          <div className="px-3 py-1.5 rounded-xl bg-rose-500/10 border border-rose-500/20 text-center">
            <div className="text-[10px] font-mono text-rose-400 uppercase">Suspended</div>
            <div className="text-sm font-bold text-rose-400 font-mono">
              {users.filter(u => u.accountStatus === 'SUSPENDED').length}
            </div>
          </div>
          <button
            onClick={fetchUsers}
            disabled={isLoadingUsers}
            title="Refresh user directory from backend"
            className="p-2.5 rounded-xl bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.08] text-gray-400 hover:text-white transition-all disabled:opacity-50"
          >
            <RefreshCw className={`w-4 h-4 ${isLoadingUsers ? 'animate-spin text-purple-400' : ''}`} />
          </button>
        </div>
      </div>

      {/* Control Bar: Search & Filters */}
      <div className="p-4 rounded-xl bg-[#090910]/85 border border-white/[0.08] backdrop-blur-xl flex flex-col sm:flex-row gap-3 items-center justify-between">
        {/* Search Bar */}
        <div className="relative w-full sm:w-80">
          <Search className="w-4 h-4 text-gray-500 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            placeholder="Search by name, email, or ID..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-10 pr-4 py-2 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-500 focus:outline-none focus:border-purple-500/80 transition-all font-mono"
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

        {/* Filter Dropdowns */}
        <div className="flex items-center gap-3 w-full sm:w-auto">
          {/* Role Filter */}
          <div className="flex items-center gap-2 w-1/2 sm:w-auto">
            <label htmlFor="role-filter" className="text-[11px] font-mono text-gray-400 whitespace-nowrap hidden lg:inline">
              Role:
            </label>
            <select
              id="role-filter"
              aria-label="Filter by Role"
              value={roleFilter}
              onChange={(e) => setRoleFilter(e.target.value)}
              className="w-full sm:w-36 px-3 py-2 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-gray-200 focus:outline-none focus:border-purple-500/80 font-mono"
            >
              <option value="ALL">All Roles</option>
              <option value="CUSTOMER">CUSTOMER</option>
              <option value="HOST">HOST</option>
              <option value="ADMIN">ADMIN</option>
            </select>
          </div>

          {/* Status Filter */}
          <div className="flex items-center gap-2 w-1/2 sm:w-auto">
            <label htmlFor="status-filter" className="text-[11px] font-mono text-gray-400 whitespace-nowrap hidden lg:inline">
              Status:
            </label>
            <select
              id="status-filter"
              aria-label="Filter by Status"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="w-full sm:w-36 px-3 py-2 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-gray-200 focus:outline-none focus:border-purple-500/80 font-mono"
            >
              <option value="ALL">All Status</option>
              <option value="ACTIVE">ACTIVE</option>
              <option value="SUSPENDED">SUSPENDED</option>
              <option value="DISABLED">DISABLED</option>
            </select>
          </div>
        </div>
      </div>

      {/* User Management Table */}
      <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                <th className="py-3.5 px-5 font-semibold">User ID</th>
                <th className="py-3.5 px-5 font-semibold">Name</th>
                <th className="py-3.5 px-5 font-semibold">Email</th>
                <th className="py-3.5 px-5 font-semibold">Role</th>
                <th className="py-3.5 px-5 font-semibold">Status</th>
                <th className="py-3.5 px-5 font-semibold text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.04]">
              {filteredUsers.length === 0 ? (
                <tr>
                  <td colSpan="6" className="py-12 text-center text-gray-500 font-mono">
                    <UserX className="w-8 h-8 mx-auto mb-2 opacity-40 text-gray-400" />
                    <span>No platform users matching criteria.</span>
                  </td>
                </tr>
              ) : (
                filteredUsers.map((user) => {
                  // Role Badge Styling
                  let roleBadgeStyle = 'bg-gray-500/10 text-gray-300 border-gray-500/20';
                  if (user.role === 'ADMIN') {
                    roleBadgeStyle = 'bg-gradient-to-r from-red-600/20 to-purple-600/20 text-purple-300 border-purple-500/40 shadow-[0_0_10px_rgba(168,85,247,0.15)]';
                  } else if (user.role === 'HOST') {
                    roleBadgeStyle = 'bg-amber-500/15 text-amber-300 border-amber-500/30';
                  }

                  // Status Badge Styling
                  let statusBadgeStyle = 'bg-gray-500/10 text-gray-400 border-gray-500/20';
                  let statusDot = 'bg-gray-400';
                  if (user.accountStatus === 'ACTIVE') {
                    statusBadgeStyle = 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30';
                    statusDot = 'bg-emerald-400';
                  } else if (user.accountStatus === 'SUSPENDED') {
                    statusBadgeStyle = 'bg-rose-500/15 text-rose-400 border-rose-500/30';
                    statusDot = 'bg-rose-400 animate-pulse';
                  }

                  return (
                    <tr 
                      key={user.userId}
                      className="hover:bg-white/[0.02] transition-colors group"
                    >
                      {/* User ID */}
                      <td className="py-3.5 px-5 font-mono text-gray-400 font-medium">
                        USR-{user.userId}
                      </td>

                      {/* Name */}
                      <td className="py-3.5 px-5">
                        <div className="font-semibold text-white tracking-wide">
                          {user.name}
                        </div>
                        <div className="text-[10px] font-mono text-gray-500">
                          Auth v{user.authVersion} • Joined {user.createdAt}
                        </div>
                      </td>

                      {/* Email */}
                      <td className="py-3.5 px-5 font-mono text-gray-300">
                        {user.email}
                      </td>

                      {/* Role */}
                      <td className="py-3.5 px-5">
                        <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${roleBadgeStyle}`}>
                          {user.role}
                        </span>
                      </td>

                      {/* Status */}
                      <td className="py-3.5 px-5">
                        <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${statusBadgeStyle}`}>
                          <span className={`w-1.5 h-1.5 rounded-full ${statusDot}`} />
                          {user.accountStatus}
                        </span>
                      </td>

                      {/* Actions */}
                      <td className="py-3.5 px-5 text-right">
                        <div className="inline-flex items-center gap-2 justify-end">
                          {/* Suspend Action (only if role !== 'ADMIN' and accountStatus === 'ACTIVE') */}
                          {user.role !== 'ADMIN' && user.accountStatus === 'ACTIVE' && (
                            <button
                              onClick={() => setSuspendTargetUser(user)}
                              aria-label={`Suspend user ${user.name}`}
                              className="px-2.5 py-1 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 text-[11px] font-medium text-rose-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                            >
                              <ShieldAlert className="w-3 h-3" />
                              <span>Suspend</span>
                            </button>
                          )}

                          {/* Reactivate Action (if accountStatus === 'SUSPENDED') */}
                          {user.accountStatus === 'SUSPENDED' && (
                            <button
                              onClick={() => handleReactivate(user)}
                              aria-label={`Reactivate user ${user.name}`}
                              className="px-2.5 py-1 rounded-lg bg-emerald-500/10 hover:bg-emerald-500/20 border border-emerald-500/30 text-[11px] font-medium text-emerald-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                            >
                              <UserCheck className="w-3 h-3" />
                              <span>Reactivate</span>
                            </button>
                          )}

                          {/* Reset Password Action (Key icon) */}
                          <button
                            onClick={() => {
                              setResetTargetUser(user);
                              setNewPassword('');
                              setPasswordError('');
                            }}
                            aria-label={`Reset password for ${user.name}`}
                            className="px-2.5 py-1 rounded-lg bg-purple-500/10 hover:bg-purple-500/20 border border-purple-500/30 text-[11px] font-medium text-purple-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                          >
                            <KeyRound className="w-3 h-3" />
                            <span>Reset Password</span>
                          </button>

                          {/* Edit User Action */}
                          <button
                            onClick={() => handleOpenEditUser(user)}
                            aria-label={`Edit user ${user.name}`}
                            className="px-2.5 py-1 rounded-lg bg-blue-500/10 hover:bg-blue-500/20 border border-blue-500/30 text-[11px] font-medium text-blue-300 hover:text-white transition-all active:scale-95 flex items-center gap-1"
                          >
                            <Edit3 className="w-3 h-3" />
                            <span>Edit</span>
                          </button>

                          {/* Delete User Action (only non-ADMIN active/suspended users) */}
                          {user.role !== 'ADMIN' && user.accountStatus !== 'DISABLED' && (
                            <button
                              onClick={() => setDeleteTargetUser(user)}
                              aria-label={`Delete user ${user.name}`}
                              className="px-2.5 py-1 rounded-lg bg-white/[0.04] hover:bg-rose-500/20 border border-white/[0.08] hover:border-rose-500/30 text-[11px] font-medium text-gray-300 hover:text-rose-200 transition-all active:scale-95 flex items-center gap-1"
                            >
                              <Trash2 className="w-3 h-3" />
                              <span>Delete</span>
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* CONFIRMATION MODAL: Suspend User */}
      {suspendTargetUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-md rounded-2xl bg-[#0e0e16] border border-rose-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-rose-600 to-red-600" />
            
            <div className="flex items-start gap-4">
              <div className="w-10 h-10 rounded-xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400 shrink-0 mt-0.5">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div className="flex-1">
                <h3 className="text-base font-bold text-white tracking-wide">
                  Confirm User Suspension
                </h3>
                <p className="text-xs text-gray-400 mt-1 leading-relaxed">
                  Are you sure you want to suspend <span className="text-white font-semibold">{suspendTargetUser.name}</span> ({suspendTargetUser.email})?
                </p>
                <div className="mt-3 p-3 rounded-lg bg-rose-950/20 border border-rose-500/20 text-[11px] text-rose-300 font-mono">
                  • Status transitions to SUSPENDED<br />
                  • Auth version increments to invalidate active tokens<br />
                  • User is immediately blocked from login
                </div>
              </div>
            </div>

            <div className="mt-6 flex items-center justify-end gap-3 pt-4 border-t border-white/[0.08]">
              <button
                type="button"
                onClick={() => setSuspendTargetUser(null)}
                disabled={isSuspending}
                className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmSuspend}
                disabled={isSuspending}
                className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(244,63,94,0.3)] disabled:opacity-50 flex items-center gap-1.5"
              >
                {isSuspending ? (
                  <>
                    <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                    <span>Suspending...</span>
                  </>
                ) : (
                  <>
                    <ShieldAlert className="w-3.5 h-3.5" />
                    <span>Confirm Suspend</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: Reset Password (POST /api/users/{userId}/reset-password) */}
      {resetTargetUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-md rounded-2xl bg-[#0e0e16] border border-purple-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-purple-600 via-rose-600 to-red-600" />
            
            <div className="flex items-center justify-between mb-4">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl bg-purple-500/10 border border-purple-500/20 flex items-center justify-center text-purple-400">
                  <KeyRound className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-white tracking-wide">
                    Reset User Password
                  </h3>
                  <p className="text-[11px] text-gray-400 font-mono">
                    USR-{resetTargetUser.userId} • {resetTargetUser.email}
                  </p>
                </div>
              </div>
              <button
                onClick={() => setResetTargetUser(null)}
                className="text-gray-400 hover:text-white p-1 rounded-lg"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleResetPasswordSubmit} className="space-y-4">
              <div>
                <label 
                  htmlFor="new-user-password" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  New Password (min 8 characters)
                </label>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-gray-500">
                    <Lock className="w-4 h-4" />
                  </div>
                  <input
                    id="new-user-password"
                    type={showPassword ? 'text' : 'password'}
                    required
                    minLength={8}
                    value={newPassword}
                    onChange={(e) => {
                      setNewPassword(e.target.value);
                      if (passwordError) setPasswordError('');
                    }}
                    placeholder="Enter new 8+ character password"
                    className="w-full pl-10 pr-11 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-xs text-white placeholder-gray-600 focus:outline-none focus:border-purple-500/80 font-mono"
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    aria-label={showPassword ? "Hide password" : "Show password"}
                    className="absolute inset-y-0 right-0 pr-3.5 flex items-center text-gray-500 hover:text-gray-300"
                  >
                    {showPassword ? (
                      <EyeOff className="w-4 h-4" />
                    ) : (
                      <Eye className="w-4 h-4" />
                    )}
                  </button>
                </div>
                {passwordError && (
                  <p className="text-xs text-rose-400 mt-1 font-mono">{passwordError}</p>
                )}
              </div>

              <div className="p-3 rounded-lg bg-white/[0.02] border border-white/[0.05] text-[11px] text-gray-400 font-mono">
                Submitting updates the credential hash and increments <span className="text-purple-300">authVersion</span>, revoking all existing session tokens.
              </div>

              <div className="flex items-center justify-end gap-3 pt-3 border-t border-white/[0.08]">
                <button
                  type="button"
                  onClick={() => setResetTargetUser(null)}
                  disabled={isResetting}
                  className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isResetting}
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:to-purple-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(168,85,247,0.3)] disabled:opacity-50 flex items-center gap-1.5"
                >
                  {isResetting ? (
                    <>
                      <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                      <span>Updating Credentials...</span>
                    </>
                  ) : (
                    <>
                      <KeyRound className="w-3.5 h-3.5" />
                      <span>Confirm Reset Password</span>
                    </>
                  )}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL: Edit User (PUT /api/users/{userId}) */}
      {editTargetUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-md rounded-2xl bg-[#0e0e16] border border-blue-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-blue-600 to-purple-600" />
            <div className="flex items-center justify-between mb-4">
              <div>
                <h3 className="text-base font-bold text-white tracking-wide">Edit User Profile</h3>
                <p className="text-[11px] text-gray-400 font-mono">USR-{editTargetUser.userId}</p>
              </div>
              <button onClick={() => setEditTargetUser(null)} className="text-gray-400 hover:text-white p-1 rounded-lg">
                <X className="w-4 h-4" />
              </button>
            </div>
            <form onSubmit={handleEditUserSubmit} className="space-y-3 text-xs">
              {editUserError && (
                <div className="p-2.5 rounded-lg bg-rose-950/40 border border-rose-500/30 text-rose-300 font-mono">
                  {editUserError}
                </div>
              )}
              <div>
                <label htmlFor="edit-user-fullname" className="block text-[11px] font-mono text-gray-400 mb-1">Full Name *</label>
                <input
                  id="edit-user-fullname"
                  type="text"
                  required
                  value={editForm.fullName}
                  onChange={(e) => setEditForm((p) => ({ ...p, fullName: e.target.value }))}
                  className="w-full px-3 py-2 bg-[#07070b] border border-white/[0.1] rounded-xl text-white font-mono"
                />
              </div>
              <div>
                <label htmlFor="edit-user-email" className="block text-[11px] font-mono text-gray-400 mb-1">Email *</label>
                <input
                  id="edit-user-email"
                  type="email"
                  required
                  value={editForm.email}
                  onChange={(e) => setEditForm((p) => ({ ...p, email: e.target.value }))}
                  className="w-full px-3 py-2 bg-[#07070b] border border-white/[0.1] rounded-xl text-white font-mono"
                />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label htmlFor="edit-user-dob" className="block text-[11px] font-mono text-gray-400 mb-1">Date of Birth *</label>
                  <input
                    id="edit-user-dob"
                    type="date"
                    required
                    value={editForm.dob}
                    onChange={(e) => setEditForm((p) => ({ ...p, dob: e.target.value }))}
                    className="w-full px-3 py-2 bg-[#07070b] border border-white/[0.1] rounded-xl text-white font-mono"
                  />
                </div>
                <div>
                  <label htmlFor="edit-user-phone" className="block text-[11px] font-mono text-gray-400 mb-1">Phone Number</label>
                  <input
                    id="edit-user-phone"
                    type="tel"
                    value={editForm.phoneNumber}
                    onChange={(e) => setEditForm((p) => ({ ...p, phoneNumber: e.target.value }))}
                    className="w-full px-3 py-2 bg-[#07070b] border border-white/[0.1] rounded-xl text-white font-mono"
                  />
                </div>
              </div>
              <div className="flex justify-end gap-3 pt-3 border-t border-white/[0.08]">
                <button
                  type="button"
                  onClick={() => setEditTargetUser(null)}
                  className="px-4 py-2 rounded-xl bg-white/[0.05] text-gray-300"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isUpdatingUser}
                  className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-500 text-white font-semibold"
                >
                  {isUpdatingUser ? 'Saving...' : 'Save User'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* CONFIRMATION MODAL: Delete User */}
      {deleteTargetUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-md rounded-2xl bg-[#0e0e16] border border-rose-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-rose-600 to-red-600" />
            <h3 className="text-base font-bold text-white">Confirm User Deletion</h3>
            <p className="text-xs text-gray-400 mt-1">
              Disable <span className="text-white font-semibold">{deleteTargetUser.email}</span> (USR-{deleteTargetUser.userId}) and revoke all active sessions?
            </p>
            <div className="mt-6 flex justify-end gap-3 pt-4 border-t border-white/[0.08]">
              <button
                type="button"
                onClick={() => setDeleteTargetUser(null)}
                className="px-4 py-2 rounded-xl bg-white/[0.05] text-xs text-gray-300"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={isDeletingUser}
                onClick={handleConfirmDeleteUser}
                className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-500 text-xs font-semibold text-white"
              >
                {isDeletingUser ? 'Deleting...' : 'Confirm Delete User'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default UserAccessControl;
