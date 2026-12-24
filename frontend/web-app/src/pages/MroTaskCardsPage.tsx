import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  CheckCircle2, ClipboardCheck, Clock, Loader2, Play, PlusCircle, ShieldCheck, Square, X
} from 'lucide-react';
import workOrderApi from '../api/workOrderAxios';
import { ApiResponse, MroAircraft, MroLabourLog, MroTaskCard } from '../types/workOrder';
import { useAuth } from '../context/AuthContext';

const MroTaskCardsPage: React.FC = () => {
  const { user } = useAuth();
  const [cards, setCards] = useState<MroTaskCard[]>([]);
  const [fleet, setFleet] = useState<MroAircraft[]>([]);
  const [labourLogs, setLabourLogs] = useState<MroLabourLog[]>([]);
  const [loading, setLoading] = useState(true);
  const [showCreate, setShowCreate] = useState(false);

  const [form, setForm] = useState({
    aircraftId: '',
    cardType: 'ROUTINE',
    title: '',
    ataChapter: '',
    workInstructions: '',
    estimatedHours: '',
  });

  const [signOffTarget, setSignOffTarget] = useState<MroTaskCard | null>(null);
  const [signOffForm, setSignOffForm] = useState({ mechanicLicenceNo: '', actualHours: '', signOffNotes: '' });

  const loadAll = async () => {
    setLoading(true);
    try {
      const [tcRes, flRes, labRes] = await Promise.all([
        workOrderApi.get<ApiResponse<MroTaskCard[]>>('/work-orders/mro/task-cards'),
        workOrderApi.get<ApiResponse<MroAircraft[]>>('/work-orders/mro/aircraft'),
        workOrderApi.get<ApiResponse<MroLabourLog[]>>('/work-orders/mro/labour'),
      ]);
      setCards(tcRes.data.data || []);
      setFleet(flRes.data.data || []);
      setLabourLogs(labRes.data.data || []);
    } catch {
    } finally {
      setLoading(false);
    }
  };

  const handleClockIn = async (card: MroTaskCard) => {
    try {
      await workOrderApi.post(`/work-orders/mro/task-cards/${card.id}/clock-in`, {});
      toast.success(`Clocked in on ${card.cardNumber}`);
      loadAll();
    } catch {}
  };

  const handleClockOut = async (logId: number, cardNumber: string) => {
    try {
      await workOrderApi.post(`/work-orders/mro/labour/${logId}/clock-out`, {});
      toast.success(`Clocked out on ${cardNumber}`);
      loadAll();
    } catch {}
  };

  useEffect(() => { loadAll(); }, []);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.aircraftId || !form.title.trim()) { toast.error('Aircraft & title are required.'); return; }
    try {
      await workOrderApi.post('/work-orders/mro/task-cards', {
        aircraftId: Number(form.aircraftId),
        cardType: form.cardType,
        title: form.title,
        ataChapter: form.ataChapter || undefined,
        workInstructions: form.workInstructions || undefined,
        estimatedHours: form.estimatedHours !== '' ? Number(form.estimatedHours) : 1,
      });
      toast.success('Task card created');
      setShowCreate(false);
      setForm({ aircraftId: '', cardType: 'ROUTINE', title: '', ataChapter: '', workInstructions: '', estimatedHours: '' });
      loadAll();
    } catch {}
  };

  const handleCustomerDecision = async (card: MroTaskCard, approved: boolean) => {
    try {
      await workOrderApi.post(`/work-orders/mro/task-cards/${card.id}/customer-approval`, { approved });
      toast.success(approved ? 'Non-routine card approved by customer' : 'Non-routine card rejected');
      loadAll();
    } catch {}
  };

  const handleSignOff = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!signOffTarget || !signOffForm.mechanicLicenceNo.trim()) return;
    try {
      await workOrderApi.post(`/work-orders/mro/task-cards/${signOffTarget.id}/sign-off`, {
        mechanicLicenceNo: signOffForm.mechanicLicenceNo,
        actualHours: signOffForm.actualHours !== '' ? Number(signOffForm.actualHours) : undefined,
        signOffNotes: signOffForm.signOffNotes || undefined,
      });
      toast.success(`Card ${signOffTarget.cardNumber} signed off after licence verification`);
      setSignOffTarget(null);
      loadAll();
    } catch {}
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-indigo-600 rounded-2xl text-white"><ClipboardCheck size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Part 145 Routine & Non-Routine Task Cards</h1>
            <p className="text-slate-500 text-sm font-medium">
              Non-routine inspection findings require Customer Approval; Sign-off validates Mechanic Part 66/A&P type-rating & expiry.
            </p>
          </div>
        </div>
        <button onClick={() => setShowCreate(true)}
          className="flex items-center gap-2 px-4 py-2.5 bg-indigo-600 text-white text-sm font-black rounded-xl hover:bg-indigo-700 shadow-lg shadow-indigo-200">
          <PlusCircle size={16} /> New Task Card
        </button>
      </div>

      <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
        {loading ? (
          <div className="p-16 text-center"><Loader2 className="animate-spin text-indigo-500 mx-auto" size={28} /></div>
        ) : cards.length === 0 ? (
          <div className="p-16 text-center text-xs font-bold text-slate-400 uppercase">No MRO task cards raised yet</div>
        ) : (
          <div className="divide-y divide-slate-50">
            {cards.map(c => (
              <div key={c.id} className="p-5 flex flex-wrap items-center justify-between gap-4 text-xs">
                <div>
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-mono font-black text-indigo-700">{c.cardNumber}</span>
                    <span className={`px-2 py-0.5 rounded-full text-[10px] font-black ${
                      c.cardType === 'NON_ROUTINE' ? 'bg-orange-100 text-orange-700' : 'bg-slate-100 text-slate-700'
                    }`}>{c.cardType}</span>
                    <span className="font-black text-slate-900 text-sm">{c.title}</span>
                  </div>
                  <div className="text-slate-500 font-semibold mt-1">
                    {c.tailNumber} ({c.aircraftType}) · ATA {c.ataChapter || '—'} · Est {c.estimatedHours}h · Logged {c.actualHours}h · Status: <span className="text-slate-800 font-black">{c.status}</span>
                    {c.cardType === 'NON_ROUTINE' && (
                      <span className={`ml-2 px-2 py-0.5 rounded-full text-[10px] font-black ${
                        c.customerApprovalStatus === 'APPROVED' ? 'bg-emerald-50 text-emerald-700' :
                        c.customerApprovalStatus === 'REJECTED' ? 'bg-red-50 text-red-700' : 'bg-amber-50 text-amber-700'
                      }`}>Customer: {c.customerApprovalStatus}</span>
                    )}
                  </div>
                  {(() => {
                    const activeLog = labourLogs.find(l => l.taskCardId === c.id && l.status === 'ACTIVE' && l.mechanicUsername === user?.username);
                    const totalCost = labourLogs.filter(l => l.taskCardId === c.id).reduce((s, l) => s + Number(l.labourCost || 0), 0);
                    return (
                      <div className="text-[11px] font-bold text-slate-500 mt-1 flex items-center gap-2">
                        {totalCost > 0 && <span>Labour Cost: ${totalCost.toFixed(2)}</span>}
                        {activeLog && (
                          <span className="text-amber-600 flex items-center gap-1">
                            <Clock size={11} /> Clocked in since {new Date(activeLog.clockInAt).toLocaleTimeString()}
                          </span>
                        )}
                      </div>
                    );
                  })()}
                  {c.signedOffBy && (
                    <div className="text-[11px] font-bold text-emerald-700 mt-1 flex items-center gap-1">
                      <CheckCircle2 size={12} /> Signed off by {c.signedOffBy} · Licence {c.mechanicLicenceNo} · {c.actualHours}h
                    </div>
                  )}
                </div>

                <div className="flex items-center gap-2">
                  {c.status !== 'SIGNED_OFF' && (() => {
                    const activeLog = labourLogs.find(l => l.taskCardId === c.id && l.status === 'ACTIVE' && l.mechanicUsername === user?.username);
                    return activeLog ? (
                      <button onClick={() => handleClockOut(activeLog.id, c.cardNumber)}
                        className="flex items-center gap-1 px-3 py-1.5 bg-amber-600 text-white text-[11px] font-black rounded-xl hover:bg-amber-700">
                        <Square size={11} /> Clock Out
                      </button>
                    ) : (
                      <button onClick={() => handleClockIn(c)}
                        className="flex items-center gap-1 px-3 py-1.5 bg-emerald-600 text-white text-[11px] font-black rounded-xl hover:bg-emerald-700">
                        <Play size={11} /> Clock In
                      </button>
                    );
                  })()}
                  {c.cardType === 'NON_ROUTINE' && c.customerApprovalStatus === 'PENDING_CUSTOMER' && (
                    <>
                      <button onClick={() => handleCustomerDecision(c, true)}
                        className="px-3 py-1.5 bg-emerald-600 text-white text-[11px] font-black rounded-xl">Customer Approve</button>
                      <button onClick={() => handleCustomerDecision(c, false)}
                        className="px-3 py-1.5 bg-red-500 text-white text-[11px] font-black rounded-xl">Reject</button>
                    </>
                  )}
                  {c.status !== 'SIGNED_OFF' && (
                    <button onClick={() => {
                      setSignOffTarget(c);
                      setSignOffForm({ mechanicLicenceNo: '', actualHours: String(c.estimatedHours), signOffNotes: '' });
                    }}
                      className="flex items-center gap-1 px-3.5 py-2 bg-slate-900 text-white text-xs font-black rounded-xl hover:bg-slate-800">
                      <ShieldCheck size={14} /> Licensed Sign-Off
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Create Card Modal */}
      {showCreate && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleCreate} className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">New MRO Task Card</h2>
              <button type="button" onClick={() => setShowCreate(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Aircraft *</label>
                <select required value={form.aircraftId} onChange={e => setForm({ ...form, aircraftId: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="">Select tail #...</option>
                  {fleet.map(a => <option key={a.id} value={a.id}>{a.tailNumber} ({a.aircraftType})</option>)}
                </select>
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Card Type</label>
                <select value={form.cardType} onChange={e => setForm({ ...form, cardType: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="ROUTINE">ROUTINE (Scheduled)</option>
                  <option value="NON_ROUTINE">NON-ROUTINE (Finding)</option>
                </select>
              </div>
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Task Title *</label>
              <input required value={form.title} onChange={e => setForm({ ...form, title: e.target.value })}
                placeholder="Nose Landing Gear Torque Link Bushing Inspection" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">ATA Chapter</label>
                <input value={form.ataChapter} onChange={e => setForm({ ...form, ataChapter: e.target.value })}
                  placeholder="ATA-32-20" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Estimated Hours</label>
                <input type="number" step="0.5" min={0.5} value={form.estimatedHours} onChange={e => setForm({ ...form, estimatedHours: e.target.value })}
                  placeholder="2.5" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Work Instructions</label>
              <textarea rows={3} value={form.workInstructions} onChange={e => setForm({ ...form, workInstructions: e.target.value })}
                placeholder="Step-by-step AMM task card steps..." className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowCreate(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-indigo-600 text-white text-xs font-black rounded-xl">Create Card</button>
            </div>
          </form>
        </div>
      )}

      {/* Licensed Mechanic Sign-Off Modal */}
      {signOffTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleSignOff} className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-lg font-black text-slate-900">Part 145 Licensed Sign-Off</h3>
                <p className="text-xs text-slate-500 font-semibold">{signOffTarget.cardNumber} · Type Required: {signOffTarget.aircraftType}</p>
              </div>
              <button type="button" onClick={() => setSignOffTarget(null)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Mechanic Licence # *</label>
              <input required value={signOffForm.mechanicLicenceNo}
                onChange={e => setSignOffForm({ ...signOffForm, mechanicLicenceNo: e.target.value })}
                placeholder="e.g. EASA-66-1001" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Actual Hours</label>
              <input type="number" step="0.1" min={0} value={signOffForm.actualHours}
                onChange={e => setSignOffForm({ ...signOffForm, actualHours: e.target.value })}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Sign-Off Notes</label>
              <input value={signOffForm.signOffNotes}
                onChange={e => setSignOffForm({ ...signOffForm, signOffNotes: e.target.value })}
                placeholder="Work performed per AMM..." className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setSignOffTarget(null)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-slate-900 text-white text-xs font-black rounded-xl">Verify Licence & Sign Off</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default MroTaskCardsPage;
