import React, { useEffect, useState } from 'react';
import { X, ShieldAlert, Clock, RotateCcw, PlusCircle, Loader2, CheckCircle2 } from 'lucide-react';
import api from '../api/axios';
import toast from 'react-hot-toast';
import { ApiResponse, ComponentHistoryCard } from '../types/inventory';
import { apiErrorMessage } from '../utils/apiError';

interface Props {
  serialId: number | null;
  onClose: () => void;
  onUpdated: () => void;
}

/**
 * LLP Component History Card (back-to-birth record) for one serial:
 * TSN/CSN vs life limits, TSO/CSO since overhaul, and the chronological usage log.
 */
export const ComponentHistoryCardModal: React.FC<Props> = ({ serialId, onClose, onUpdated }) => {
  const [card, setCard] = useState<ComponentHistoryCard | null>(null);
  const [loading, setLoading] = useState(false);

  const [hoursDelta, setHoursDelta] = useState('');
  const [cyclesDelta, setCyclesDelta] = useState('');
  const [usageRef, setUsageRef] = useState('');
  const [installedOnRef, setInstalledOnRef] = useState('');
  const [usageRemarks, setUsageRemarks] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [overhaulRef, setOverhaulRef] = useState('');
  const [birthRef, setBirthRef] = useState('');
  const [overhaulRemarks, setOverhaulRemarks] = useState('');

  const loadCard = () => {
    if (!serialId) return;
    setLoading(true);
    api.get<ApiResponse<ComponentHistoryCard>>(`/inventory/serials/${serialId}/history-card`)
      .then(res => setCard(res.data.data))
      .catch(err => toast.error(apiErrorMessage(err, 'Failed to load component history card.')))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    setCard(null);
    if (serialId) loadCard();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [serialId]);

  if (!serialId) return null;

  const handleRecordUsage = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    try {
      const res = await api.post<ApiResponse<ComponentHistoryCard>>(`/inventory/serials/${serialId}/record-usage`, {
        hoursDelta: hoursDelta ? Number(hoursDelta) : 0,
        cyclesDelta: cyclesDelta ? Number(cyclesDelta) : 0,
        referenceDoc: usageRef.trim() || undefined,
        installedOnRef: installedOnRef.trim() || undefined,
        remarks: usageRemarks.trim() || undefined,
      });
      setCard(res.data.data);
      setHoursDelta('');
      setCyclesDelta('');
      setUsageRef('');
      setUsageRemarks('');
      toast.success('LLP usage recorded.');
      onUpdated();
    } catch (err: unknown) {
      toast.error(apiErrorMessage(err, 'Failed to record usage.'));
    } finally {
      setSubmitting(false);
    }
  };

  const handleOverhaul = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    try {
      const res = await api.post<ApiResponse<ComponentHistoryCard>>(`/inventory/serials/${serialId}/overhaul`, {
        referenceDoc: overhaulRef.trim() || undefined,
        backToBirthRef: birthRef.trim() || undefined,
        remarks: overhaulRemarks.trim() || undefined,
      });
      setCard(res.data.data);
      setOverhaulRef('');
      setBirthRef('');
      setOverhaulRemarks('');
      toast.success('Overhaul recorded (TSO/CSO reset).');
      onUpdated();
    } catch (err: unknown) {
      toast.error(apiErrorMessage(err, 'Failed to record overhaul.'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
      <div className="bg-white rounded-3xl shadow-2xl w-full max-w-4xl max-h-[90vh] flex flex-col border border-slate-200 overflow-hidden">
        <div className="bg-slate-50 px-6 py-4 border-b flex items-center justify-between shrink-0">
          <div>
            <h2 className="text-lg font-black text-slate-900">Component History Card (Back-to-Birth)</h2>
            {card && (
              <p className="text-xs font-mono font-bold text-slate-500">
                {card.serialNumber} · {card.skuCode} ({card.partName} Rev {card.partRevision})
              </p>
            )}
          </div>
          <button onClick={onClose} className="p-2 text-slate-400 hover:text-slate-700 rounded-xl"><X size={20} /></button>
        </div>

        <div className="p-6 overflow-y-auto flex-1 space-y-5">
          {loading && !card ? (
            <div className="py-12 flex justify-center"><Loader2 className="animate-spin text-indigo-600" size={28} /></div>
          ) : card && (
            <>
              {card.lifeExpired && (
                <div className="p-3 bg-red-50 border border-red-200 rounded-xl flex items-center gap-2 text-xs font-black text-red-700">
                  <ShieldAlert size={16} /> LLP HARD STOP: This serial has reached its life limit and cannot be issued or installed.
                </div>
              )}

              <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
                <div className="p-3 rounded-2xl bg-slate-50 border border-slate-200">
                  <div className="text-[10px] font-black text-slate-400 uppercase">TSN / Limit Hrs</div>
                  <div className="text-base font-black text-slate-900 font-mono">
                    {card.tsnHours} / {card.lifeLimitHours ?? '∞'} h
                  </div>
                  {card.remainingHours != null && (
                    <div className={`text-[10px] font-bold ${card.remainingHours <= 0 ? 'text-red-600' : 'text-emerald-600'}`}>
                      Rem: {card.remainingHours} h
                    </div>
                  )}
                </div>
                <div className="p-3 rounded-2xl bg-slate-50 border border-slate-200">
                  <div className="text-[10px] font-black text-slate-400 uppercase">CSN / Limit Cycles</div>
                  <div className="text-base font-black text-slate-900 font-mono">
                    {card.csnCycles} / {card.lifeLimitCycles ?? '∞'} c
                  </div>
                  {card.remainingCycles != null && (
                    <div className={`text-[10px] font-bold ${card.remainingCycles <= 0 ? 'text-red-600' : 'text-emerald-600'}`}>
                      Rem: {card.remainingCycles} c
                    </div>
                  )}
                </div>
                <div className="p-3 rounded-2xl bg-slate-50 border border-slate-200">
                  <div className="text-[10px] font-black text-slate-400 uppercase">TSO / CSO</div>
                  <div className="text-base font-black text-slate-900 font-mono">
                    {card.tsoHours}h · {card.csoCycles}c
                  </div>
                  <div className="text-[10px] text-slate-400 font-bold">
                    {card.lastOverhauledAt ? `OH: ${new Date(card.lastOverhauledAt).toLocaleDateString()}` : 'No overhaul yet'}
                  </div>
                </div>
                <div className="p-3 rounded-2xl bg-slate-50 border border-slate-200">
                  <div className="text-[10px] font-black text-slate-400 uppercase">Back-to-Birth</div>
                  <div className="text-xs font-mono font-bold text-slate-800 truncate">{card.poNumber || card.grnNumber || '—'}</div>
                  <div className="text-[10px] font-mono text-slate-500 truncate">
                    Heat: {card.heatLotNumber || '—'} · Ref: {card.backToBirthRef || '—'}
                  </div>
                  {card.remainingDays != null && (
                    <div className={`text-[10px] font-bold ${card.remainingDays <= 0 ? 'text-red-600' : 'text-emerald-600'}`}>
                      Calendar rem: {card.remainingDays} d
                    </div>
                  )}
                </div>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <form onSubmit={handleRecordUsage} className="p-4 rounded-2xl border border-slate-200 space-y-2.5">
                  <div className="text-xs font-black text-slate-800 flex items-center gap-1.5">
                    <PlusCircle size={14} className="text-indigo-600" /> Record Flight / Test Usage
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <input type="number" step="0.1" min={0} placeholder="+ Hours" value={hoursDelta}
                      onChange={e => setHoursDelta(e.target.value)} className="px-2.5 py-1.5 border rounded-lg text-xs font-mono" />
                    <input type="number" min={0} placeholder="+ Cycles" value={cyclesDelta}
                      onChange={e => setCyclesDelta(e.target.value)} className="px-2.5 py-1.5 border rounded-lg text-xs font-mono" />
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <input placeholder="Flight / Test Doc Ref" value={usageRef}
                      onChange={e => setUsageRef(e.target.value)} className="px-2.5 py-1.5 border rounded-lg text-xs" />
                    <input placeholder="Installed On (Tail/Assy)" value={installedOnRef}
                      onChange={e => setInstalledOnRef(e.target.value)} className="px-2.5 py-1.5 border rounded-lg text-xs" />
                  </div>
                  <input placeholder="Remarks" value={usageRemarks}
                    onChange={e => setUsageRemarks(e.target.value)} className="w-full px-2.5 py-1.5 border rounded-lg text-xs" />
                  <button type="submit" disabled={submitting}
                    className="w-full py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-black disabled:opacity-50 flex items-center justify-center gap-1.5">
                    <CheckCircle2 size={13} /> Log Usage
                  </button>
                </form>

                <form onSubmit={handleOverhaul} className="p-4 rounded-2xl border border-slate-200 space-y-2.5">
                  <div className="text-xs font-black text-slate-800 flex items-center gap-1.5">
                    <RotateCcw size={14} className="text-emerald-600" /> Record Overhaul (Reset TSO/CSO)
                  </div>
                  <input placeholder="8130-3 / Overhaul Work Order Ref" value={overhaulRef}
                    onChange={e => setOverhaulRef(e.target.value)} className="w-full px-2.5 py-1.5 border rounded-lg text-xs" />
                  <input placeholder="Back-to-Birth Dossier Ref (optional)" value={birthRef}
                    onChange={e => setBirthRef(e.target.value)} className="w-full px-2.5 py-1.5 border rounded-lg text-xs" />
                  <input placeholder="Overhaul Remarks" value={overhaulRemarks}
                    onChange={e => setOverhaulRemarks(e.target.value)} className="w-full px-2.5 py-1.5 border rounded-lg text-xs" />
                  <button type="submit" disabled={submitting}
                    className="w-full py-2 bg-emerald-600 hover:bg-emerald-700 text-white rounded-xl text-xs font-black disabled:opacity-50">
                    Reset TSO / CSO
                  </button>
                </form>
              </div>

              <div className="border border-slate-200 rounded-2xl overflow-hidden">
                <div className="bg-slate-50 px-4 py-2 border-b text-[11px] font-black uppercase text-slate-600 flex items-center gap-1.5">
                  <Clock size={13} /> Chronological Back-to-Birth Log
                </div>
                <table className="w-full text-xs">
                  <thead className="bg-slate-50 text-[10px] uppercase text-slate-400">
                    <tr>
                      <th className="px-3 py-2 text-left">When</th>
                      <th className="px-3 py-2 text-left">Event</th>
                      <th className="px-3 py-2 text-right">Delta (H / C)</th>
                      <th className="px-3 py-2 text-right">TSN / CSN</th>
                      <th className="px-3 py-2 text-right">TSO / CSO</th>
                      <th className="px-3 py-2 text-left">Ref / Remarks</th>
                      <th className="px-3 py-2 text-left">By</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {card.logs.length === 0 && (
                      <tr><td colSpan={7} className="px-3 py-4 text-center text-slate-400">No history recorded yet.</td></tr>
                    )}
                    {card.logs.map(l => (
                      <tr key={l.id}>
                        <td className="px-3 py-2 text-slate-500 whitespace-nowrap">{new Date(l.recordedAt).toLocaleString()}</td>
                        <td className="px-3 py-2 font-black text-indigo-700">{l.eventType}</td>
                        <td className="px-3 py-2 text-right font-mono">+{l.hoursDelta}h / +{l.cyclesDelta}c</td>
                        <td className="px-3 py-2 text-right font-mono font-bold">{l.tsnAfter}h / {l.csnAfter}c</td>
                        <td className="px-3 py-2 text-right font-mono">{l.tsoAfter}h / {l.csoAfter}c</td>
                        <td className="px-3 py-2 text-slate-600">{l.referenceDoc ? `${l.referenceDoc} — ` : ''}{l.remarks || '—'}</td>
                        <td className="px-3 py-2 text-slate-500">{l.recordedBy || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
};
