import React, { useEffect, useRef, useState } from 'react';
import api from '../api/axios';
import qaApi from '../api/qaAxios';
import {
  ShieldCheck, Clock, CheckCircle2, XCircle,
  Loader2, ChevronRight, AlertTriangle, FileText, User
} from 'lucide-react';
import { Part, StockBalance, ApiResponse, InspectionRequest, InspectionReport } from '../types/inventory';
import toast from 'react-hot-toast';
import { ReceiptModal } from '../components/ReceiptModal';
import { CertificateOfConformanceDocument } from '../components/CertificateOfConformanceDocument';
import { CertificateOfConformance, Equipment } from '../types/qa';
import { useAuth } from '../context/AuthContext';
import { authApi } from '../api/authAxios';
import { personLabel } from '../utils/personLabel';

// Operator proven by auth-service (login or badge scan + password). The token is
// valid 5 minutes and only for the batch it was issued for.
interface VerifiedOperator {
  username: string;
  fullName: string | null;
  badgeNumber: string | null;
  token: string;
  expiresAt: number; // epoch ms
}

// This page talks to TWO services:
// api      → inventory-service (localhost:8081) — fetch PENDING_QA batches
// qaApi    → qa-service        (localhost:8082) — submit decisions, fetch history

const statusStyle: Record<string, string> = {
  APPROVED:   'bg-emerald-50 text-emerald-700 border-emerald-200',
  PENDING_QA: 'bg-amber-50 text-amber-700 border-amber-200',
  REJECTED:   'bg-red-50 text-red-700 border-red-200',
};

// One PENDING_QA batch for a part. A part's top-level status/batchNumber only ever
// summarizes its APPROVED stock, so the queue must be built from `part.balances` —
// a part can have several pending batches (or a pending one alongside approved
// stock from an earlier GRN) at the same time.
interface PendingBatch {
  part: Part;
  balance: StockBalance;
}

const QAInspection = () => {
  // The QA signature is the logged-in user — the backend overwrites inspectorName with the
  // JWT identity anyway, so the UI shows it read-only instead of a free-text box.
  const { user } = useAuth();
  const currentInspector = user?.username || '';  // unique ID — used for comparisons
  const currentInspectorLabel = personLabel(user?.fullName, user?.username);
  const [pendingBatches, setPendingBatches] = useState<PendingBatch[]>([]);
  const [allParts, setAllParts] = useState<Part[]>([]); // for the history part picker
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<PendingBatch | null>(null);
  // The part whose history is shown. Separate from `selected` so the history (and its
  // Generate CoC buttons) stays visible after the decided batch leaves the queue.
  const [historyPart, setHistoryPart] = useState<Part | null>(null);
  // Batches decided in this session. inventory-service applies a QA decision a moment
  // later (via Kafka), so a fresh fetch can still list them as PENDING_QA — hide them
  // until inventory confirms they're gone, instead of making the user refresh.
  const decidedKeys = useRef<Set<string>>(new Set());
  const [history, setHistory] = useState<InspectionReport[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [printCoc, setPrintCoc] = useState<CertificateOfConformance | null>(null);
  const [showQaSignOffModal, setShowQaSignOffModal] = useState(false);

  // Operator sign-off (step 1 of dual sign-off)
  const [opMode, setOpMode] = useState<'login' | 'badge'>('badge');
  const [opUsername, setOpUsername] = useState('');
  const [opBadge, setOpBadge] = useState('');
  const [opPassword, setOpPassword] = useState('');
  const [opVerifying, setOpVerifying] = useState(false);
  const [verifiedOperator, setVerifiedOperator] = useState<VerifiedOperator | null>(null);

  const resetOperatorSignOff = () => {
    setVerifiedOperator(null);
    setOpUsername('');
    setOpBadge('');
    setOpPassword('');
  };

  const [equipmentList, setEquipmentList] = useState<Equipment[]>([]);

  const [form, setForm] = useState<InspectionRequest>({
    partId: 0,
    batchNumber: '',
    approvedQty: 0,
    rejectedQty: 0,
    totalQuantity: 0,
    criteria: '',
    remarks: '',
    certificateNumber: '',
    inspectorName: '',
    location: '',
    equipmentAssetTag: '',
    operatorName: '',
    operatorStampCode: '',
    qaBadgeNumber: '',
  });

  // Fetch all parts and flatten every PENDING_QA batch across all of them
  const batchKey = (partId: number, batchNumber: string) => `${partId}|${batchNumber}`;

  // silent = background refresh (no spinner, no error toast)
  const fetchPending = async (silent = false): Promise<PendingBatch[]> => {
    if (!silent) setLoading(true);
    try {
      const res = await api.get<ApiResponse<Part[]>>('/inventory');
      setAllParts(res.data.data);
      const listed = new Set<string>();
      const pending: PendingBatch[] = [];
      res.data.data.forEach(part => {
        (part.balances || [])
          .filter(b => b.status === 'PENDING_QA')
          .forEach(balance => {
            const key = batchKey(part.id, balance.batchNumber);
            listed.add(key);
            // Already decided here; inventory just hasn't applied it yet
            if (!decidedKeys.current.has(key)) pending.push({ part, balance });
          });
      });
      // Once inventory stops listing a decided batch, stop tracking it
      decidedKeys.current.forEach(k => { if (!listed.has(k)) decidedKeys.current.delete(k); });
      setPendingBatches(pending);
      return pending;
    } catch {
      if (!silent) toast.error('Failed to fetch pending batches.');
      return [];
    } finally {
      if (!silent) setLoading(false);
    }
  };

  const loadHistory = async (part: Part) => {
    setHistoryPart(part);
    setHistoryLoading(true);
    try {
      const res = await qaApi.get<ApiResponse<InspectionReport[]>>(`/qa/part/${part.id}/history`);
      setHistory(res.data.data);
    } catch {
      setHistory([]);
    } finally {
      setHistoryLoading(false);
    }
  };

  useEffect(() => {
    fetchPending();
    qaApi.get<ApiResponse<Equipment[]>>('/qa/calibration/equipment')
      .then(res => setEquipmentList(res.data.data))
      .catch(() => {});
  }, []);

  // When user clicks a pending batch — populate form and fetch this part's QA history
  const handleSelectBatch = async (entry: PendingBatch) => {
    setSelected(entry);
    resetOperatorSignOff(); // a sign-off is only valid for the batch it was given for
    setForm({
      partId: entry.part.id,
      batchNumber: entry.balance.batchNumber,
      // Default to fully approved — the inspector edits the split if some of the
      // batch needs to be rejected instead.
      approvedQty: entry.balance.quantity,
      rejectedQty: 0,
      totalQuantity: entry.balance.quantity,
      criteria: '',
      remarks: '',
      certificateNumber: '',
      inspectorName: currentInspector,
      location: entry.balance.location || '',
      equipmentAssetTag: '',
      operatorName: '',
      operatorStampCode: '',
      qaBadgeNumber: '',
    });

    // Fetch inspection history for this part from qa-service
    await loadHistory(entry.part);
  };

  // Operator proves identity with THEIR OWN password (typed username, or scanned badge).
  // auth-service checks it and returns a short-lived co-sign token for this exact batch.
  const verifyOperator = async () => {
    if (!selected) return;
    const id = opMode === 'badge' ? opBadge.trim() : opUsername.trim();
    if (!id || !opPassword) {
      toast.error(opMode === 'badge' ? 'Scan the operator badge and enter their password.' : 'Enter the operator username and password.');
      return;
    }
    setOpVerifying(true);
    try {
      const res = await authApi.post<{ signOffToken: string; username: string; fullName: string | null; badgeNumber: string | null; expiresAt: string }>(
        '/cosign',
        {
          ...(opMode === 'badge' ? { badgeNumber: id } : { username: id }),
          password: opPassword,
          partId: form.partId,
          batchNumber: form.batchNumber,
        }
      );
      const parsed = Date.parse(res.data.expiresAt);
      const op: VerifiedOperator = {
        username: res.data.username,
        fullName: res.data.fullName,
        badgeNumber: res.data.badgeNumber,
        token: res.data.signOffToken,
        expiresAt: Number.isNaN(parsed) ? Date.now() + 5 * 60 * 1000 : parsed,
      };
      setVerifiedOperator(op);
      setForm(f => ({
        ...f,
        operatorName: personLabel(op.fullName, op.username),
        operatorStampCode: f.operatorStampCode || op.badgeNumber || '',
      }));
      toast.success(`Operator verified: ${personLabel(op.fullName, op.username)}`);
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'Operator verification failed.');
    } finally {
      setOpPassword(''); // never keep the operator's password around
      setOpVerifying(false);
    }
  };

  const operatorSignOffValid = () => !!verifiedOperator && verifiedOperator.expiresAt > Date.now();

  // Step 1: Validate form & open Secondary QA Buy-Off modal if approving any qty
  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.remarks.trim()) {
      toast.error('Remarks are mandatory for aerospace traceability.');
      return;
    }
    if (form.approvedQty + form.rejectedQty !== form.totalQuantity) {
      toast.error(`Approved (${form.approvedQty}) + Rejected (${form.rejectedQty}) must equal the batch total (${form.totalQuantity}).`);
      return;
    }

    if (form.approvedQty > 0) {
      if (!verifiedOperator) {
        toast.error('Operator must verify first (login or badge scan) before QA Buy-Off.');
        return;
      }
      if (!operatorSignOffValid()) {
        resetOperatorSignOff();
        toast.error('Operator sign-off expired (5 minutes). Please verify the operator again.');
        return;
      }
      if (!form.operatorStampCode?.trim()) {
        toast.error('Operator Stamp Code is required (scan the badge or enter the stamp).');
        return;
      }
      setShowQaSignOffModal(true);
      return;
    }

    // Pure rejection does not require QA dual release buy-off
    await executeSubmit();
  };

  // Step 2: Submit QA decision → qa-service → Kafka → inventory auto-updates
  const executeSubmit = async () => {
    if (form.approvedQty > 0) {
      if (!currentInspector || !form.qaBadgeNumber?.trim()) {
        toast.error('QA Badge Number is mandatory (and you must be logged in).');
        return;
      }
      if (verifiedOperator?.username.trim().toLowerCase() === currentInspector.trim().toLowerCase()) {
        toast.error('AS9100 Rule: Operator and QA Inspector must be two different individuals.');
        return;
      }
      // The operator may have expired while the QA Buy-Off modal was open
      if (!operatorSignOffValid()) {
        setShowQaSignOffModal(false);
        resetOperatorSignOff();
        toast.error('Operator sign-off expired (5 minutes). Please verify the operator again.');
        return;
      }
    }

    const isPartial = form.approvedQty > 0 && form.rejectedQty > 0;
    const isApproved = form.rejectedQty === 0;

    setShowQaSignOffModal(false);
    setSubmitting(true);
    try {
      await toast.promise(
        qaApi.post<ApiResponse<InspectionReport>>('/qa/inspect', {
          ...form,
          inspectorName: currentInspector,
          operatorSignOffToken: verifiedOperator?.token,
        }),
        {
          loading: 'Processing QA decision for GRN batch...',
          success: (res) =>
            isPartial
              ? `⚠️ Partial: ${form.approvedQty} Accepted / ${form.rejectedQty} Rejected for batch ${res.data.data.batchNumber}.`
              : isApproved
              ? `✅ GRN Approved — OK Qty transferred to store. Stock updated for batch ${res.data.data.batchNumber}.`
              : `❌ GRN Rejected — Material blocked. Batch ${res.data.data.batchNumber} moved to REJECTED stock.`,
          error: (err) => err.response?.data?.message || 'Submission failed.',
        }
      );

      // The whole batch is decided (approved + rejected = total), so it leaves the queue now.
      // inventory-service applies the decision a moment later via Kafka; hide the batch
      // until then and re-check in the background instead of making the user refresh.
      const decided = selected;
      if (decided) {
        const key = batchKey(decided.part.id, decided.balance.batchNumber);
        decidedKeys.current.add(key);
        setPendingBatches(prev => prev.filter(p => batchKey(p.part.id, p.balance.batchNumber) !== key));
        setSelected(null);
        resetOperatorSignOff();
        await loadHistory(decided.part); // the new report shows in history right away
      }
      setTimeout(() => fetchPending(true), 2500);
    } catch {
      // toast.promise handles display
    } finally {
      setSubmitting(false);
    }
  };

  const handleGenerateCoc = async (report: InspectionReport) => {
    if (!historyPart) return;
    try {
      const res = await toast.promise(
        qaApi.post<ApiResponse<CertificateOfConformance>>('/qa/coc', {
          inspectionReportId: report.id,
          partName: historyPart.name,
          skuCode: historyPart.serialNumber,
          // issuedBy is set by the server from the logged-in user
        }),
        { loading: 'Generating certificate...', success: 'Certificate ready', error: (err) => err.response?.data?.message || 'Failed to generate certificate' }
      );
      setPrintCoc(res.data.data);
    } catch {}
  };


  const isExpired = (expiryDate: string | null) =>
    expiryDate ? new Date(expiryDate) < new Date() : false;

  return (
    <div className="space-y-6 animate-in fade-in duration-500">

      {/* Header */}
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-blue-600 rounded-2xl text-white">
            <ShieldCheck size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">GRN Approval — Concern Department</h1>
            <p className="text-slate-500 text-sm font-medium">
              Step 3: Concern department reviews inward GRN and approves material.
              Based on GRN remark, OK Qty will transfer to store and stock will update.
            </p>
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">

        {/* LEFT — Pending Queue */}
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Clock size={16} className="text-amber-500" />
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                GRN Approval Queue
              </h2>
            </div>
            <span className="bg-amber-100 text-amber-700 text-xs font-black px-3 py-1 rounded-full">
              {pendingBatches.length} PENDING APPROVAL
            </span>
          </div>

          {loading ? (
            <div className="p-16 text-center">
              <Loader2 className="animate-spin text-blue-500 mx-auto" size={28} />
            </div>
          ) : pendingBatches.length === 0 ? (
            <div className="p-16 text-center text-slate-300">
              <CheckCircle2 size={48} className="mx-auto mb-3 opacity-30" />
              <p className="font-bold uppercase tracking-widest text-xs">All batches inspected</p>
            </div>
          ) : (
            <div className="divide-y divide-slate-50">
              {pendingBatches.map(entry => {
                const { part, balance } = entry;
                return (
                <button
                  key={`${part.id}-${balance.batchNumber}`}
                  onClick={() => handleSelectBatch(entry)}
                  className={`w-full text-left p-5 hover:bg-slate-50 transition-all group ${
                    selected?.part.id === part.id && selected?.balance.batchNumber === balance.batchNumber
                      ? 'bg-blue-50 border-l-4 border-blue-600' : ''
                  }`}
                >
                  <div className="flex justify-between items-start">
                    <div className="flex-1">
                      <div className="font-black text-slate-900 group-hover:text-blue-600 transition-colors">
                        {part.name}
                      </div>
                      <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                        SKU: {part.serialNumber}
                      </div>
                      <div className="flex items-center gap-2 mt-2 flex-wrap">
                        {balance.batchNumber && (
                          <span className="bg-blue-50 text-blue-600 px-2 py-0.5 rounded text-[10px] font-mono font-bold border border-blue-100">
                            {balance.batchNumber}
                          </span>
                        )}
                        {balance.location && (
                          <span className="text-[10px] text-slate-400 font-bold">
                            📍 {balance.location}
                          </span>
                        )}
                        {isExpired(balance.expiryDate) && (
                          <span className="bg-red-50 text-red-600 px-2 py-0.5 rounded text-[10px] font-black border border-red-100 flex items-center gap-1">
                            <AlertTriangle size={8} /> EXPIRED
                          </span>
                        )}
                      </div>
                    </div>
                    <div className="flex items-center gap-2 ml-4">
                      <span className={`text-[10px] font-black px-2 py-1 rounded-full border ${
                        part.criticality === 'HIGH' ? 'bg-red-50 text-red-600 border-red-200' :
                        part.criticality === 'MEDIUM' ? 'bg-amber-50 text-amber-600 border-amber-200' :
                        'bg-emerald-50 text-emerald-600 border-emerald-200'
                      }`}>
                        {part.criticality}
                      </span>
                      <ChevronRight size={16} className="text-slate-300 group-hover:text-blue-500 transition-colors" />
                    </div>
                  </div>

                  <div className="mt-2 text-[10px] text-slate-400 font-bold">
                    QTY: {balance.quantity} units · {part.partType || 'No type'}
                  </div>
                </button>
                );
              })}
            </div>
          )}
        </div>

        {/* RIGHT — Inspection Form + History */}
        <div className="space-y-6">

          {/* Decision Form */}
          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-5 border-b border-slate-100 flex items-center gap-2">
              <FileText size={16} className="text-blue-500" />
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                Department Approval — GRN Review
              </h2>
            </div>

            {!selected ? (
              <div className="p-16 text-center text-slate-300">
                <ShieldCheck size={48} className="mx-auto mb-3 opacity-20" />
                <p className="font-bold uppercase tracking-widest text-xs">
                  Select a GRN batch from the queue to approve
                </p>
              </div>
            ) : (
              <form onSubmit={handleSubmit} className="p-5 space-y-4">

                {/* Selected batch info */}
                <div className="p-4 bg-slate-50 rounded-2xl border border-slate-100">
                  <div className="font-black text-slate-900">{selected.part.name}</div>
                  <div className="text-xs text-slate-500 font-medium mt-0.5">
                    Batch: <span className="font-mono font-bold text-blue-600">{selected.balance.batchNumber}</span>
                    {' · '} Qty: <span className="font-bold">{selected.balance.quantity}</span>
                    {' · '} Location: <span className="font-bold">{selected.balance.location || 'N/A'}</span>
                  </div>
                  {isExpired(selected.balance.expiryDate) && (
                    <div className="mt-2 p-2 bg-red-50 rounded-xl border border-red-100 text-xs text-red-600 font-bold flex items-center gap-2">
                      <AlertTriangle size={12} />
                      Batch expired on {new Date(selected.balance.expiryDate!).toLocaleDateString()} — consider REJECTED
                    </div>
                  )}
                </div>

                {/* Approved / Rejected quantity split */}
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-2 block tracking-wider">
                    Approved / Rejected Qty * <span className="text-slate-400 font-normal normal-case">(must sum to {form.totalQuantity})</span>
                  </label>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <div className="flex items-center gap-2 mb-1 text-emerald-600 font-black text-xs">
                        <CheckCircle2 size={14} /> APPROVED QTY
                      </div>
                      <input
                        type="number" min={0} max={form.totalQuantity} required
                        value={form.approvedQty}
                        onChange={e => {
                          const approvedQty = Math.max(0, Math.min(form.totalQuantity, Number(e.target.value)));
                          setForm({ ...form, approvedQty, rejectedQty: form.totalQuantity - approvedQty });
                        }}
                        className="w-full px-4 py-2.5 bg-emerald-50 border-2 border-emerald-200 rounded-xl focus:ring-4 focus:ring-emerald-500/10 focus:border-emerald-500 outline-none text-sm font-bold"
                      />
                    </div>
                    <div>
                      <div className="flex items-center gap-2 mb-1 text-red-600 font-black text-xs">
                        <XCircle size={14} /> REJECTED QTY
                      </div>
                      <input
                        type="number" min={0} max={form.totalQuantity} required
                        value={form.rejectedQty}
                        onChange={e => {
                          const rejectedQty = Math.max(0, Math.min(form.totalQuantity, Number(e.target.value)));
                          setForm({ ...form, rejectedQty, approvedQty: form.totalQuantity - rejectedQty });
                        }}
                        className="w-full px-4 py-2.5 bg-red-50 border-2 border-red-200 rounded-xl focus:ring-4 focus:ring-red-500/10 focus:border-red-500 outline-none text-sm font-bold"
                      />
                    </div>
                  </div>
                  {form.approvedQty > 0 && form.rejectedQty > 0 && (
                    <p className="mt-2 text-[10px] text-amber-600 font-bold uppercase tracking-wider">
                      ⚠ Partial split — {form.approvedQty} accepted, {form.rejectedQty} rejected (an NCR will be raised for the rejected portion)
                    </p>
                  )}
                </div>

                {/* Criteria */}
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                    Acceptance Criteria <span className="text-slate-400 font-normal normal-case">(spec/standard applied)</span>
                  </label>
                  <textarea
                    rows={2}
                    placeholder="e.g. Visual inspection per drawing rev C, dimensional check ±0.05mm..."
                    value={form.criteria}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none resize-none text-sm"
                    onChange={e => setForm({ ...form, criteria: e.target.value })}
                  />
                </div>

                {/* Remarks */}
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                    QA Remarks * <span className="text-slate-400 font-normal normal-case">(required for traceability)</span>
                  </label>
                  <textarea
                    required
                    rows={3}
                    placeholder="Inspection notes, test results, failure reasons..."
                    value={form.remarks}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none resize-none text-sm"
                    onChange={e => setForm({ ...form, remarks: e.target.value })}
                  />
                </div>

                {/* Dual Sign-Off: Step 1 — Operator verifies with their OWN login or badge scan */}
                <div className="p-3 bg-blue-50/50 rounded-2xl border border-blue-100 space-y-3">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-bold text-slate-600 uppercase tracking-wider flex items-center gap-1">
                      <User size={10} /> Operator Sign-Off {form.approvedQty > 0 ? '*' : '(optional for rejection)'}
                    </span>
                    {!verifiedOperator && (
                      <div className="flex bg-white rounded-lg border border-slate-200 p-0.5 text-[10px] font-black">
                        {(['badge', 'login'] as const).map(m => (
                          <button key={m} type="button" onClick={() => setOpMode(m)}
                            className={`px-2.5 py-1 rounded-md ${opMode === m ? 'bg-blue-600 text-white' : 'text-slate-500'}`}>
                            {m === 'badge' ? 'SCAN BADGE' : 'LOGIN'}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>

                  {verifiedOperator ? (
                    <div className="flex items-center justify-between p-2.5 bg-emerald-50 border border-emerald-200 rounded-xl">
                      <span className="text-xs font-bold text-emerald-700 flex items-center gap-1.5">
                        <CheckCircle2 size={14} /> Verified: {personLabel(verifiedOperator.fullName, verifiedOperator.username)}
                        {verifiedOperator.badgeNumber && <span className="font-mono">({verifiedOperator.badgeNumber})</span>}
                        <span className="text-emerald-600/70 font-medium">
                          · valid until {new Date(verifiedOperator.expiresAt).toLocaleTimeString()}
                        </span>
                      </span>
                      <button type="button" onClick={() => { resetOperatorSignOff(); setForm(f => ({ ...f, operatorName: '', operatorStampCode: '' })); }}
                        className="text-[10px] font-black text-slate-500 hover:text-red-600">
                        CHANGE
                      </button>
                    </div>
                  ) : (
                    <div className="grid grid-cols-[1fr_1fr_auto] gap-2"
                      // Enter inside these fields verifies the operator instead of submitting the inspection form
                      onKeyDown={e => { if (e.key === 'Enter') { e.preventDefault(); verifyOperator(); } }}>
                      {opMode === 'badge' ? (
                        <input
                          type="text"
                          autoComplete="off"
                          placeholder="Scan operator badge..."
                          value={opBadge}
                          className="w-full px-3 py-2.5 bg-white border border-slate-200 rounded-xl outline-none text-sm font-mono focus:border-blue-500"
                          onChange={e => setOpBadge(e.target.value.toUpperCase())}
                        />
                      ) : (
                        <input
                          type="text"
                          autoComplete="off"
                          placeholder="Operator username"
                          value={opUsername}
                          className="w-full px-3 py-2.5 bg-white border border-slate-200 rounded-xl outline-none text-sm focus:border-blue-500"
                          onChange={e => setOpUsername(e.target.value)}
                        />
                      )}
                      <input
                        type="password"
                        autoComplete="new-password"
                        placeholder="Operator password"
                        value={opPassword}
                        className="w-full px-3 py-2.5 bg-white border border-slate-200 rounded-xl outline-none text-sm focus:border-blue-500"
                        onChange={e => setOpPassword(e.target.value)}
                      />
                      <button type="button" onClick={verifyOperator} disabled={opVerifying}
                        className="px-3 py-2.5 bg-blue-600 hover:bg-blue-700 text-white text-xs font-black rounded-xl disabled:opacity-60">
                        {opVerifying ? <Loader2 size={14} className="animate-spin" /> : 'Verify Operator'}
                      </button>
                    </div>
                  )}

                  <div>
                    <label className="text-xs font-bold text-slate-600 uppercase mb-1.5 block tracking-wider">
                      Operator Stamp Code {form.approvedQty > 0 ? '*' : ''}
                    </label>
                    <input
                      type="text"
                      placeholder="OP-STAMP-104"
                      value={form.operatorStampCode || ''}
                      className="w-full px-4 py-2.5 bg-white border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none text-sm font-mono"
                      onChange={e => setForm({ ...form, operatorStampCode: e.target.value.toUpperCase() })}
                    />
                  </div>
                </div>

                <div className="grid grid-cols-3 gap-3">
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                      Certificate No.
                    </label>
                    <input
                      type="text"
                      placeholder="CERT-2024-001"
                      value={form.certificateNumber}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none text-sm"
                      onChange={e => setForm({ ...form, certificateNumber: e.target.value })}
                    />
                  </div>
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider flex items-center gap-1">
                      <User size={10} /> Inspector
                    </label>
                    <input
                      type="text"
                      readOnly
                      title="QA sign-off is recorded as the logged-in user"
                      value={currentInspectorLabel}
                      className="w-full px-4 py-2.5 bg-slate-100 border border-slate-200 rounded-xl outline-none text-sm text-slate-600 cursor-not-allowed"
                    />
                  </div>
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                      Calibrated Tool {form.approvedQty > 0 ? '*' : '(optional for rejection)'}
                    </label>
                    <select
                      value={form.equipmentAssetTag || ''}
                      onChange={e => setForm({ ...form, equipmentAssetTag: e.target.value })}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none text-sm font-medium"
                    >
                      <option value="">Select Gauge / Tool...</option>
                      {equipmentList.map(e => {
                        const locked = e.status !== 'ACTIVE' || !e.nextCalibrationDueAt || e.overdue;
                        const reason = e.status !== 'ACTIVE' ? e.status : !e.nextCalibrationDueAt ? 'UNCALIBRATED' : e.overdue ? 'OVERDUE' : '';
                        return (
                          <option key={e.id} value={e.assetTag} disabled={locked}>
                            {e.assetTag} - {e.name}{reason ? ` (${reason} — LOCKED)` : ''}
                          </option>
                        );
                      })}
                    </select>
                  </div>
                </div>

                <button
                  type="submit"
                  disabled={submitting}
                  className={`w-full py-3 rounded-xl font-black text-white transition-all active:scale-95 flex items-center justify-center gap-2 shadow-lg ${
                    form.approvedQty > 0 && form.rejectedQty > 0
                      ? 'bg-amber-500 hover:bg-amber-600 shadow-amber-200'
                      : form.rejectedQty === 0
                      ? 'bg-emerald-600 hover:bg-emerald-700 shadow-emerald-200'
                      : 'bg-red-600 hover:bg-red-700 shadow-red-200'
                  } disabled:opacity-60 disabled:cursor-not-allowed`}
                >
                {submitting ? (
                  <Loader2 size={16} className="animate-spin" />
                ) : form.approvedQty > 0 && form.rejectedQty > 0 ? (
                  <><CheckCircle2 size={16} /> Submit Partial Split ({form.approvedQty} / {form.rejectedQty})</>
                ) : form.rejectedQty === 0 ? (
                  <><CheckCircle2 size={16} /> Approve — Transfer OK Qty to Store</>
                ) : (
                  <><XCircle size={16} /> Reject — Block Material</>
                )}
                </button>

              <p className="text-[10px] text-slate-400 text-center font-medium">
                Approval: OK Qty transfers to store and stock updates. Rejection: material remains blocked.
                Partial: each portion moves accordingly, with an NCR raised for the rejected qty.
              </p>
              </form>
            )}
          </div>

          {/* Inspection History for the last selected/decided part */}
          {(

            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-5 border-b border-slate-100 flex items-center gap-2">
                <Clock size={16} className="text-slate-400" />
                <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                  Inspection History
                </h2>
                {/* Pick any part — history is visible even when the queue is empty */}
                <select
                  value={historyPart?.id ?? ''}
                  onChange={e => {
                    const part = allParts.find(p => p.id === Number(e.target.value));
                    if (part) loadHistory(part); else { setHistoryPart(null); setHistory([]); }
                  }}
                  className="ml-auto px-3 py-1.5 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold text-slate-700 max-w-[60%]"
                >
                  <option value="">Select a part…</option>
                  {allParts.map(p => (
                    <option key={p.id} value={p.id}>{p.name}{p.serialNumber ? ` (${p.serialNumber})` : ''}</option>
                  ))}
                </select>
              </div>

              {historyLoading ? (
                <div className="p-10 text-center">
                  <Loader2 className="animate-spin text-blue-400 mx-auto" size={20} />
                </div>
              ) : history.length === 0 ? (
                <div className="p-10 text-center text-slate-300 text-xs font-bold uppercase tracking-widest">
                  {historyPart ? "No previous inspections for this part" : "Select a part above to see its inspection history"}
                </div>
              ) : (
                <div className="divide-y divide-slate-50">
                  {history.map(report => (
                    <div key={report.id} className="p-4">
                      <div className="flex items-center justify-between mb-2">
                        <span className={`px-3 py-1 rounded-full text-[10px] font-black border flex items-center gap-1 ${
                          report.decision === 'APPROVED'
                            ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                            : report.decision === 'PARTIALLY_APPROVED'
                            ? 'bg-amber-50 text-amber-700 border-amber-200'
                            : 'bg-red-50 text-red-700 border-red-200'
                        }`}>
                          {report.decision === 'REJECTED'
                            ? <XCircle size={10} />
                            : <CheckCircle2 size={10} />}
                          {report.decision === 'PARTIALLY_APPROVED'
                            ? `✓ ${report.approvedQty ?? 0} / ✕ ${report.rejectedQty ?? 0}`
                            : report.decision}
                        </span>
                        <div className="flex items-center gap-2">
                          {report.publishedToInventory ? (
                            <span className="text-[10px] text-emerald-600 font-bold">✓ Synced to Inventory</span>
                          ) : (
                            <span className="text-[10px] text-amber-600 font-bold">⏳ Sync Pending</span>
                          )}
                          {(report.decision === 'APPROVED' || report.decision === 'PARTIALLY_APPROVED') && (report.approvedQty ?? 0) > 0 && (
                            <button onClick={() => handleGenerateCoc(report)}
                             className='text-[10px] font-bold text-indigo-600 hover:text-indigo-700'>
                              Generate / View CoC
                             </button>
                          )}
                        </div>
                      </div>
                      {report.criteria && (
                        <p className="text-[10px] text-slate-500 font-bold mb-1">Criteria: {report.criteria}</p>
                      )}
                      <p className="text-xs text-slate-600 font-medium italic">{report.remarks}</p>
                      <div className="flex items-center justify-between mt-2">
                        <span className="text-[10px] text-slate-400 font-bold">
                          {report.operatorName && `Op: ${personLabel(report.operatorName, report.operatorUsername)} [${report.operatorStampCode}] · `}
                          QA: {personLabel(report.inspectorName, report.inspectorUsername)}
                          {report.qaBadgeNumber && ` (${report.qaBadgeNumber})`}
                          {report.certificateNumber && ` · ${report.certificateNumber}`}
                        </span>
                        <span className="text-[10px] text-slate-400 font-bold">
                          {new Date(report.inspectedAt).toLocaleString()}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>
      </div>
      <ReceiptModal isOpen={!!printCoc} title="Certificate of Conformance"
        documentNumber={printCoc?.cocNumber || ''} plain onClose={() => setPrintCoc(null)}>
        {printCoc && <CertificateOfConformanceDocument coc={printCoc} />}
      </ReceiptModal>

      {/* AS9100 Dual Buy-Off Confirmation Modal */}
      {showQaSignOffModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
          <div className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center gap-2 text-emerald-700">
              <ShieldCheck size={20} />
              <h2 className="text-lg font-black text-slate-900">AS9100 Dual Buy-Off Stamp</h2>
            </div>
            <p className="text-xs text-slate-500">
              Operator Sign-Off: <b>{form.operatorName}</b> (<span className="font-mono">{form.operatorStampCode}</span>).
              <br />
              To release <b>{form.approvedQty}</b> unit(s) to APPROVED stock, the independent QA Inspector (you) must confirm with your badge number:
            </p>
            <div className="space-y-3">
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 block">QA Inspector (logged-in user)</label>
                <input
                  type="text"
                  readOnly
                  value={currentInspectorLabel}
                  className="w-full px-3 py-2.5 bg-slate-100 border border-slate-200 rounded-xl text-sm text-slate-600 cursor-not-allowed"
                />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 block">QA Stamp / Badge Number *</label>
                <input
                  type="text"
                  placeholder="QA-BADGE-88"
                  value={form.qaBadgeNumber || ''}
                  onChange={e => setForm({ ...form, qaBadgeNumber: e.target.value.toUpperCase() })}
                  className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono"
                />
              </div>
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setShowQaSignOffModal(false)}
                className="px-4 py-2 text-sm font-bold text-slate-500 hover:bg-slate-100 rounded-xl"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={executeSubmit}
                disabled={submitting}
                className="px-5 py-2 bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-black rounded-xl disabled:opacity-60"
              >
                Verify QA Stamp &amp; Approve
              </button>
            </div>
          </div>
        </div>
      )}

    </div>
  );
};

export default QAInspection;
