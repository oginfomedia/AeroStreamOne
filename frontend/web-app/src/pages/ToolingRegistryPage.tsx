import React, { useEffect, useState } from 'react';
import productionResourceApi from '../api/productionResourceAxios';
import toast from 'react-hot-toast';
import { Hammer, Loader2, ChevronRight, CheckCircle2, PlusCircle, Unlock, Trash2, Wrench, Calendar, History } from 'lucide-react';
import { ApiResponse } from '../types/inventory';
import { Tooling, ToolingLifeLog, ToolingRequest, ToolingReservation } from '../types/productionResource';
import { RegisterToolingModal } from '../components/RegisterToolingModal';
import { useAuth } from '../context/AuthContext';
import { hasAnyRole } from '../utils/permissions';

const CAN_WRITE = ['PRODUCTION_SUPERVISOR', 'MANAGER', 'ADMIN'];

const statusStyle = (status: string) => {
  if (status === 'ACTIVE') return 'bg-emerald-50 text-emerald-700 border-emerald-200';
  if (status === 'WORN') return 'bg-amber-50 text-amber-700 border-amber-200';
  return 'bg-slate-100 text-slate-500 border-slate-200'; // RETIRED
};

const toolingTypes = ['CUTTING_TOOL', 'FIXTURE', 'JIG', 'MEASURING_EQUIPMENT', 'OTHER'];

const ToolingRegistryPage = () => {
  const { user } = useAuth();
  const canWrite = hasAnyRole(user?.roles, CAN_WRITE);
  const [tools, setTools] = useState<Tooling[]>([]);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<Tooling | null>(null);
  const [typeFilter, setTypeFilter] = useState('');
  const [showRegister, setShowRegister] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [lifeLogs, setLifeLogs] = useState<ToolingLifeLog[]>([]);
  const [reservations, setReservations] = useState<ToolingReservation[]>([]);
  const [regrindRemarks, setRegrindRemarks] = useState('');
  const [regrinding, setRegrinding] = useState(false);
  const [resForm, setResForm] = useState({ reservedFrom: '', reservedTo: '', productionOrderId: '' });
  const [reserving, setReserving] = useState(false);

  const [form, setForm] = useState<ToolingRequest>({
    name: '', toolingType: 'CUTTING_TOOL', location: '', status: 'ACTIVE',
    maxShotLimit: null, maxRegrindLimit: null, purchaseCost: null, amortizationUnits: null,
  });

  const fetchTools = async () => {
    setLoading(true);
    try {
      const res = await productionResourceApi.get<ApiResponse<Tooling[]>>('/resources/tooling', {
        params: typeFilter ? { toolingType: typeFilter } : {},
      });
      setTools(res.data.data);
      return res.data.data;
    } catch {
      toast.error('Failed to fetch tooling.');
      return [];
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchTools(); }, [typeFilter]); // eslint-disable-line react-hooks/exhaustive-deps

  const loadToolDetails = async (toolId: number) => {
    try {
      const [logsRes, resRes] = await Promise.all([
        productionResourceApi.get<ApiResponse<ToolingLifeLog[]>>(`/resources/tooling/${toolId}/life-logs`),
        productionResourceApi.get<ApiResponse<ToolingReservation[]>>('/resources/tooling-reservations', { params: { toolingId: toolId } }),
      ]);
      setLifeLogs(logsRes.data.data);
      setReservations(resRes.data.data);
    } catch {
      setLifeLogs([]);
      setReservations([]);
    }
  };

  const handleSelect = (t: Tooling) => {
    setSelected(t);
    setForm({
      name: t.name, toolingType: t.toolingType, location: t.location || '', status: t.status,
      maxShotLimit: t.maxShotLimit ?? null, maxRegrindLimit: t.maxRegrindLimit ?? null,
      purchaseCost: t.purchaseCost ?? null, amortizationUnits: t.amortizationUnits ?? null,
    });
    loadToolDetails(t.id);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    setSubmitting(true);
    try {
      await toast.promise(
        productionResourceApi.put(`/resources/tooling/${selected.id}`, form),
        {
          loading: 'Updating tool...',
          success: `Tool ${selected.toolCode} updated.`,
          error: (err) => err.response?.data?.message || 'Failed to update tool.',
        }
      );
      const updated = await fetchTools();
      const refreshed = updated.find(x => x.id === selected.id);
      if (refreshed) handleSelect(refreshed);
    } catch {
      // toast.promise handles display
    } finally {
      setSubmitting(false);
    }
  };

  const handleRegrind = async () => {
    if (!selected) return;
    setRegrinding(true);
    try {
      const res = await toast.promise(
        productionResourceApi.post<ApiResponse<Tooling>>(`/resources/tooling/${selected.id}/regrind`, {
          remarks: regrindRemarks || undefined,
        }),
        {
          loading: `Recording regrind for ${selected.toolCode}...`,
          success: (r) => r.data.data.status === 'RETIRED'
            ? `${selected.toolCode} reached max regrind limit and is now RETIRED`
            : `${selected.toolCode} reground & restored to ACTIVE (shots reset)`,
          error: (err) => err.response?.data?.message || 'Failed to regrind tool.',
        }
      );
      setRegrindRemarks('');
      await fetchTools();
      handleSelect(res.data.data);
    } catch {
    } finally {
      setRegrinding(false);
    }
  };

  const handleReserve = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected || !resForm.reservedFrom || !resForm.reservedTo) {
      toast.error('Select start and end times for tool reservation.');
      return;
    }
    setReserving(true);
    try {
      await toast.promise(
        productionResourceApi.post('/resources/tooling-reservations', {
          toolingId: selected.id,
          reservedFrom: resForm.reservedFrom.length === 16 ? `${resForm.reservedFrom}:00` : resForm.reservedFrom,
          reservedTo: resForm.reservedTo.length === 16 ? `${resForm.reservedTo}:00` : resForm.reservedTo,
          productionOrderId: resForm.productionOrderId ? Number(resForm.productionOrderId) : null,
          createdBy: user?.username || 'system',
        }),
        {
          loading: 'Reserving tool...',
          success: `Reservation created for ${selected.toolCode}`,
          error: (err) => err.response?.data?.message || 'Failed to reserve tool.',
        }
      );
      setResForm({ reservedFrom: '', reservedTo: '', productionOrderId: '' });
      loadToolDetails(selected.id);
    } catch {
    } finally {
      setReserving(false);
    }
  };

  const handleCancelReservation = async (resId: number) => {
    if (!selected) return;
    try {
      await productionResourceApi.delete(`/resources/tooling-reservations/${resId}`);
      toast.success('Reservation cancelled.');
      loadToolDetails(selected.id);
    } catch {
      toast.error('Failed to cancel reservation.');
    }
  };

  const handleForceRelease = async (t: Tooling) => {
    try {
      await toast.promise(
        productionResourceApi.post(`/resources/tooling/${t.id}/force-release`),
        { loading: `Releasing ${t.toolCode}...`, success: `${t.toolCode} released`, error: 'Failed to release tool' }
      );
      await fetchTools();
    } catch {}
  };

  const handleDelete = async (t: Tooling) => {
    try {
      await toast.promise(
        productionResourceApi.delete(`/resources/tooling/${t.id}`),
        {
          loading: `Deleting ${t.toolCode}...`,
          success: `${t.toolCode} deleted`,
          error: (err) => err.response?.data?.message || 'Failed to delete tool',
        }
      );
      if (selected?.id === t.id) setSelected(null);
      await fetchTools();
    } catch {}
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-blue-600 rounded-2xl text-white">
            <Hammer size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Tooling & Fixtures</h1>
            <p className="text-slate-500 text-sm font-medium">
              Cutting tools, fixtures, jigs & measuring equipment, for staffing routing template steps.
            </p>
          </div>
        </div>
        {canWrite && (
          <button onClick={() => setShowRegister(true)}
            className="flex items-center gap-2 px-4 py-2.5 bg-blue-600 text-white text-sm font-black rounded-xl hover:bg-blue-700 transition shadow-lg shadow-blue-200">
            <PlusCircle size={16} /> Register Tool
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* LEFT — Tooling list */}
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center justify-between">
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Tool Register</h2>
            <select value={typeFilter} onChange={e => setTypeFilter(e.target.value)}
              className="text-[10px] font-black px-2 py-1 rounded-full bg-slate-100 text-slate-600 border-0">
              <option value="">ALL TYPES</option>
              {toolingTypes.map(t => <option key={t} value={t}>{t.replace('_', ' ')}</option>)}
            </select>
          </div>

          {loading ? (
            <div className="p-16 text-center"><Loader2 className="animate-spin text-blue-500 mx-auto" size={28} /></div>
          ) : tools.length === 0 ? (
            <div className="p-16 text-center text-slate-300">
              <CheckCircle2 size={48} className="mx-auto mb-3 opacity-30" />
              <p className="font-bold uppercase tracking-widest text-xs">No tooling registered yet</p>
            </div>
          ) : (
            <div className="divide-y divide-slate-50">
              {tools.map(t => (
                <button key={t.id} onClick={() => handleSelect(t)}
                  className={`w-full text-left p-5 hover:bg-slate-50 transition-all group ${
                    selected?.id === t.id ? 'bg-blue-50 border-l-4 border-blue-600' : ''
                  }`}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="font-black text-slate-900 group-hover:text-blue-600 transition-colors">{t.name}</div>
                      <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                        {t.toolCode} · {t.toolingType.replace('_', ' ')}{t.location ? ` · ${t.location}` : ''}
                      </div>
                    </div>
                    <ChevronRight size={16} className="text-slate-300 group-hover:text-blue-500 transition-colors" />
                  </div>
                  <div className="flex flex-wrap gap-1 mt-2">
                    <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${statusStyle(t.status)}`}>{t.status}</span>
                    {t.occupancy === 'IN_OPERATION' && (
                      <span className="text-[10px] font-black px-2.5 py-1 rounded-full border bg-orange-50 text-orange-700 border-orange-200">IN OPERATION</span>
                    )}
                    {t.maxShotLimit != null && (
                      <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${
                        (t.wearPercent ?? 0) >= 85 ? 'bg-red-50 text-red-700 border-red-200' : 'bg-indigo-50 text-indigo-700 border-indigo-200'
                      }`}>
                        {t.currentShotCount ?? 0}/{t.maxShotLimit} shots ({t.wearPercent ?? 0}%)
                      </span>
                    )}
                    {(t.regrindCount ?? 0) > 0 && (
                      <span className="text-[10px] font-black px-2.5 py-1 rounded-full border bg-slate-100 text-slate-600 border-slate-200">
                        Regrinds: {t.regrindCount}{t.maxRegrindLimit != null ? `/${t.maxRegrindLimit}` : ''}
                      </span>
                    )}
                    {t.amortizationPerUnit != null && (
                      <span className="text-[10px] font-black px-2.5 py-1 rounded-full border bg-emerald-50 text-emerald-700 border-emerald-200">
                        Amort: ${Number(t.amortizationPerUnit).toFixed(2)}/unit
                      </span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        {/* RIGHT — Edit tool */}
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center gap-2">
            <Hammer size={16} className="text-blue-500" />
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Edit Tool</h2>
          </div>

          {!selected ? (
            <div className="p-16 text-center text-slate-300">
              <Hammer size={48} className="mx-auto mb-3 opacity-20" />
              <p className="font-bold uppercase tracking-widest text-xs">Select a tool to edit</p>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="p-5 space-y-4">
              <div className="p-4 bg-slate-50 rounded-2xl border border-slate-100">
                <div className="flex items-center justify-between">
                  <div className="font-black text-slate-900">{selected.toolCode}</div>
                  <div className="flex items-center gap-2">
                    {selected.occupancy === 'IN_OPERATION' && canWrite && (
                      <button type="button" onClick={() => handleForceRelease(selected)}
                        className="flex items-center gap-1 text-[10px] font-black px-2.5 py-1 rounded-full bg-orange-500 text-white hover:bg-orange-600">
                        <Unlock size={10} /> Force Release
                      </button>
                    )}
                    {canWrite && (
                      <button type="button" onClick={() => handleDelete(selected)}
                        className="flex items-center gap-1 text-[10px] font-black px-2.5 py-1 rounded-full bg-red-500 text-white hover:bg-red-600">
                        <Trash2 size={10} /> Delete
                      </button>
                    )}
                  </div>
                </div>
              </div>

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Name</label>
                <input value={form.name} onChange={e => setForm({ ...form, name: e.target.value })}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Type</label>
                  <select value={form.toolingType} onChange={e => setForm({ ...form, toolingType: e.target.value })}
                    className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                    {toolingTypes.map(t => <option key={t} value={t}>{t.replace('_', ' ')}</option>)}
                  </select>
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Location</label>
                  <input value={form.location} onChange={e => setForm({ ...form, location: e.target.value })}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Max Shot Limit</label>
                  <input type="number" min={1} value={form.maxShotLimit ?? ''}
                    onChange={e => setForm({ ...form, maxShotLimit: e.target.value ? Number(e.target.value) : null })}
                    placeholder="Unlimited" className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Max Regrinds</label>
                  <input type="number" min={0} value={form.maxRegrindLimit ?? ''}
                    onChange={e => setForm({ ...form, maxRegrindLimit: e.target.value ? Number(e.target.value) : null })}
                    placeholder="Unlimited" className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Purchase Cost ($)</label>
                  <input type="number" min={0} step="0.01" value={form.purchaseCost ?? ''}
                    onChange={e => setForm({ ...form, purchaseCost: e.target.value ? Number(e.target.value) : null })}
                    placeholder="e.g. 2500.00" className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Amortisation Units</label>
                  <input type="number" min={1} value={form.amortizationUnits ?? ''}
                    onChange={e => setForm({ ...form, amortizationUnits: e.target.value ? Number(e.target.value) : null })}
                    placeholder="Defaults to max shots" className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
              </div>

              {selected.amortizationPerUnit != null && (
                <div className="px-3.5 py-2 bg-emerald-50 border border-emerald-200 rounded-xl text-xs font-black text-emerald-800 flex justify-between">
                  <span>Computed Tooling Amortisation Rate</span>
                  <span>${Number(selected.amortizationPerUnit).toFixed(4)} / unit</span>
                </div>
              )}

              {selected.maxShotLimit != null && (
                <div className="p-3 bg-slate-50 rounded-2xl border border-slate-100 space-y-1.5">
                  <div className="flex justify-between text-xs font-black text-slate-700">
                    <span>Tool Wear & Life</span>
                    <span>{selected.currentShotCount ?? 0} / {selected.maxShotLimit} shots ({selected.wearPercent ?? 0}%) · Cumulative {selected.totalCumulativeShots ?? 0}</span>
                  </div>
                  <div className="w-full h-2 bg-slate-200 rounded-full overflow-hidden">
                    <div className={`h-full transition-all ${(selected.wearPercent ?? 0) >= 85 ? 'bg-red-500' : 'bg-indigo-600'}`}
                      style={{ width: `${Math.min(100, selected.wearPercent ?? 0)}%` }} />
                  </div>
                </div>
              )}

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-2 block tracking-wider">
                  Status {selected.status === 'RETIRED' && <span className="text-slate-400 font-normal normal-case">(retired tools cannot be reactivated)</span>}
                </label>
                <div className="grid grid-cols-3 gap-2">
                  {['ACTIVE', 'WORN', 'RETIRED'].map(s => (
                    <button key={s} type="button" disabled={selected.status === 'RETIRED' && s !== 'RETIRED'}
                      onClick={() => setForm({ ...form, status: s })}
                      className={`py-2.5 rounded-xl font-black text-xs border-2 transition-all disabled:opacity-30 disabled:cursor-not-allowed ${
                        form.status === s ? 'bg-slate-900 text-white border-slate-900' : 'bg-white text-slate-500 border-slate-200 hover:border-slate-400'
                      }`}>
                      {s}
                    </button>
                  ))}
                </div>
              </div>

              {canWrite && (
                <button type="submit" disabled={submitting}
                  className="w-full py-3 rounded-xl font-black text-white bg-blue-600 hover:bg-blue-700 transition-all active:scale-95 flex items-center justify-center gap-2 shadow-lg disabled:opacity-60">
                  {submitting ? <Loader2 size={16} className="animate-spin" /> : <CheckCircle2 size={16} />}
                  Save Changes
                </button>
              )}

              {canWrite && selected.status !== 'RETIRED' && (
                <div className="pt-4 border-t border-slate-100 space-y-2">
                  <label className="text-xs font-black text-violet-700 uppercase tracking-wider flex items-center gap-1.5">
                    <Wrench size={14} /> Regrind / Resharpen ({selected.regrindCount ?? 0}{selected.maxRegrindLimit != null ? ` / ${selected.maxRegrindLimit}` : ''} done)
                  </label>
                  <div className="flex gap-2">
                    <input value={regrindRemarks} onChange={e => setRegrindRemarks(e.target.value)}
                      placeholder="Regrind notes (resets shot counter to 0)..."
                      className="flex-1 px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                    <button type="button" onClick={handleRegrind} disabled={regrinding}
                      className="px-4 py-2 bg-violet-600 hover:bg-violet-700 text-white text-xs font-black rounded-xl disabled:opacity-60">
                      {regrinding ? '...' : 'Record Regrind'}
                    </button>
                  </div>
                </div>
              )}
            </form>
          )}
        </div>
      </div>

      {selected && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 mt-6">
          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-5 border-b border-slate-100 flex items-center gap-2">
              <Calendar size={16} className="text-indigo-500" />
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Tool Reservations — {selected.toolCode}</h2>
            </div>
            <form onSubmit={handleReserve} className="p-4 border-b border-slate-100 grid grid-cols-1 sm:grid-cols-3 gap-2">
              <input type="datetime-local" value={resForm.reservedFrom}
                onChange={e => setResForm({ ...resForm, reservedFrom: e.target.value })}
                className="px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input type="datetime-local" value={resForm.reservedTo}
                onChange={e => setResForm({ ...resForm, reservedTo: e.target.value })}
                className="px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <div className="flex gap-2">
                <input type="number" placeholder="Prod Order ID" value={resForm.productionOrderId}
                  onChange={e => setResForm({ ...resForm, productionOrderId: e.target.value })}
                  className="flex-1 px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                <button type="submit" disabled={reserving}
                  className="px-3 py-2 bg-indigo-600 text-white text-xs font-black rounded-xl disabled:opacity-60">
                  {reserving ? '...' : 'Book'}
                </button>
              </div>
            </form>
            <div className="divide-y divide-slate-50 max-h-60 overflow-y-auto">
              {reservations.length === 0 ? (
                <div className="p-6 text-center text-xs font-bold text-slate-300 uppercase">No reservations</div>
              ) : reservations.map(r => (
                <div key={r.id} className="p-3.5 flex items-center justify-between text-xs">
                  <div>
                    <div className="font-bold text-slate-800">{new Date(r.reservedFrom).toLocaleString()} → {new Date(r.reservedTo).toLocaleString()}</div>
                    <div className="text-[10px] text-slate-400">
                      {r.status} · by {r.createdBy}{r.productionOrderId ? ` · Order #${r.productionOrderId}` : ''}
                    </div>
                  </div>
                  {r.status === 'ACTIVE' && (
                    <button type="button" onClick={() => handleCancelReservation(r.id)}
                      className="text-[10px] font-black text-red-600 hover:underline">Cancel</button>
                  )}
                </div>
              ))}
            </div>
          </div>

          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-5 border-b border-slate-100 flex items-center gap-2">
              <History size={16} className="text-slate-400" />
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Life & Regrind History — {selected.toolCode}</h2>
            </div>
            <div className="divide-y divide-slate-50 max-h-72 overflow-y-auto">
              {lifeLogs.length === 0 ? (
                <div className="p-6 text-center text-xs font-bold text-slate-300 uppercase">No usage or regrind events yet</div>
              ) : lifeLogs.map(l => (
                <div key={l.id} className="p-3.5 text-xs">
                  <div className="flex justify-between font-bold">
                    <span className={l.eventType === 'REGRIND' ? 'text-violet-700' : l.eventType === 'RETIRED' ? 'text-red-600' : 'text-slate-800'}>
                      {l.eventType} {l.shotsAdded > 0 ? `(+${l.shotsAdded} shots)` : ''} · Total now: {l.shotsAfter} · Regrinds: {l.regrindCountAfter}
                    </span>
                    <span className="text-[10px] text-slate-400">{new Date(l.createdAt).toLocaleString()}</span>
                  </div>
                  {l.remarks && <p className="text-[11px] text-slate-500 italic mt-0.5">{l.remarks}</p>}
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      <RegisterToolingModal isOpen={showRegister} onClose={() => setShowRegister(false)}
        onSuccess={() => { setShowRegister(false); fetchTools(); }} />
    </div>
  );
};

export default ToolingRegistryPage;
