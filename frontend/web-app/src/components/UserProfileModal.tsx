import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { X, User, Shield, KeyRound, BadgeCheck, Mail, Calendar, ArrowRight, Loader2, ShieldCheck } from 'lucide-react';
import toast from 'react-hot-toast';
import { getMyProfile, changeMyPassword, UserProfile } from '../api/authAxios';
import { useAuth } from '../context/AuthContext';

interface Props {
  isOpen: boolean;
  onClose: () => void;
}

// Role-based quick actions shown inside the user's profile
const ROLE_SHORTCUTS: { roles: string[]; title: string; subtitle: string; path: string }[] = [
  { roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN'], title: 'QA Inspection Queue', subtitle: 'Approve incoming batches & issue CoCs', path: '/qa' },
  { roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN'], title: 'First Article (FAI)', subtitle: 'Complete AS9102 first article records', path: '/fai' },
  { roles: ['PRODUCTION_ENGINEER', 'PRODUCTION_SUPERVISOR', 'MANAGER', 'ADMIN'], title: 'Production Orders', subtitle: 'Track shop-floor routing & stages', path: '/production' },
  { roles: ['PRODUCTION_SUPERVISOR', 'MAINTENANCE_ENGINEER', 'MANAGER', 'ADMIN'], title: 'Machines & Maintenance', subtitle: 'View machine status & due maintenance', path: '/machines' },
  { roles: ['STORE_KEEPER', 'WAREHOUSE_OPERATOR', 'MANAGER', 'ADMIN'], title: 'Material Receipts (GRN)', subtitle: 'Process gate entries into stock', path: '/material-receipts' },
  { roles: ['PROCUREMENT_OFFICER', 'STORE_KEEPER', 'MANAGER', 'ADMIN'], title: 'Purchase Orders', subtitle: 'Create & track supplier orders', path: '/purchase-orders' },
  { roles: ['SALES_EXECUTIVE', 'SALES_MANAGER', 'WAREHOUSE_OPERATOR', 'MANAGER', 'ADMIN'], title: 'Sales Orders', subtitle: 'Allocate inventory & confirm dispatch', path: '/sales-orders' },
  { roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'], title: 'Journal Entries', subtitle: 'Review & post GL entries', path: '/journal-entries' },
  { roles: ['ADMIN'], title: 'User Management', subtitle: 'Create accounts, roles & badges', path: '/admin/users' },
];

export const UserProfileModal: React.FC<Props> = ({ isOpen, onClose }) => {
  const { user } = useAuth();
  const navigate = useNavigate();

  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [loadingProfile, setLoadingProfile] = useState(false);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [savingPassword, setSavingPassword] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    setLoadingProfile(true);
    getMyProfile()
      .then(setProfile)
      .catch(() => setProfile(null))
      .finally(() => setLoadingProfile(false));
  }, [isOpen]);

  if (!isOpen) return null;

  const displayName = profile?.fullName || user?.fullName || profile?.username || user?.username || 'User';
  const roles = profile?.roles || user?.roles || [];
  const shortcuts = ROLE_SHORTCUTS.filter(s => s.roles.some(r => roles.includes(r)));
  const isShopFloorOrQa = roles.some(r =>
    ['PRODUCTION_ENGINEER', 'PRODUCTION_SUPERVISOR', 'MAINTENANCE_ENGINEER', 'QA_INSPECTOR'].includes(r)
  );

  const handlePasswordUpdate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!currentPassword || !newPassword || !confirmPassword) {
      toast.error('Please fill in all password fields.');
      return;
    }
    if (newPassword !== confirmPassword) {
      toast.error('New password and confirmation do not match.');
      return;
    }
    if (!/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{10,100}$/.test(newPassword)) {
      toast.error('Password must be at least 10 characters with uppercase, lowercase, and a number.');
      return;
    }

    setSavingPassword(true);
    try {
      await changeMyPassword(currentPassword, newPassword);
      toast.success('Password updated successfully.');
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
    } catch (err: any) {
      const msg = err.response?.data?.message || err.response?.data?.error || 'Failed to update password.';
      toast.error(msg);
    } finally {
      setSavingPassword(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
      <div className="bg-white rounded-3xl shadow-2xl w-full max-w-xl max-h-[90vh] overflow-hidden flex flex-col">

        {/* Header */}
        <div className="px-6 py-5 bg-slate-900 text-white flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-2xl bg-blue-600 flex items-center justify-center font-black text-lg">
              {displayName.charAt(0).toUpperCase()}
            </div>
            <div>
              <h2 className="text-lg font-black">{displayName}</h2>
              <p className="text-xs text-slate-400">@{profile?.username || user?.username}</p>
            </div>
          </div>
          <button onClick={onClose} className="p-2 text-slate-400 hover:text-white rounded-xl">
            <X size={18} />
          </button>
        </div>

        {/* Body */}
        <div className="p-6 overflow-y-auto space-y-6">
          {loadingProfile ? (
            <div className="py-6 text-center"><Loader2 className="animate-spin text-blue-600 mx-auto" size={24} /></div>
          ) : (
            <div className="grid grid-cols-2 gap-3 text-xs">
              <div className="bg-slate-50 p-3 rounded-2xl border border-slate-100">
                <p className="text-[10px] font-black text-slate-400 uppercase flex items-center gap-1"><Mail size={11} /> Email</p>
                <p className="font-bold text-slate-800 mt-1 break-all">{profile?.email || user?.email || '—'}</p>
              </div>
              <div className="bg-slate-50 p-3 rounded-2xl border border-slate-100">
                <p className="text-[10px] font-black text-slate-400 uppercase flex items-center gap-1"><Calendar size={11} /> Member Since</p>
                <p className="font-bold text-slate-800 mt-1">
                  {profile?.createdAt ? new Date(profile.createdAt).toLocaleDateString() : '—'}
                </p>
              </div>
              {isShopFloorOrQa && (
                <div className="col-span-2 bg-indigo-50 p-3 rounded-2xl border border-indigo-100 flex items-center justify-between">
                  <div>
                    <p className="text-[10px] font-black text-indigo-500 uppercase flex items-center gap-1">
                      <BadgeCheck size={12} /> Shop-Floor Badge / Sign-Off ID
                    </p>
                    <p className="font-mono font-bold text-indigo-900 mt-0.5">
                      {profile?.badgeNumber || 'Not assigned (ask Admin in User Management)'}
                    </p>
                  </div>
                  <User size={18} className="text-indigo-400" />
                </div>
              )}
              <div className="col-span-2 bg-slate-50 p-3 rounded-2xl border border-slate-200 flex items-center justify-between gap-2">
                <div>
                  <p className="text-[10px] font-black text-slate-400 uppercase flex items-center gap-1">
                    <ShieldCheck size={12} /> Export Control Clearance (ITAR / EAR)
                  </p>
                  <div className="flex flex-wrap items-center gap-1.5 mt-1">
                    <span className={`px-2 py-0.5 rounded-full text-[10px] font-black border ${
                      (profile?.securityClearance || user?.securityClearance) === 'ITAR_RESTRICTED'
                        ? 'bg-red-50 text-red-700 border-red-200'
                        : (profile?.securityClearance || user?.securityClearance) === 'EXPORT_CONTROLLED'
                          ? 'bg-amber-50 text-amber-700 border-amber-200'
                          : 'bg-slate-100 text-slate-600 border-slate-200'
                    }`}>
                      {profile?.securityClearance || user?.securityClearance || 'STANDARD'}
                    </span>
                    <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-white border border-slate-200 text-slate-600">
                      Citizenship: {profile?.citizenshipCountry || user?.citizenshipCountry || 'Not Set'}
                    </span>
                    {(profile?.itarAuthorized ?? user?.itarAuthorized) && (
                      <span className="px-2 py-0.5 rounded-full text-[10px] font-black bg-emerald-50 text-emerald-700 border border-emerald-200">
                        ITAR AUTHORIZED
                      </span>
                    )}
                  </div>
                </div>
              </div>
            </div>
          )}

          {/* Assigned Roles */}
          <div>
            <p className="text-[10px] font-black text-slate-400 uppercase tracking-wider mb-2 flex items-center gap-1">
              <Shield size={12} /> Your Roles
            </p>
            <div className="flex flex-wrap gap-1.5">
              {roles.map(role => (
                <span key={role} className="px-2.5 py-1 rounded-full text-[11px] font-bold bg-blue-50 text-blue-700 border border-blue-200">
                  {role}
                </span>
              ))}
            </div>
          </div>

          {/* Role-Based Quick Shortcuts */}
          {shortcuts.length > 0 && (
            <div>
              <p className="text-[10px] font-black text-slate-400 uppercase tracking-wider mb-2">
                Quick Links for Your Role
              </p>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {shortcuts.slice(0, 4).map(item => (
                  <button
                    key={item.path}
                    type="button"
                    onClick={() => { navigate(item.path); onClose(); }}
                    className="text-left p-3 rounded-2xl border border-slate-200 hover:border-blue-400 hover:bg-blue-50/50 transition flex items-center justify-between group"
                  >
                    <div className="min-w-0">
                      <p className="text-xs font-black text-slate-800 group-hover:text-blue-700 truncate">{item.title}</p>
                      <p className="text-[10px] text-slate-500 truncate">{item.subtitle}</p>
                    </div>
                    <ArrowRight size={14} className="text-slate-300 group-hover:text-blue-600 shrink-0 ml-2" />
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Update Password Form */}
          <form onSubmit={handlePasswordUpdate} className="pt-4 border-t border-slate-100 space-y-3">
            <p className="text-xs font-black text-slate-800 uppercase tracking-wider flex items-center gap-1.5">
              <KeyRound size={14} className="text-blue-600" /> Update Password
            </p>
            <input
              type="password"
              placeholder="Current password"
              value={currentPassword}
              onChange={e => setCurrentPassword(e.target.value)}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm outline-none focus:ring-2 focus:ring-blue-500"
            />
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              <input
                type="password"
                placeholder="New password (min 6 chars)"
                value={newPassword}
                onChange={e => setNewPassword(e.target.value)}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm outline-none focus:ring-2 focus:ring-blue-500"
              />
              <input
                type="password"
                placeholder="Confirm new password"
                value={confirmPassword}
                onChange={e => setConfirmPassword(e.target.value)}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm outline-none focus:ring-2 focus:ring-blue-500"
              />
            </div>
            <p className="text-[10px] text-slate-400">
              Must be at least 6 characters and include 1 uppercase letter, 1 lowercase letter, and 1 number.
            </p>
            <div className="flex justify-end">
              <button
                type="submit"
                disabled={savingPassword}
                className="px-5 py-2 bg-blue-600 hover:bg-blue-700 text-white text-xs font-black rounded-xl disabled:opacity-60"
              >
                {savingPassword ? 'Updating...' : 'Update Password'}
              </button>
            </div>
          </form>
        </div>
      </div>
    </div>
  );
};