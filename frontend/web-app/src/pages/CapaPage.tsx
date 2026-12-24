import React, { useEffect, useState } from 'react';
import api from '../api/axios';
import { apiErrorMessage } from '../utils/apiError';
import toast from 'react-hot-toast';
import {
  ClipboardList, Clock, CheckCircle2, Loader2, ChevronRight, XCircle, PlusCircle, X
} from 'lucide-react';
import { ApiResponse, CapaRecord, CapaTransitionRequest, NonConformanceReport } from '../types/inventory';
import { useAuth } from '../context/AuthContext';

const stageEndpoint: Record<string, string> = {
  OPEN: 'root-cause',
  ROOT_CAUSE_LOGGED: 'action-plan',
  ACTION_PLANNED: 'start',
  IN_PROGRESS: 'submit-verification',
  PENDING_VERIFICATION: 'close',
};

const stageActionLabel: Record<string, string> = {
  OPEN: 'Log Root Cause',
  ROOT_CAUSE_LOGGED: 'Plan Corrective Action',
  ACTION_PLANNED: 'Start Implementation',
  IN_PROGRESS: 'Submit for Verification',
  PENDING_VERIFICATION: 'Verify & Close',
};

const CapaPage = () => {
  const { user } = useAuth();
  const [verifyResult, setVerifyResult] = useState<string | null>(null);
  const [capas, setCapas] = useState<CapaRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<CapaRecord | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [showOpenModal, setShowOpenModal] = useState(false);
  const [openMode, setOpenMode] = useState<'NCR' | 'STANDALONE'>('STANDALONE');
  const [ncrs, setNcrs] = useState<NonConformanceReport[]>([]);
  const [newNcrId, setNewNcrId] = useState<number | ''>('');
  const [standaloneTitle, setStandaloneTitle] = useState('');
  const [standaloneSourceRef, setStandaloneSourceRef] = useState('');
  const [capaType, setCapaType] = useState<'CORRECTIVE' | 'PREVENTIVE'>('PREVENTIVE');
  const [ownerName, setOwnerName] = useState('');
  const [targetCloseDate, setTargetCloseDate] = useState('');
  const [openRemarks, setOpenRemarks] = useState('');
  const [createSubmitting, setCreateSubmitting] = useState(false);
  const [effEffective, setEffEffective] = useState(true);
  const [effNotes, setEffNotes] = useState('');
  const [effSubmitting, setEffSubmitting] = useState(false);

  const [rootCause, setRootCause] = useState('');
  const [correctiveAction, setCorrectiveAction] = useState('');
  const [preventiveAction, setPreventiveAction] = useState('');
  const [verificationRemarks, setVerificationRemarks] = useState('');
  const [remarks, setRemarks] = useState('');

  const fetchAll = async () => {
    setLoading(true);
    try {
      const res = await api.get<ApiResponse<CapaRecord[]>>('/inventory/capa');
      setCapas(res.data.data);
    } catch {
      toast.error('Failed to fetch CAPA list.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchAll(); }, []);

  const handleOpenNewModal = async () => {
    try {
      const res = await api.get<ApiResponse<NonConformanceReport[]>>('/inventory/ncr', { params: { status: 'OPEN' } });
      setNcrs(res.data.data);
      if (res.data.data.length > 0) {
        setNewNcrId(res.data.data[0].id);
      }
      setOpenMode(res.data.data.length > 0 ? 'NCR' : 'STANDALONE');
      setCapaType(res.data.data.length > 0 ? 'CORRECTIVE' : 'PREVENTIVE');
      setShowOpenModal(true);
    } catch {
      toast.error('Failed to fetch open NCRs.');
    }
  };

  const handleCreateCapa = async (e: React.FormEvent) => {
    e.preventDefault();
    if (openMode === 'NCR' && !newNcrId) {
      toast.error('Select an NCR');
      return;
    }
    if (openMode === 'STANDALONE' && !standaloneTitle.trim()) {
      toast.error('Title / preventive objective is required');
      return;
    }
    if (!ownerName.trim()) {
      toast.error('Owner Name is required');
      return;
    }

    setCreateSubmitting(true);
    try {
      const endpoint = openMode === 'NCR' ? `/inventory/ncr/${newNcrId}/capa` : '/inventory/capa/standalone';
      await toast.promise(
        api.post(endpoint, {
          capaType,
          title: openMode === 'STANDALONE' ? standaloneTitle.trim() : undefined,
          sourceType: openMode === 'STANDALONE' ? 'STANDALONE' : 'NCR',
          sourceRef: openMode === 'STANDALONE' ? (standaloneSourceRef.trim() || 'PREVENTIVE_INITIATIVE') : undefined,
          ownerName,
          targetCloseDate: targetCloseDate ? `${targetCloseDate}T00:00:00` : null,
          remarks: openRemarks
        }),
        {
          loading: 'Initializing CAPA...',
          success: 'CAPA initialized successfully',
          error: (err) => apiErrorMessage(err, 'Failed to open CAPA')
        }
      );
      setShowOpenModal(false);
      setNewNcrId(''); setStandaloneTitle(''); setStandaloneSourceRef('');
      setOwnerName(''); setTargetCloseDate(''); setOpenRemarks('');
      fetchAll();
    } catch {
    } finally {
      setCreateSubmitting(false);
    }
  };

  const handleEffectivenessCheck = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    if (!effNotes.trim()) { toast.error('Effectiveness verification notes are required.'); return; }
    setEffSubmitting(true);
    try {
      const res = await toast.promise(
        api.post<ApiResponse<CapaRecord>>(`/inventory/capa/${selected.id}/effectiveness-check`, {
          effective: effEffective,
          notes: effNotes,
        }),
        {
          loading: 'Recording effectiveness check...',
          success: effEffective ? 'CAPA marked EFFECTIVE' : 'CAPA flagged INEFFECTIVE',
          error: (err) => apiErrorMessage(err, 'Failed to record effectiveness check.'),
        }
      );
      setSelected(res.data.data);
      setEffNotes('');
      fetchAll();
    } catch {
    } finally {
      setEffSubmitting(false);
    }
  };

  const handleSelect = (capa: CapaRecord) => {
    setSelected(capa);
    setRootCause(''); setCorrectiveAction(''); setPreventiveAction('');
    setVerificationRemarks(''); setRemarks('');
    setVerifyResult(null);
  };

  const handleAdvance = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    if (!remarks.trim()) { toast.error('Remarks are required.'); return; }

    const endpoint = stageEndpoint[selected.status];
    if (!endpoint) return;

    const payload: CapaTransitionRequest = { remarks, rootCause, correctiveAction, preventiveAction, verificationRemarks };

    setSubmitting(true);
    try {
      await toast.promise(
        api.post(`/inventory/capa/${selected.id}/${endpoint}`, payload),
        {
          loading: 'Advancing CAPA...',
          success: `${selected.capaNumber} advanced.`,
          error: (err) => apiErrorMessage(err, 'Failed to advance CAPA.'),
        }
      );
      setSelected(null);
      fetchAll();
    } catch {
      // toast.promise handles display
    } finally {
      setSubmitting(false);
    }
  };

  // Asks the backend to recompute the closure SHA-256 and say whether the CAPA changed since it was closed.
  const handleVerifySignature = async (capa: CapaRecord) => {
    try {
      const res = await api.get<ApiResponse<CapaRecord>>(`/inventory/capa/${capa.id}/verify-signature`);
      const valid = res.data.data.closureSignatureValid;
      setVerifyResult(valid == null ? 'Legacy / unsigned record — nothing to verify.'
        : valid ? 'VALID — record unchanged since closure.' : 'INVALID — record was changed after closure!');
    } catch {
      toast.error('Signature check failed.');
    }
  };

  const handleReject = async () => {
    if (!selected) return;
    if (!remarks.trim()) { toast.error('Remarks are required to reject.'); return; }
    setSubmitting(true);
    try {
      await toast.promise(
        api.post(`/inventory/capa/${selected.id}/reject`, { remarks }),
        { loading: 'Rejecting CAPA...', success: `${selected.capaNumber} rejected.`, error: (err) => apiErrorMessage(err, 'Failed to reject CAPA.') }
      );
      setSelected(null);
      fetchAll();
    } catch {} finally { setSubmitting(false); }
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-col md:flex-row justify-between items-start md:items-center gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-purple-600 rounded-2xl text-white">
            <ClipboardList size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">CAPA — Corrective &amp; Preventive Actions</h1>
            <p className="text-slate-500 text-sm font-medium">
              NCR-driven, Standalone Preventive &amp; Audit-linked CAPAs with effectiveness checks.
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={handleOpenNewModal}
          className="px-4 py-2.5 bg-purple-600 hover:bg-purple-700 text-white rounded-xl text-xs font-black transition-all flex items-center gap-2 shadow-lg active:scale-95 shrink-0"
        >
          <PlusCircle size={16} /> Open New CAPA
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center gap-2">
            <Clock size={16} className="text-purple-500" />
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">All CAPAs</h2>
          </div>

          {loading ? (
            <div className="p-16 text-center"><Loader2 className="animate-spin text-purple-500 mx-auto" size={28} /></div>
          ) : capas.length === 0 ? (
            <div className="p-16 text-center text-slate-300">
              <CheckCircle2 size={48} className="mx-auto mb-3 opacity-30" />
              <p className="font-bold uppercase tracking-widest text-xs">No CAPAs opened yet</p>
            </div>
          ) : (
            <div className="divide-y divide-slate-50">
              {capas.map(capa => (
                <button key={capa.id} onClick={() => handleSelect(capa)}
                  className={`w-full text-left p-5 hover:bg-slate-50 transition-all group ${
                    selected?.id === capa.id ? 'bg-purple-50 border-l-4 border-purple-600' : ''
                  }`}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="font-black text-slate-900 group-hover:text-purple-600 transition-colors">
                        {capa.capaNumber} <span className="text-[10px] font-bold text-slate-400">· {capa.capaType}</span>
                      </div>
                      {capa.title && <div className="text-xs font-semibold text-slate-700 mt-0.5 line-clamp-1">{capa.title}</div>}
                      <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                        {capa.ncrNumber
                          ? `NCR ${capa.ncrNumber} · ${capa.ncrPartName}`
                          : `${capa.sourceType || 'STANDALONE'}${capa.sourceRef ? ` · ${capa.sourceRef}` : ''}`}
                      </div>
                    </div>
                    <ChevronRight size={16} className="text-slate-300 group-hover:text-purple-500 transition-colors" />
                  </div>
                  <div className="flex flex-wrap gap-1.5 mt-2">
                    <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${
                      capa.status === 'CLOSED' ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                      : capa.status === 'REJECTED' ? 'bg-red-50 text-red-700 border-red-200'
                      : 'bg-amber-50 text-amber-700 border-amber-200'
                    }`}>
                      {capa.status.replace(/_/g, ' ')}
                    </span>
                    {capa.status === 'CLOSED' && capa.effectivenessStatus && (
                      <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${
                        capa.effectivenessStatus === 'EFFECTIVE' ? 'bg-teal-50 text-teal-700 border-teal-200'
                        : capa.effectivenessStatus === 'INEFFECTIVE' ? 'bg-rose-50 text-rose-700 border-rose-200'
                        : 'bg-slate-100 text-slate-600 border-slate-200'
                      }`}>
                        EFF: {capa.effectivenessStatus}
                      </span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center gap-2">
            <ClipboardList size={16} className="text-blue-500" />
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Advance Stage</h2>
          </div>

          {!selected ? (
            <div className="p-16 text-center text-slate-300">
              <ClipboardList size={48} className="mx-auto mb-3 opacity-20" />
              <p className="font-bold uppercase tracking-widest text-xs">Select a CAPA to work on</p>
            </div>
          ) : selected.status === 'CLOSED' || selected.status === 'REJECTED' ? (
            <div className="p-5">
              <p className="text-sm text-slate-500 font-bold mb-4">{selected.capaNumber} is {selected.status}.</p>
              {selected.closureSignatureHash && (
                <div className="mb-4 p-3 bg-emerald-50 rounded-xl border border-emerald-100 text-xs">
                  <div className="font-bold text-emerald-800">
                    Closed &amp; verified by {selected.verifiedBy} ({selected.verifiedByUsername})
                  </div>
                  <div className="font-mono text-[10px] text-emerald-700 break-all mt-1">
                    Signature: {selected.closureSignatureHash}
                  </div>
                  <div className="flex items-center gap-2 mt-2">
                    <button type="button" onClick={() => handleVerifySignature(selected)}
                      className="px-2.5 py-1 bg-white border border-emerald-200 rounded-lg text-xs font-bold text-emerald-700 hover:bg-emerald-100">
                      Verify Signature
                    </button>
                    {verifyResult && (
                      <span className={`font-bold ${verifyResult.startsWith('VALID') ? 'text-emerald-700' : verifyResult.startsWith('INVALID') ? 'text-red-600' : 'text-slate-500'}`}>
                        {verifyResult}
                      </span>
                    )}
                  </div>
                </div>
              )}
              {selected.legacyUnverifiedSigner && (
                <div className="mb-4 p-3 bg-amber-50 rounded-xl border border-amber-100 text-xs font-bold text-amber-800">
                  Legacy record: closed before login-based signing. "{selected.verifiedBy}" was typed in and
                  is not a verified signature.
                </div>
              )}
              <div className="space-y-2 mb-4">
                {selected.history.map((h, i) => (
                  <div key={i} className="p-3 bg-slate-50 rounded-xl border border-slate-100 text-xs">
                    <div className="font-bold text-slate-700">{h.fromStatus ?? '—'} → {h.toStatus}</div>
                    <div className="text-slate-500">{h.actor} · {new Date(h.occurredAt).toLocaleString()}</div>
                    <div className="text-slate-400 italic mt-1">{h.remarks}</div>
                  </div>
                ))}
              </div>
              {selected.status === 'CLOSED' && (
                <div className="p-4 bg-slate-50 rounded-2xl border border-slate-200 space-y-3">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-black uppercase text-slate-700">AS9100 Effectiveness Check</span>
                    <span className={`text-[10px] font-black px-2.5 py-0.5 rounded-full border ${
                      selected.effectivenessStatus === 'EFFECTIVE' ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                      : selected.effectivenessStatus === 'INEFFECTIVE' ? 'bg-rose-50 text-rose-700 border-rose-200'
                      : 'bg-amber-50 text-amber-700 border-amber-200'
                    }`}>
                      {selected.effectivenessStatus || 'PENDING'}
                    </span>
                  </div>
                  {selected.effectivenessCheckedAt && (
                    <div className="text-xs text-slate-600">
                      Checked by <b>{selected.effectivenessCheckedBy}</b> on {new Date(selected.effectivenessCheckedAt).toLocaleString()}:
                      <div className="italic mt-0.5">{selected.effectivenessNotes}</div>
                    </div>
                  )}
                  <form onSubmit={handleEffectivenessCheck} className="space-y-2">
                    <div className="grid grid-cols-2 gap-2">
                      <button type="button" onClick={() => setEffEffective(true)}
                        className={`py-2 rounded-xl text-xs font-black border ${effEffective ? 'bg-emerald-600 text-white border-emerald-600' : 'bg-white text-slate-600 border-slate-200'}`}>
                        EFFECTIVE (Verified)
                      </button>
                      <button type="button" onClick={() => setEffEffective(false)}
                        className={`py-2 rounded-xl text-xs font-black border ${!effEffective ? 'bg-rose-600 text-white border-rose-600' : 'bg-white text-slate-600 border-slate-200'}`}>
                        INEFFECTIVE (Action Needed)
                      </button>
                    </div>
                    <input placeholder="Evidence / audit verification notes *" value={effNotes}
                      onChange={e => setEffNotes(e.target.value)}
                      className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <button type="submit" disabled={effSubmitting}
                      className="w-full py-2 bg-slate-900 hover:bg-slate-800 text-white text-xs font-black rounded-xl disabled:opacity-60">
                      {effSubmitting ? 'Saving...' : 'Record Effectiveness Check'}
                    </button>
                  </form>
                </div>
              )}
            </div>
          ) : (
            <form onSubmit={handleAdvance} className="p-5 space-y-4">
              <div className="p-4 bg-slate-50 rounded-2xl border border-slate-100">
                <div className="font-black text-slate-900">{selected.capaNumber}</div>
                <div className="text-xs text-slate-500 font-medium mt-0.5">
                  Current stage: <b>{selected.status.replace(/_/g, ' ')}</b>
                </div>
              </div>

              {selected.status === 'OPEN' && (
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Root Cause *</label>
                  <textarea required rows={3} value={rootCause} onChange={e => setRootCause(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none" />
                </div>
              )}

              {selected.status === 'ROOT_CAUSE_LOGGED' && (
                <>
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Corrective Action *</label>
                    <textarea required rows={2} value={correctiveAction} onChange={e => setCorrectiveAction(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none" />
                  </div>
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Preventive Action</label>
                    <textarea rows={2} value={preventiveAction} onChange={e => setPreventiveAction(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none" />
                  </div>
                </>
              )}

              {selected.status === 'PENDING_VERIFICATION' && (
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Verification Remarks *</label>
                  <textarea required rows={2} value={verificationRemarks} onChange={e => setVerificationRemarks(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none" />
                </div>
              )}

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Signed By</label>
                  <div className="w-full px-4 py-2.5 bg-slate-100 border border-slate-200 rounded-xl text-sm text-slate-600">
                    {user?.fullName || user?.username} <span className="text-slate-400">(logged-in user)</span>
                  </div>
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Remarks *</label>
                  <input required value={remarks} onChange={e => setRemarks(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
              </div>

              <div className="flex gap-2">
                <button type="submit" disabled={submitting}
                  className="flex-1 py-3 rounded-xl font-black text-white bg-purple-600 hover:bg-purple-700 transition-all active:scale-95 flex items-center justify-center gap-2 shadow-lg disabled:opacity-60">
                  {submitting ? <Loader2 size={16} className="animate-spin" /> : <CheckCircle2 size={16} />}
                  {stageActionLabel[selected.status]}
                </button>
                <button type="button" onClick={handleReject} disabled={submitting}
                  className="px-4 py-3 rounded-xl font-black text-red-600 bg-red-50 hover:bg-red-100 transition-all disabled:opacity-60">
                  <XCircle size={16} />
                </button>
              </div>
            </form>
          )}
        </div>
      </div>

      {/* Modal for Opening a New CAPA */}
      {showOpenModal && (
        <div className="fixed inset-0 bg-slate-900/40 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-in fade-in duration-200">
          <div className="bg-white rounded-3xl p-6 max-w-md w-full shadow-2xl space-y-5 border border-slate-100">
            <div className="flex justify-between items-center pb-3 border-b border-slate-100">
              <div className="flex items-center gap-2">
                <div className="p-2 bg-purple-100 text-purple-700 rounded-xl">
                  <ClipboardList size={20} />
                </div>
                <div>
                  <h3 className="font-black text-slate-900">Open New CAPA</h3>
                  <p className="text-xs text-slate-400 font-bold">Select an open NCR to initialize action</p>
                </div>
              </div>
              <button onClick={() => setShowOpenModal(false)} className="text-slate-400 hover:text-slate-600 p-1">
                <X size={20} />
              </button>
            </div>

              <div className="grid grid-cols-2 gap-2">
                <button type="button" onClick={() => { setOpenMode('STANDALONE'); setCapaType('PREVENTIVE'); }}
                  className={`py-2 rounded-xl text-xs font-black border ${openMode === 'STANDALONE' ? 'bg-purple-600 text-white border-purple-600' : 'bg-slate-50 text-slate-600 border-slate-200'}`}>
                  Standalone Preventive
                </button>
                <button type="button" onClick={() => { setOpenMode('NCR'); setCapaType('CORRECTIVE'); }}
                  className={`py-2 rounded-xl text-xs font-black border ${openMode === 'NCR' ? 'bg-purple-600 text-white border-purple-600' : 'bg-slate-50 text-slate-600 border-slate-200'}`}>
                  NCR-Driven ({ncrs.length} open)
                </button>
              </div>

              {openMode === 'NCR' && ncrs.length === 0 ? (
                <div className="p-6 text-center text-slate-400">
                  <p className="font-bold text-sm">No open NCRs available. Switch to Standalone Preventive above to raise a proactive CAPA.</p>
                </div>
              ) : (
              <form onSubmit={handleCreateCapa} className="space-y-4">
                {openMode === 'NCR' ? (
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Select NCR *</label>
                    <select
                      value={newNcrId}
                      onChange={e => setNewNcrId(Number(e.target.value))}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm font-medium"
                    >
                      {ncrs.map(ncr => (
                        <option key={ncr.id} value={ncr.id}>
                          {ncr.ncrNumber} — {ncr.partName} (Batch {ncr.batchNumber})
                        </option>
                      ))}
                    </select>
                  </div>
                ) : (
                  <>
                    <div>
                      <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Title / Risk / Preventive Objective *</label>
                      <input type="text" required placeholder="e.g. Preventive calibration trend audit on CNC Cell B"
                        value={standaloneTitle} onChange={e => setStandaloneTitle(e.target.value)}
                        className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                    </div>
                    <div>
                      <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Source Reference (optional)</label>
                      <input type="text" placeholder="e.g. MGMT_REVIEW_2026, SPC_TREND"
                        value={standaloneSourceRef} onChange={e => setStandaloneSourceRef(e.target.value)}
                        className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                    </div>
                  </>
                )}

                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1.5">CAPA Type</label>
                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={() => setCapaType('CORRECTIVE')}
                      className={`py-2 rounded-xl text-xs font-bold border ${capaType === 'CORRECTIVE' ? 'bg-purple-600 text-white border-purple-600' : 'bg-slate-50 text-slate-600 border-slate-200'}`}
                    >
                      CORRECTIVE
                    </button>
                    <button
                      type="button"
                      onClick={() => setCapaType('PREVENTIVE')}
                      className={`py-2 rounded-xl text-xs font-bold border ${capaType === 'PREVENTIVE' ? 'bg-purple-600 text-white border-purple-600' : 'bg-slate-50 text-slate-600 border-slate-200'}`}
                    >
                      PREVENTIVE
                    </button>
                  </div>
                </div>

                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Owner Name *</label>
                  <input
                    type="text" required
                    placeholder="Responsible Quality Engineer"
                    value={ownerName}
                    onChange={e => setOwnerName(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                  />
                </div>

                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Target Close Date</label>
                  <input
                    type="date"
                    value={targetCloseDate}
                    onChange={e => setTargetCloseDate(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                  />
                </div>

                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Initial Remarks</label>
                  <textarea
                    rows={2}
                    placeholder="Scope or initial guidance..."
                    value={openRemarks}
                    onChange={e => setOpenRemarks(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none"
                  />
                </div>

                <div className="pt-2 flex gap-2">
                  <button
                    type="button" onClick={() => setShowOpenModal(false)}
                    className="flex-1 py-2.5 rounded-xl font-bold text-slate-600 bg-slate-100 hover:bg-slate-200 text-sm"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit" disabled={createSubmitting}
                    className="flex-1 py-2.5 rounded-xl font-black text-white bg-purple-600 hover:bg-purple-700 text-sm flex items-center justify-center gap-2 disabled:opacity-60"
                  >
                    {createSubmitting ? <Loader2 size={16} className="animate-spin" /> : <PlusCircle size={16} />}
                    Start CAPA
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

export default CapaPage;
