import React, { useEffect, useState } from 'react';
import { X, Snowflake, Play, Pause, FlaskConical, Loader2, AlertTriangle, Clock } from 'lucide-react';
import api from '../api/axios';
import toast from 'react-hot-toast';
import { ApiResponse, BatchOutTime, Part } from '../types/inventory';
import { apiErrorMessage } from '../utils/apiError';
import { useAuth } from '../context/AuthContext';
import { CAN_ISSUE_MATERIAL, CAN_QA_DECISION, hasAnyRole } from '../utils/permissions';

interface Props {
  part: Part | null;
  onClose: () => void;
  onUpdated: () => void;
}

const fmtMins = (mins?: number | null) => {
  if (mins == null) return '—';
  const sign = mins < 0 ? '-' : '';
  const abs = Math.abs(mins);
  const h = Math.floor(abs / 60);
  const m = abs % 60;
  return `${sign}${h}h ${m}m (${mins}m)`;
};

/**
 * Freezer out-time clocks for an out-time-tracked part (prepreg / adhesive / sealant):
 * per-batch check-out / check-in, accumulated room-temperature exposure, and QA re-test extensions.
 */
export const OutTimeTrackerModal: React.FC<Props> = ({ part, onClose, onUpdated }) => {
  const { user } = useAuth();
  // Same role lists as OutTimeController's @PreAuthorize rules.
  const canClock = hasAnyRole(user?.roles, CAN_ISSUE_MATERIAL);
  const canRetest = hasAnyRole(user?.roles, CAN_QA_DECISION);

  const [batches, setBatches] = useState<BatchOutTime[]>([]);
  const [loading, setLoading] = useState(false);
  const [busyBatch, setBusyBatch] = useState<string | null>(null);

  const [purpose, setPurpose] = useState('');
  const [remarks, setRemarks] = useState('');

  const [retestBatch, setRetestBatch] = useState<string | null>(null);
  const [extraMinutes, setExtraMinutes] = useState('1440');
  const [certRef, setCertRef] = useState('');
  const [retestRemarks, setRetestRemarks] = useState('');

  const loadData = () => {
    if (!part) return;
    setLoading(true);
    api.get<ApiResponse<BatchOutTime[]>>(`/inventory/${part.id}/out-time`)
      .then(res => setBatches(res.data.data || []))
      .catch(err => toast.error(apiErrorMessage(err, 'Failed to load out-time records.')))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    setBatches([]);
    setRetestBatch(null);
    if (part) loadData();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [part]);

  if (!part) return null;

  const handleClockAction = async (batchNumber: string, action: 'check-out' | 'check-in') => {
    setBusyBatch(batchNumber);
    try {
      await api.post(`/inventory/${part.id}/batches/${encodeURIComponent(batchNumber)}/${action}`, {
        purposeOrRef: purpose.trim() || undefined,
        remarks: remarks.trim() || undefined,
      });
      toast.success(action === 'check-out' ? `${batchNumber} checked out of freezer.` : `${batchNumber} returned to freezer.`);
      setPurpose('');
      setRemarks('');
      loadData();
      onUpdated();
    } catch (err: unknown) {
      toast.error(apiErrorMessage(err, 'Clock update failed.'));
    } finally {
      setBusyBatch(null);
    }
  };

  const handleRetest = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!retestBatch) return;
    setBusyBatch(retestBatch);
    try {
      await api.post(`/inventory/${part.id}/batches/${encodeURIComponent(retestBatch)}/retest-extension`, {
        extraMinutes: Number(extraMinutes) || 0,
        certRef: certRef.trim(),
        remarks: retestRemarks.trim() || undefined,
      });
      toast.success(`Extended out-time for ${retestBatch}.`);
      setRetestBatch(null);
      setCertRef('');
      setRetestRemarks('');
      loadData();
      onUpdated();
    } catch (err: unknown) {
      toast.error(apiErrorMessage(err, 'Failed to extend out-time.'));
    } finally {
      setBusyBatch(null);
    }
  };

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
      <div className="bg-white rounded-3xl shadow-2xl w-full max-w-4xl max-h-[90vh] flex flex-col border border-slate-200 overflow-hidden">
        <div className="bg-cyan-50/70 px-6 py-4 border-b flex items-center justify-between shrink-0">
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-cyan-600 text-white rounded-xl"><Snowflake size={18} /></div>
            <div>
              <h2 className="text-lg font-black text-slate-900">Freezer &amp; Out-Time Clocks</h2>
              <p className="text-xs font-mono font-bold text-slate-500">
                {part.serialNumber} · {part.name} · Limit: {fmtMins(part.maxOutTimeMinutes)} {part.storageTempRange ? `· ${part.storageTempRange}` : ''}
              </p>
            </div>
          </div>
          <button onClick={onClose} className="p-2 text-slate-400 hover:text-slate-700 rounded-xl"><X size={20} /></button>
        </div>

        <div className="p-6 overflow-y-auto flex-1 space-y-4">
          {canClock && (
            <div className="grid grid-cols-2 gap-3 bg-slate-50 p-3 rounded-2xl border border-slate-200">
              <input placeholder="Purpose / Work Order Ref (for next Check-Out/In)" value={purpose}
                onChange={e => setPurpose(e.target.value)} className="px-3 py-2 bg-white border rounded-xl text-xs" />
              <input placeholder="Remarks (optional)" value={remarks}
                onChange={e => setRemarks(e.target.value)} className="px-3 py-2 bg-white border rounded-xl text-xs" />
            </div>
          )}

          {loading ? (
            <div className="py-12 flex justify-center"><Loader2 className="animate-spin text-cyan-600" size={28} /></div>
          ) : batches.length === 0 ? (
            <p className="text-center py-10 text-xs font-bold uppercase tracking-widest text-slate-300">
              No out-time tracked batches received yet
            </p>
          ) : (
            batches.map(b => (
              <div key={b.id} className={`rounded-2xl border p-4 space-y-3 ${
                b.outTimeExpired ? 'border-red-300 bg-red-50/40' : b.outTimeState === 'THAWED_OUT' ? 'border-amber-300 bg-amber-50/40' : 'border-slate-200 bg-white'
              }`}>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2 flex-wrap">
                    <span className="font-mono font-black text-sm text-slate-900">{b.batchNumber}</span>
                    <span className={`px-2.5 py-0.5 rounded-full text-[10px] font-black border ${
                      b.outTimeState === 'EXPIRED_OUT_TIME'
                        ? 'bg-red-100 text-red-700 border-red-300'
                        : b.outTimeState === 'THAWED_OUT'
                          ? 'bg-amber-100 text-amber-800 border-amber-300'
                          : 'bg-cyan-100 text-cyan-800 border-cyan-300'
                    }`}>
                      {b.outTimeState}
                    </span>
                    {b.retestCertRef && (
                      <span className="text-[10px] font-mono bg-emerald-50 text-emerald-700 border border-emerald-200 px-2 py-0.5 rounded">
                        Re-Test Cert: {b.retestCertRef} (+{b.extendedOutMinutes}m)
                      </span>
                    )}
                  </div>
                  <div className="flex gap-2">
                    {/* lastCheckedOutAt is set only while the batch is out of the freezer. The state alone can't be used:
                        it reads EXPIRED_OUT_TIME once a thawed batch runs out of time, and it must still be checkable back in. */}
                    {canClock && !b.lastCheckedOutAt && !b.outTimeExpired && (
                      <button type="button" disabled={busyBatch === b.batchNumber}
                        onClick={() => handleClockAction(b.batchNumber, 'check-out')}
                        className="inline-flex items-center gap-1 px-3 py-1.5 bg-amber-500 hover:bg-amber-600 text-white rounded-xl text-xs font-black disabled:opacity-50">
                        <Play size={12} /> Check Out of Freezer
                      </button>
                    )}
                    {canClock && b.lastCheckedOutAt && (
                      <button type="button" disabled={busyBatch === b.batchNumber}
                        onClick={() => handleClockAction(b.batchNumber, 'check-in')}
                        className="inline-flex items-center gap-1 px-3 py-1.5 bg-cyan-600 hover:bg-cyan-700 text-white rounded-xl text-xs font-black disabled:opacity-50">
                        <Pause size={12} /> Check In to Freezer
                      </button>
                    )}
                    {canRetest && (
                      <button type="button" onClick={() => setRetestBatch(b.batchNumber)}
                        className="inline-flex items-center gap-1 px-3 py-1.5 bg-indigo-50 hover:bg-indigo-100 text-indigo-700 rounded-xl text-xs font-black">
                        <FlaskConical size={12} /> Re-Test / Extend
                      </button>
                    )}
                  </div>
                </div>

                <div className="grid grid-cols-3 gap-3 text-xs font-mono">
                  <div className="bg-white/80 p-2.5 rounded-xl border border-slate-100">
                    <span className="text-[10px] font-sans font-bold text-slate-400 uppercase block">Total Exposed</span>
                    <b className="text-slate-800">{fmtMins(b.totalOutMinutes)}</b>
                    {b.lastCheckedOutAt && (
                      <span className="block text-[10px] text-amber-700">Live since {new Date(b.lastCheckedOutAt).toLocaleTimeString()}</span>
                    )}
                  </div>
                  <div className="bg-white/80 p-2.5 rounded-xl border border-slate-100">
                    <span className="text-[10px] font-sans font-bold text-slate-400 uppercase block">Effective Limit</span>
                    <b className="text-slate-800">{fmtMins(b.effectiveLimitMinutes)}</b>
                  </div>
                  <div className="bg-white/80 p-2.5 rounded-xl border border-slate-100">
                    <span className="text-[10px] font-sans font-bold text-slate-400 uppercase block">Remaining Out-Time</span>
                    <b className={b.outTimeExpired ? 'text-red-600' : 'text-emerald-700'}>
                      {b.outTimeExpired && <AlertTriangle size={11} className="inline mr-1" />}
                      {fmtMins(b.remainingOutMinutes)}
                    </b>
                  </div>
                </div>

                {b.logs && b.logs.length > 0 && (
                  <div className="border-t pt-2 space-y-1">
                    <div className="text-[10px] font-black uppercase text-slate-400 flex items-center gap-1">
                      <Clock size={11} /> Freezer Check-Out / Check-In History
                    </div>
                    {b.logs.map(l => (
                      <div key={l.id} className="flex flex-wrap justify-between text-[11px] font-mono bg-white px-2.5 py-1 rounded-lg border border-slate-100">
                        <span><b>{l.actionType}</b> · {l.purposeOrRef || l.remarks || '—'}</span>
                        <span className="text-slate-500">
                          {l.minutesDelta > 0 ? `+${l.minutesDelta}m · ` : ''}Rem: {l.remainingAfterMinutes}m · {l.actorUsername || '—'} · {new Date(l.recordedAt).toLocaleString()}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            ))
          )}
        </div>

        {retestBatch && (
          <form onSubmit={handleRetest} className="p-4 bg-indigo-50 border-t border-indigo-200 flex flex-wrap gap-2 items-center">
            <span className="text-xs font-black text-indigo-900">Extend {retestBatch}:</span>
            <input type="number" min={1} required placeholder="+ Mins (1440 = 24h)" value={extraMinutes}
              onChange={e => setExtraMinutes(e.target.value)} className="w-36 px-2.5 py-1.5 bg-white border rounded-lg text-xs font-mono" />
            <input required placeholder="Lab Cert Ref *" value={certRef}
              onChange={e => setCertRef(e.target.value)} className="flex-1 min-w-[160px] px-2.5 py-1.5 bg-white border rounded-lg text-xs" />
            <input placeholder="Remarks" value={retestRemarks}
              onChange={e => setRetestRemarks(e.target.value)} className="flex-1 min-w-[140px] px-2.5 py-1.5 bg-white border rounded-lg text-xs" />
            <button type="submit" disabled={busyBatch === retestBatch}
              className="px-4 py-1.5 bg-indigo-600 text-white rounded-lg text-xs font-black disabled:opacity-50">Apply Extension</button>
            <button type="button" onClick={() => setRetestBatch(null)} className="px-2 py-1.5 text-xs font-bold text-slate-500">Cancel</button>
          </form>
        )}
      </div>
    </div>
  );
};
