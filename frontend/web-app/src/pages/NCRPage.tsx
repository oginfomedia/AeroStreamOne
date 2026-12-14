import React, { useEffect, useState } from 'react';
import api from '../api/axios';
import toast from 'react-hot-toast';
import {
  ShieldAlert, Clock, CheckCircle2, FileWarning,
  Loader2, ChevronRight, RotateCcw, Trash2, PackageCheck,
  ClipboardList, PlusCircle, X, Wrench, UserCheck, XCircle
} from 'lucide-react';
import { ApiResponse, NonConformanceReport, DispositionRequest } from '../types/inventory';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { CAN_DISPOSITION_NCR, CAN_MANAGE_CAPA, CAN_MRB_APPROVE, hasAnyRole, mrbCanSecondSign } from '../utils/permissions';

const dispositionOptions: { value: DispositionRequest['dispositionType']; label: string; icon: React.ReactNode }[] = [
  { value: 'RETURN_TO_VENDOR', label: 'Return to Vendor', icon: <RotateCcw size={16} /> },
  { value: 'SCRAP', label: 'Scrap', icon: <Trash2 size={16} /> },
  { value: 'USE_AS_IS', label: 'Use As-Is (MRB + customer concession)', icon: <PackageCheck size={16} /> },
  { value: 'REWORK', label: 'Rework (MRB, then re-inspect)', icon: <Wrench size={16} /> },
];

// USE_AS_IS / REWORK need a second MRB signer before any stock moves (backend: DispositionType.requiresMrb)
const needsMrb = (t: DispositionRequest['dispositionType'] | null) => t === 'USE_AS_IS' || t === 'REWORK';

const NCRPage = () => {
  const navigate = useNavigate();
  const { user } = useAuth();
  const canDisposition = hasAnyRole(user?.roles, CAN_DISPOSITION_NCR);
  const canManageCapa = hasAnyRole(user?.roles, CAN_MANAGE_CAPA);
  const canMrbApprove = hasAnyRole(user?.roles, CAN_MRB_APPROVE);
  const signerName = user?.fullName || user?.username || '';
  const [mrbRemarks, setMrbRemarks] = useState('');
  const [verifyResult, setVerifyResult] = useState<string | null>(null);
  const [ncrs, setNcrs] = useState<NonConformanceReport[]>([]);
  // Closed NCRs — kept viewable so the disposition, signer and signature can be audited later.
  const [doneNcrs, setDoneNcrs] = useState<NonConformanceReport[]>([]);
  const [view, setView] = useState<'QUEUE' | 'DONE'>('QUEUE');
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<NonConformanceReport | null>(null);
  const [submitting, setSubmitting] = useState(false);

  // CAPA Modal state
  const [showCapaModal, setShowCapaModal] = useState(false);
  const [capaTargetNcr, setCapaTargetNcr] = useState<NonConformanceReport | null>(null);
  const [capaSubmitting, setCapaSubmitting] = useState(false);
  const [capaForm, setCapaForm] = useState({
    capaType: 'CORRECTIVE',
    ownerName: '',
    targetCloseDate: '',
    remarks: ''
  });

  const [form, setForm] = useState<DispositionRequest>({
    dispositionType: 'RETURN_TO_VENDOR',
    remarks: '',
    customerConcessionRef: '',
  });

  const fetchOpen = async () => {
    setLoading(true);
    try {
      // Queue = OPEN + proposals waiting for the MRB second signer
      const [open, pending, done] = await Promise.all([
        api.get<ApiResponse<NonConformanceReport[]>>('/inventory/ncr', { params: { status: 'OPEN' } }),
        api.get<ApiResponse<NonConformanceReport[]>>('/inventory/ncr', { params: { status: 'PENDING_MRB_APPROVAL' } }),
        api.get<ApiResponse<NonConformanceReport[]>>('/inventory/ncr', { params: { status: 'DISPOSITIONED' } }),
      ]);
      setNcrs([...pending.data.data, ...open.data.data]);
      setDoneNcrs([...done.data.data].sort((a, b) =>
        (b.dispositionedAt ?? b.createdAt).localeCompare(a.dispositionedAt ?? a.createdAt)));
    } catch {
      toast.error('Failed to fetch NCR queue.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchOpen(); }, []);

  const handleSelect = (ncr: NonConformanceReport) => {
    setSelected(ncr);
    setForm({ dispositionType: 'RETURN_TO_VENDOR', remarks: '', customerConcessionRef: '' });
    setMrbRemarks('');
    setVerifyResult(null);
  };

  const handleOpenCapaModal = (ncr: NonConformanceReport, e?: React.MouseEvent) => {
    if (e) e.stopPropagation();
    setCapaTargetNcr(ncr);
    setCapaForm({ capaType: 'CORRECTIVE', ownerName: '', targetCloseDate: '', remarks: '' });
    setShowCapaModal(true);
  };

  const handleCreateCapa = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!capaTargetNcr) return;
    if (!capaForm.ownerName.trim()) {
      toast.error('Owner Name is required');
      return;
    }

    setCapaSubmitting(true);
    try {
      await toast.promise(
        api.post(`/inventory/ncr/${capaTargetNcr.id}/capa`, {
          ...capaForm,
          targetCloseDate: capaForm.targetCloseDate ? `${capaForm.targetCloseDate}T00:00:00` : null,
        }),
        {
          loading: 'Initializing CAPA...',
          success: `CAPA created for NCR ${capaTargetNcr.ncrNumber}`,
          error: (err) => err.response?.data?.message || err.response?.data || 'Failed to open CAPA'
        }
      );
      setShowCapaModal(false);
      navigate('/capa');
    } catch {
    } finally {
      setCapaSubmitting(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    if (!form.remarks.trim()) {
      toast.error('Disposition remarks are required for traceability.');
      return;
    }
    if (form.dispositionType === 'USE_AS_IS' && !form.customerConcessionRef.trim()) {
      toast.error('Use As-Is needs the customer concession reference.');
      return;
    }

    setSubmitting(true);
    try {
      await toast.promise(
        api.post(`/inventory/ncr/${selected.id}/disposition`, form),
        {
          loading: `Recording ${form.dispositionType} disposition...`,
          success: needsMrb(form.dispositionType)
            ? `NCR ${selected.ncrNumber}: ${form.dispositionType} sent for MRB approval.`
            : `NCR ${selected.ncrNumber} dispositioned as ${form.dispositionType}.`,
          error: (err) => err.response?.data?.message || 'Disposition failed.',
        }
      );
      setSelected(null);
      fetchOpen();
    } catch {
      // toast.promise handles display
    } finally {
      setSubmitting(false);
    }
  };

  // MRB second signer: approve executes the stock move, reject sends the NCR back to OPEN.
  // Asks the backend to recompute the stored SHA-256 signature(s) and say whether they still match.
  const handleVerifySignature = async (ncr: NonConformanceReport) => {
    try {
      const res = await api.get<ApiResponse<NonConformanceReport>>(`/inventory/ncr/${ncr.id}/verify-signature`);
      const v = res.data.data;
      if (v.legacyUnverifiedSigner || v.dispositionSignatureValid == null) {
        setVerifyResult('Legacy / unsigned record — nothing to verify.');
      } else if (v.dispositionSignatureValid && v.mrbApprovalSignatureValid !== false) {
        setVerifyResult('VALID — record unchanged since it was signed.');
      } else {
        setVerifyResult('INVALID — record was changed after signing!');
      }
    } catch {
      toast.error('Signature check failed.');
    }
  };

  const handleMrbDecision = async (decision: 'approve' | 'reject') => {
    if (!selected) return;
    if (!mrbRemarks.trim()) {
      toast.error('MRB remarks are required.');
      return;
    }
    setSubmitting(true);
    try {
      await toast.promise(
        api.post(`/inventory/ncr/${selected.id}/mrb/${decision}`, { remarks: mrbRemarks }),
        {
          loading: decision === 'approve' ? 'Recording MRB approval...' : 'Rejecting proposal...',
          success: decision === 'approve'
            ? `NCR ${selected.ncrNumber} dispositioned as ${selected.dispositionType}.`
            : `Proposal rejected — NCR ${selected.ncrNumber} is open again.`,
          error: (err) => err.response?.data?.message || err.response?.data || 'MRB decision failed.',
        }
      );
      setSelected(null);
      fetchOpen();
    } catch {
      // toast.promise handles display
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-red-600 rounded-2xl text-white">
            <ShieldAlert size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Non-Conformance Reports</h1>
            <p className="text-slate-500 text-sm font-medium">
              Every QA rejection generates an NCR here. Rejected stock stays blocked until dispositioned.
            </p>
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center justify-between">
            <div className="flex items-center gap-1">
              {([['QUEUE', 'Open Queue', ncrs.length], ['DONE', 'Dispositioned', doneNcrs.length]] as const).map(([key, label, count]) => (
                <button key={key} type="button"
                  onClick={() => { setView(key); setSelected(null); setVerifyResult(null); }}
                  className={`px-3 py-1.5 rounded-xl text-xs font-black uppercase tracking-wider flex items-center gap-1.5 transition-all ${
                    view === key ? 'bg-slate-900 text-white' : 'text-slate-500 hover:bg-slate-100'
                  }`}>
                  {key === 'QUEUE' ? <Clock size={13} /> : <CheckCircle2 size={13} />}
                  {label}
                  <span className={`px-1.5 rounded-full text-[10px] ${view === key ? 'bg-white/20' : 'bg-slate-100'}`}>{count}</span>
                </button>
              ))}
            </div>
          </div>

          {loading ? (
            <div className="p-16 text-center"><Loader2 className="animate-spin text-red-500 mx-auto" size={28} /></div>
          ) : (view === 'QUEUE' ? ncrs : doneNcrs).length === 0 ? (
            <div className="p-16 text-center text-slate-300">
              <CheckCircle2 size={48} className="mx-auto mb-3 opacity-30" />
              <p className="font-bold uppercase tracking-widest text-xs">{view === 'QUEUE' ? 'No open NCRs' : 'No dispositioned NCRs yet'}</p>
            </div>
          ) : (
            <div className="divide-y divide-slate-50">
              {(view === 'QUEUE' ? ncrs : doneNcrs).map(ncr => (
                <div key={ncr.id} onClick={() => handleSelect(ncr)} role="button" tabIndex={0}
                  onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') handleSelect(ncr); }}
                  className={`w-full text-left p-5 hover:bg-slate-50 transition-all group cursor-pointer ${
                    selected?.id === ncr.id ? 'bg-red-50 border-l-4 border-red-600' : ''
                  }`}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="font-black text-slate-900 group-hover:text-red-600 transition-colors">
                        {ncr.ncrNumber}
                      </div>
                      <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                        {ncr.partName} · Batch {ncr.batchNumber}
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      {canManageCapa && (
                        ncr.hasActiveCapa ? (
                          <span
                            title="This NCR already has an active CAPA — see the CAPA page to progress it."
                            className="px-2.5 py-1 bg-slate-100 text-slate-500 rounded-lg text-xs font-bold border border-slate-200 flex items-center gap-1"
                          >
                            <ClipboardList size={12} /> CAPA Already Raised
                          </span>
                        ) : (
                          <button
                            type="button"
                            onClick={(e) => handleOpenCapaModal(ncr, e)}
                            className="px-2.5 py-1 bg-purple-50 hover:bg-purple-100 text-purple-700 rounded-lg text-xs font-bold border border-purple-200 transition-all flex items-center gap-1"
                          >
                            <ClipboardList size={12} /> Open CAPA
                          </button>
                        )
                      )}
                      <ChevronRight size={16} className="text-slate-300 group-hover:text-red-500 transition-colors" />
                    </div>
                  </div>
                  <div className="mt-2 text-[10px] text-slate-400 font-bold">
                    QTY: {ncr.quantity} units
                    {ncr.status === 'DISPOSITIONED' && (
                      <span className="ml-2 px-2 py-0.5 bg-emerald-100 text-emerald-700 rounded-full">
                        DISPOSITIONED · {ncr.dispositionType}
                      </span>
                    )}
                    {ncr.status === 'PENDING_MRB_APPROVAL' && (
                      <span className="ml-2 px-2 py-0.5 bg-amber-100 text-amber-700 rounded-full">
                        AWAITING MRB · {ncr.dispositionType}
                      </span>
                    )}
                  </div>
                  {ncr.reason && (
                    <p className="mt-1 text-xs text-slate-500 italic truncate">{ncr.reason}</p>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>

        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center gap-2">
            <FileWarning size={16} className="text-blue-500" />
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Disposition</h2>
          </div>

          {!selected ? (
            <div className="p-16 text-center text-slate-300">
              <ShieldAlert size={48} className="mx-auto mb-3 opacity-20" />
              <p className="font-bold uppercase tracking-widest text-xs">Select an NCR to disposition</p>
            </div>
          ) : selected.status === 'DISPOSITIONED' ? (
            <div className="p-5 space-y-4">
              <div className="p-4 bg-emerald-50 rounded-2xl border border-emerald-100 text-sm space-y-1.5">
                <div className="flex items-center justify-between">
                  <div className="font-black text-slate-900">{selected.ncrNumber}</div>
                  <span className="px-2.5 py-1 bg-emerald-600 text-white rounded-full text-[10px] font-black tracking-wider">DISPOSITIONED</span>
                </div>
                <div className="text-slate-700">{selected.partName} · Batch {selected.batchNumber} · Qty {selected.quantity}</div>
                {selected.reason && <div className="text-slate-500 italic">Rejection reason: {selected.reason}</div>}
                <div><span className="font-bold">Disposition:</span> {selected.dispositionType?.replace(/_/g, ' ')}</div>
                <div>
                  <span className="font-bold">Signed by:</span> {selected.dispositionedBy}
                  {selected.dispositionedUsername && ` (${selected.dispositionedUsername})`}
                  {selected.dispositionedAt && ` · ${new Date(selected.dispositionedAt).toLocaleString()}`}
                </div>
                {selected.dispositionRemarks && <div className="italic text-slate-600">"{selected.dispositionRemarks}"</div>}
                {selected.customerConcessionRef && <div><span className="font-bold">Customer concession:</span> {selected.customerConcessionRef}</div>}
                <div className="font-mono text-[10px] text-slate-400 break-all">Signature: {selected.dispositionSignatureHash ?? '—'}</div>
                {selected.mrbApprovedBy && (
                  <div className="pt-2 mt-2 border-t border-emerald-100 space-y-1">
                    <div>
                      <span className="font-bold">MRB approved by:</span> {selected.mrbApprovedBy}
                      {selected.mrbApprovedByUsername && ` (${selected.mrbApprovedByUsername})`}
                      {selected.mrbApprovedAt && ` · ${new Date(selected.mrbApprovedAt).toLocaleString()}`}
                    </div>
                    {selected.mrbRemarks && <div className="italic text-slate-600">"{selected.mrbRemarks}"</div>}
                    <div className="font-mono text-[10px] text-slate-400 break-all">MRB signature: {selected.mrbApprovalSignatureHash ?? '—'}</div>
                  </div>
                )}
                <div className="flex items-center gap-2 pt-2">
                  <button type="button" onClick={() => handleVerifySignature(selected)}
                    className="px-2.5 py-1 bg-white border border-slate-200 rounded-lg text-xs font-bold text-slate-600 hover:bg-slate-50">
                    Verify Signature
                  </button>
                  {verifyResult && (
                    <span className={`text-xs font-bold ${verifyResult.startsWith('VALID') ? 'text-emerald-600' : verifyResult.startsWith('INVALID') ? 'text-red-600' : 'text-slate-500'}`}>
                      {verifyResult}
                    </span>
                  )}
                </div>
              </div>
              <p className="text-[11px] text-slate-400 text-center">Closed NCR — read-only record for audit.</p>
            </div>
          ) : selected.status === 'PENDING_MRB_APPROVAL' ? (
            <div className="p-5 space-y-4">
              <div className="p-4 bg-amber-50 rounded-2xl border border-amber-100 text-sm space-y-1">
                <div className="font-black text-slate-900">{selected.partName} · Batch {selected.batchNumber} · Qty {selected.quantity}</div>
                <div><span className="font-bold">Proposed:</span> {selected.dispositionType}</div>
                <div><span className="font-bold">By (1st signer):</span> {selected.dispositionedBy} ({selected.dispositionedUsername})</div>
                {selected.customerConcessionRef && (
                  <div><span className="font-bold">Customer concession:</span> {selected.customerConcessionRef}</div>
                )}
                <div className="italic text-slate-600">{selected.dispositionRemarks}</div>
                <div className="font-mono text-[10px] text-slate-400 break-all">Signature: {selected.dispositionSignatureHash}</div>
                <div className="flex items-center gap-2 pt-1">
                  <button type="button" onClick={() => handleVerifySignature(selected)}
                    className="px-2.5 py-1 bg-white border border-slate-200 rounded-lg text-xs font-bold text-slate-600 hover:bg-slate-50">
                    Verify Signature
                  </button>
                  {verifyResult && (
                    <span className={`text-xs font-bold ${verifyResult.startsWith('VALID') ? 'text-emerald-600' : verifyResult.startsWith('INVALID') ? 'text-red-600' : 'text-slate-500'}`}>
                      {verifyResult}
                    </span>
                  )}
                </div>
              </div>

              {user?.username === selected.dispositionedUsername ? (
                <p className="text-xs text-red-500 font-bold text-center">You proposed this disposition — a different person must approve it.</p>
              ) : !canMrbApprove || !mrbCanSecondSign(selected.dispositionedByRoles, user?.roles) ? (
                <p className="text-xs text-slate-400 font-bold text-center">
                  MRB needs one QA signer and one Engineering / Manager signer.
                  Proposed by {selected.dispositionedUsername} ({(selected.dispositionedByRoles ?? []).join(', ') || 'roles unknown'}) —
                  waiting for a signer from the other side.
                </p>
              ) : (
                <>
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">MRB Remarks *</label>
                    <textarea rows={3} value={mrbRemarks} onChange={e => setMrbRemarks(e.target.value)}
                      placeholder="Engineering justification / reason for rejection..."
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none resize-none text-sm" />
                  </div>
                  <p className="text-xs text-slate-500">Signing as <span className="font-bold">{signerName}</span> (2nd MRB signer)</p>
                  <div className="flex gap-2">
                    <button type="button" disabled={submitting} onClick={() => handleMrbDecision('reject')}
                      className="flex-1 py-3 rounded-xl font-black text-red-700 bg-red-50 border border-red-200 hover:bg-red-100 flex items-center justify-center gap-2 disabled:opacity-60">
                      <XCircle size={16} /> Reject
                    </button>
                    <button type="button" disabled={submitting} onClick={() => handleMrbDecision('approve')}
                      className="flex-1 py-3 rounded-xl font-black text-white bg-emerald-600 hover:bg-emerald-700 flex items-center justify-center gap-2 disabled:opacity-60">
                      {submitting ? <Loader2 size={16} className="animate-spin" /> : <UserCheck size={16} />} Approve
                    </button>
                  </div>
                </>
              )}
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="p-5 space-y-4">
              <div className="p-4 bg-slate-50 rounded-2xl border border-slate-100">
                <div className="flex justify-between items-start">
                  <div>
                    <div className="font-black text-slate-900">{selected.partName}</div>
                    <div className="text-xs text-slate-500 font-medium mt-0.5">
                      Batch: <span className="font-mono font-bold text-red-600">{selected.batchNumber}</span>
                      {' · '} Qty: <span className="font-bold">{selected.quantity}</span>
                    </div>
                  </div>
                  {canManageCapa && (
                    selected.hasActiveCapa ? (
                      <span className="px-3 py-1.5 bg-slate-100 text-slate-500 rounded-xl text-xs font-black flex items-center gap-1.5">
                        <ClipboardList size={14} /> CAPA Already Raised
                      </span>
                    ) : (
                      <button
                        type="button"
                        onClick={() => handleOpenCapaModal(selected)}
                        className="px-3 py-1.5 bg-purple-600 hover:bg-purple-700 text-white rounded-xl text-xs font-black transition-all flex items-center gap-1.5 shadow-sm"
                      >
                        <ClipboardList size={14} /> Open CAPA
                      </button>
                    )
                  )}
                </div>
                {selected.reason && (
                  <p className="mt-2 text-xs text-slate-600 italic">Rejection reason: {selected.reason}</p>
                )}
                <div className="pt-2">
                  <Link to="/capa" className="text-xs font-bold text-purple-600 hover:text-purple-700">
                    View CAPAs →
                  </Link>
                </div>
              </div>

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-2 block tracking-wider">
                  Disposition *
                </label>
                <div className="space-y-2">
                  {dispositionOptions.map(opt => (
                    <button key={opt.value} type="button"
                      onClick={() => setForm({ ...form, dispositionType: opt.value })}
                      className={`w-full py-3 px-4 rounded-xl font-bold text-sm flex items-center gap-2 border-2 transition-all ${
                        form.dispositionType === opt.value
                          ? 'bg-slate-900 text-white border-slate-900'
                          : 'bg-white text-slate-500 border-slate-200 hover:border-slate-400'
                      }`}>
                      {opt.icon} {opt.label}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                  Remarks * <span className="text-slate-400 font-normal normal-case">(required for traceability)</span>
                </label>
                <textarea required rows={3} value={form.remarks}
                  placeholder="Disposition justification..."
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-red-500/10 focus:border-red-500 outline-none resize-none text-sm"
                  onChange={e => setForm({ ...form, remarks: e.target.value })} />
              </div>

              {needsMrb(form.dispositionType) && (
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                    Customer Concession Ref {form.dispositionType === 'USE_AS_IS' ? '*' : '(optional)'}
                  </label>
                  <input type="text" value={form.customerConcessionRef}
                    required={form.dispositionType === 'USE_AS_IS'}
                    placeholder="e.g. CONC-BOE-2026-0147"
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-red-500/10 focus:border-red-500 outline-none text-sm"
                    onChange={e => setForm({ ...form, customerConcessionRef: e.target.value })} />
                  <p className="text-[11px] text-amber-600 font-bold mt-1">
                    Needs a second MRB signer (Engineering / Manager) before stock moves.
                  </p>
                </div>
              )}

              <p className="text-xs text-slate-500">
                Signing as <span className="font-bold">{signerName}</span> — taken from your login, not typed.
              </p>

              {canDisposition ? (
                <button type="submit" disabled={submitting}
                  className="w-full py-3 rounded-xl font-black text-white bg-slate-900 hover:bg-black transition-all active:scale-95 flex items-center justify-center gap-2 shadow-lg disabled:opacity-60">
                  {submitting ? <Loader2 size={16} className="animate-spin" /> : <CheckCircle2 size={16} />}
                  {needsMrb(form.dispositionType) ? 'Propose to MRB' : 'Confirm Disposition'}
                </button>
              ) : (
                <p className="text-xs text-slate-400 font-bold text-center">Only QA Inspectors, Managers, or Admins can disposition an NCR.</p>
              )}
            </form>
          )}
        </div>
      </div>

      {/* Modal for Opening a CAPA */}
      {showCapaModal && capaTargetNcr && (
        <div className="fixed inset-0 bg-slate-900/40 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-in fade-in duration-200">
          <div className="bg-white rounded-3xl p-6 max-w-md w-full shadow-2xl space-y-5 border border-slate-100">
            <div className="flex justify-between items-center pb-3 border-b border-slate-100">
              <div className="flex items-center gap-2">
                <div className="p-2 bg-purple-100 text-purple-700 rounded-xl">
                  <ClipboardList size={20} />
                </div>
                <div>
                  <h3 className="font-black text-slate-900">Initialize CAPA</h3>
                  <p className="text-xs text-slate-400 font-bold">Against {capaTargetNcr.ncrNumber}</p>
                </div>
              </div>
              <button onClick={() => setShowCapaModal(false)} className="text-slate-400 hover:text-slate-600 p-1">
                <X size={20} />
              </button>
            </div>

            <form onSubmit={handleCreateCapa} className="space-y-4">
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase block mb-1.5">CAPA Type</label>
                <div className="grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    onClick={() => setCapaForm({ ...capaForm, capaType: 'CORRECTIVE' })}
                    className={`py-2 rounded-xl text-xs font-bold border ${capaForm.capaType === 'CORRECTIVE' ? 'bg-purple-600 text-white border-purple-600' : 'bg-slate-50 text-slate-600 border-slate-200'}`}
                  >
                    CORRECTIVE
                  </button>
                  <button
                    type="button"
                    onClick={() => setCapaForm({ ...capaForm, capaType: 'PREVENTIVE' })}
                    className={`py-2 rounded-xl text-xs font-bold border ${capaForm.capaType === 'PREVENTIVE' ? 'bg-purple-600 text-white border-purple-600' : 'bg-slate-50 text-slate-600 border-slate-200'}`}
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
                  value={capaForm.ownerName}
                  onChange={e => setCapaForm({ ...capaForm, ownerName: e.target.value })}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                />
              </div>

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Target Close Date</label>
                <input
                  type="date"
                  value={capaForm.targetCloseDate}
                  onChange={e => setCapaForm({ ...capaForm, targetCloseDate: e.target.value })}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                />
              </div>

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Initial Remarks</label>
                <textarea
                  rows={2}
                  placeholder="Scope or initial guidance..."
                  value={capaForm.remarks}
                  onChange={e => setCapaForm({ ...capaForm, remarks: e.target.value })}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none"
                />
              </div>

              <div className="pt-2 flex gap-2">
                <button
                  type="button" onClick={() => setShowCapaModal(false)}
                  className="flex-1 py-2.5 rounded-xl font-bold text-slate-600 bg-slate-100 hover:bg-slate-200 text-sm"
                >
                  Cancel
                </button>
                <button
                  type="submit" disabled={capaSubmitting}
                  className="flex-1 py-2.5 rounded-xl font-black text-white bg-purple-600 hover:bg-purple-700 text-sm flex items-center justify-center gap-2 disabled:opacity-60"
                >
                  {capaSubmitting ? <Loader2 size={16} className="animate-spin" /> : <PlusCircle size={16} />}
                  Start CAPA
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default NCRPage;
