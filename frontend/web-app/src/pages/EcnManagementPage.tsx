import React, { useEffect, useState } from 'react';
import {
  FileDiff, PlusCircle, SearchCode, Send, CheckCircle2, XCircle, Rocket, RefreshCw, AlertTriangle, Ban,
} from 'lucide-react';
import api from '../api/axios';
import toast from 'react-hot-toast';
import { apiErrorMessage } from '../utils/apiError';
import { ApiResponse, Part, EngineeringChangeOrder, EcnChangeType } from '../types/inventory';

const statusBadge: Record<string, string> = {
  DRAFT: 'bg-slate-100 text-slate-700',
  IMPACT_ANALYZED: 'bg-sky-100 text-sky-700',
  PENDING_APPROVAL: 'bg-amber-100 text-amber-800',
  APPROVED: 'bg-emerald-100 text-emerald-700',
  IMPLEMENTED: 'bg-indigo-100 text-indigo-800',
  REJECTED: 'bg-rose-100 text-rose-700',
  CANCELLED: 'bg-slate-200 text-slate-600',
};

const EcnManagementPage: React.FC = () => {
  const [ecos, setEcos] = useState<EngineeringChangeOrder[]>([]);
  const [parts, setParts] = useState<Part[]>([]);
  const [selected, setSelected] = useState<EngineeringChangeOrder | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  const [partId, setPartId] = useState<number | ''>('');
  const [proposedRevision, setProposedRevision] = useState('B');
  const [proposedDrawingNumber, setProposedDrawingNumber] = useState('');
  const [proposedSpecification, setProposedSpecification] = useState('');
  const [changeType, setChangeType] = useState<EcnChangeType>('REVISION_UPGRADE');
  const [changeReason, setChangeReason] = useState('');
  const [customerMrbRequired, setCustomerMrbRequired] = useState(false);
  const [concessionRef, setConcessionRef] = useState('');       // create form
  const [mrbConcessionRef, setMrbConcessionRef] = useState(''); // MRB approval panel
  const [remarks, setRemarks] = useState('');

  // keepSelectedId: which ECO to keep open after reloading. Passed explicitly because this
  // function's own `selected` is the value from the render it was created in, which is stale
  // right after an action (it re-selected the previously open ECO after "Create").
  const fetchAll = async (keepSelectedId?: number | null) => {
    try {
      const [ecoRes, partRes] = await Promise.all([
        api.get<ApiResponse<EngineeringChangeOrder[]>>('/inventory/ecn'),
        api.get<ApiResponse<Part[]>>('/inventory'),
      ]);
      const list = ecoRes.data.data || [];
      setEcos(list);
      setParts(partRes.data.data || []);
      const keepId = keepSelectedId !== undefined ? keepSelectedId : selected?.id;
      if (keepId != null) {
        setSelected(list.find(x => x.id === keepId) || null);
      }
    } catch {
      toast.error('Failed to load ECN/ECO records.');
    }
  };

  useEffect(() => { fetchAll(); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!partId || !proposedRevision.trim() || !changeReason.trim()) return;
    try {
      const res = await toast.promise(
        api.post<ApiResponse<EngineeringChangeOrder>>('/inventory/ecn', {
          partId: Number(partId),
          proposedRevision,
          proposedDrawingNumber: proposedDrawingNumber || undefined,
          proposedSpecification: proposedSpecification || undefined,
          changeType,
          changeReason,
          customerMrbRequired,
          customerConcessionRef: concessionRef || undefined,
        }),
        { loading: 'Creating ECO...', success: 'ECO created', error: (err) => apiErrorMessage(err, 'Create failed') }
      );
      setShowCreate(false);
      setChangeReason('');
      setConcessionRef('');
      setCustomerMrbRequired(false);
      setSelected(res.data.data);
      fetchAll(res.data.data.id);
    } catch {}
  };

  const runAction = async (path: string, body?: object, label = 'Processing...') => {
    try {
      const res = await toast.promise(
        api.post<ApiResponse<EngineeringChangeOrder>>(`/inventory/ecn/${path}`, body || {}),
        { loading: label, success: 'Action completed', error: (err) => apiErrorMessage(err, 'Action failed') }
      );
      setSelected(res.data.data);
      setRemarks('');
      setMrbConcessionRef('');
      fetchAll(res.data.data.id);
    } catch {}
  };

  return (
    <div className="space-y-6">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-indigo-600 rounded-2xl text-white"><FileDiff size={22} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900">ECN / ECO Configuration Control</h1>
            <p className="text-sm text-slate-500">Impact analysis, Eng + QA + MRB approvals & controlled revision cut-over</p>
          </div>
        </div>
        <div className="flex gap-2">
          <button onClick={() => fetchAll()} className="p-2.5 rounded-xl border border-slate-200 hover:bg-slate-50"><RefreshCw size={18} /></button>
          <button onClick={() => setShowCreate(!showCreate)}
            className="px-4 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-sm font-bold flex items-center gap-2">
            <PlusCircle size={16} /> New ECO
          </button>
        </div>
      </div>

      {showCreate && (
        <form onSubmit={handleCreate} className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 space-y-4">
          <h2 className="font-black text-slate-800">Raise Engineering Change Order (ECO)</h2>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <select required value={partId} onChange={e => {
              const id = e.target.value ? Number(e.target.value) : '';
              setPartId(id);
              const p = parts.find(x => x.id === id);
              if (p) {
                setProposedDrawingNumber(p.drawingNumber || '');
                setProposedSpecification(p.specification || '');
              }
            }} className="px-3 py-2.5 bg-slate-50 border rounded-xl text-sm font-bold">
              <option value="">Select Part...</option>
              {parts.map(p => <option key={p.id} value={p.id}>{p.serialNumber} · {p.name} (Rev {p.revision || 'A'})</option>)}
            </select>
            <input required value={proposedRevision} onChange={e => setProposedRevision(e.target.value.toUpperCase())}
              placeholder="Proposed Revision (e.g. B)" className="px-3 py-2.5 bg-slate-50 border rounded-xl text-sm font-mono uppercase" />
            <select value={changeType} onChange={e => setChangeType(e.target.value as EcnChangeType)}
              className="px-3 py-2.5 bg-slate-50 border rounded-xl text-sm font-bold">
              <option value="REVISION_UPGRADE">REVISION_UPGRADE</option>
              <option value="BOM_CHANGE">BOM_CHANGE</option>
              <option value="ROUTING_CHANGE">ROUTING_CHANGE</option>
              <option value="SPEC_CHANGE">SPEC_CHANGE</option>
              <option value="ALTERNATE_CHANGE">ALTERNATE_CHANGE</option>
            </select>
            <input value={proposedDrawingNumber} onChange={e => setProposedDrawingNumber(e.target.value)}
              placeholder="New Drawing Number" className="px-3 py-2.5 bg-slate-50 border rounded-xl text-sm font-mono" />
            <input value={proposedSpecification} onChange={e => setProposedSpecification(e.target.value)}
              placeholder="New Specification" className="px-3 py-2.5 bg-slate-50 border rounded-xl text-sm" />
            <label className="flex items-center gap-2 text-xs font-bold text-slate-700 px-2">
              <input type="checkbox" checked={customerMrbRequired} onChange={e => setCustomerMrbRequired(e.target.checked)} />
              Customer / MRB Approval Required (Class I)
            </label>
          </div>
          <textarea required rows={2} value={changeReason} onChange={e => setChangeReason(e.target.value)}
            placeholder="Engineering justification / root cause for this change..."
            className="w-full px-3 py-2.5 bg-slate-50 border rounded-xl text-sm" />
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setShowCreate(false)} className="px-4 py-2 text-sm font-bold text-slate-500">Cancel</button>
            <button type="submit" className="px-5 py-2 bg-indigo-600 text-white rounded-xl text-sm font-bold">Create Draft ECO</button>
          </div>
        </form>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="bg-white rounded-3xl p-4 shadow-sm border border-slate-100 space-y-2 max-h-[650px] overflow-y-auto">
          {ecos.map(e => (
            <div key={e.id} onClick={() => setSelected(e)}
              className={`p-4 rounded-2xl border cursor-pointer transition ${selected?.id === e.id ? 'border-indigo-500 bg-indigo-50/40' : 'border-slate-100 hover:bg-slate-50'}`}>
              <div className="flex items-center justify-between">
                <span className="font-mono text-xs font-black text-indigo-700">{e.ecoNumber}</span>
                <span className={`px-2 py-0.5 rounded-full text-[10px] font-black ${statusBadge[e.status] || ''}`}>{e.status}</span>
              </div>
              <div className="text-sm font-bold text-slate-900 mt-1">{e.partSkuCode} · {e.partName}</div>
              <div className="text-xs text-slate-500 mt-0.5">Rev {e.currentRevision} → <strong>{e.proposedRevision}</strong> · {e.changeType}</div>
            </div>
          ))}
          {ecos.length === 0 && <p className="text-sm text-slate-400 p-6 text-center">No ECOs created yet.</p>}
        </div>

        <div className="lg:col-span-2 bg-white rounded-3xl p-6 shadow-sm border border-slate-100 space-y-5">
          {!selected ? (
            <p className="text-sm text-slate-400 text-center py-20">Select an ECO from the left to inspect impact & approvals.</p>
          ) : (
            <>
              <div className="flex flex-wrap items-start justify-between gap-3 border-b pb-4">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-mono font-black text-indigo-700">{selected.ecoNumber}</span>
                    <span className={`px-2.5 py-0.5 rounded-full text-[11px] font-black ${statusBadge[selected.status]}`}>{selected.status}</span>
                  </div>
                  <h2 className="text-xl font-black text-slate-900 mt-1">
                    {selected.partSkuCode} — Rev {selected.currentRevision} → {selected.proposedRevision}
                  </h2>
                  <p className="text-xs text-slate-500 mt-1">{selected.changeReason}</p>
                </div>
                <div className="flex flex-wrap gap-2">
                  {['DRAFT', 'IMPACT_ANALYZED', 'REJECTED'].includes(selected.status) && (
                    <button onClick={() => runAction(`${selected.id}/analyze-impact`, undefined, 'Analyzing impact...')}
                      className="px-3 py-2 bg-sky-600 text-white rounded-xl text-xs font-bold flex items-center gap-1.5">
                      <SearchCode size={14} /> Run Impact Analysis
                    </button>
                  )}
                  {(selected.status === 'IMPACT_ANALYZED' || selected.status === 'REJECTED') && (
                    <button onClick={() => runAction(`${selected.id}/submit`, undefined, 'Submitting...')}
                      className="px-3 py-2 bg-amber-600 text-white rounded-xl text-xs font-bold flex items-center gap-1.5">
                      <Send size={14} /> Submit for Approval
                    </button>
                  )}
                  {selected.status === 'APPROVED' && (
                    <button onClick={() => runAction(`${selected.id}/cutover`, undefined, 'Executing cut-over...')}
                      className="px-4 py-2 bg-emerald-600 text-white rounded-xl text-xs font-bold flex items-center gap-1.5">
                      <Rocket size={14} /> Controlled Cut-over + Trigger Delta FAI
                    </button>
                  )}
                  {selected.status !== 'IMPLEMENTED' && selected.status !== 'CANCELLED' && (
                    <button onClick={() => {
                      if (window.confirm(`Cancel ${selected.ecoNumber}? It will be closed and can't be implemented.`)) {
                        runAction(`${selected.id}/cancel`, { remarks }, 'Cancelling...');
                      }
                    }}
                      className="px-3 py-2 bg-slate-200 hover:bg-slate-300 text-slate-700 rounded-xl text-xs font-bold flex items-center gap-1.5">
                      <Ban size={14} /> Cancel ECO
                    </button>
                  )}
                </div>
              </div>

              {selected.impactSummary && (
                <div className="p-4 rounded-2xl bg-slate-50 border border-slate-200 space-y-2 text-xs">
                  <div className="font-black text-slate-700 uppercase">Cross-Service Impact Summary</div>
                  <div className="grid grid-cols-3 gap-2">
                    <div className="bg-white p-2.5 rounded-xl border">Approved Stock: <strong>{selected.impactSummary.approvedStockQty}</strong></div>
                    <div className="bg-white p-2.5 rounded-xl border">Pending QA: <strong>{selected.impactSummary.pendingQaStockQty}</strong></div>
                    <div className="bg-white p-2.5 rounded-xl border">Reserved: <strong>{selected.impactSummary.reservedStockQty}</strong></div>
                  </div>
                  <div><strong>Where-Used BOMs:</strong> {selected.impactSummary.whereUsedParentParts.join(', ') || 'None'}</div>
                  <div><strong>Active WIP Orders:</strong> {selected.impactSummary.activeProductionOrders.join(', ') || 'None'}</div>
                  <div><strong>Open POs:</strong> {selected.impactSummary.openPurchaseOrders.join(', ') || 'None'}</div>
                  <div><strong>Routing Templates:</strong> {selected.impactSummary.affectedRoutingTemplates.join(', ') || 'None'}</div>
                  {selected.impactSummary.warnings?.length > 0 && (
                    <div className="text-amber-700 flex items-center gap-1"><AlertTriangle size={13} /> {selected.impactSummary.warnings.join(' | ')}</div>
                  )}
                </div>
              )}

              <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
                <div className="p-3 rounded-2xl border bg-slate-50">
                  <div className="font-bold text-slate-500 uppercase">1. Engineering</div>
                  <div className="font-black mt-1">{selected.engApprovedBy || 'Pending'}</div>
                </div>
                <div className="p-3 rounded-2xl border bg-slate-50">
                  <div className="font-bold text-slate-500 uppercase">2. Quality (QA)</div>
                  <div className="font-black mt-1">{selected.qaApprovedBy || 'Pending'}</div>
                </div>
                <div className="p-3 rounded-2xl border bg-slate-50">
                  <div className="font-bold text-slate-500 uppercase">3. Customer / MRB</div>
                  <div className="font-black mt-1">
                    {!selected.customerMrbRequired ? 'Not Required' : (selected.mrbApprovedBy || 'Pending')}
                  </div>
                </div>
              </div>

              {selected.status === 'PENDING_APPROVAL' && (
                <div className="p-4 rounded-2xl border border-amber-200 bg-amber-50/50 space-y-3">
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
                    <input value={remarks} onChange={e => setRemarks(e.target.value)} placeholder="Approval / Rejection remarks"
                      className="px-3 py-2 bg-white border rounded-xl text-xs" />
                    {selected.customerMrbRequired && (
                      <input value={mrbConcessionRef} onChange={e => setMrbConcessionRef(e.target.value)}
                        placeholder={selected.customerConcessionRef ? `Concession Ref (current: ${selected.customerConcessionRef})` : 'Customer Concession Ref *'}
                        className="px-3 py-2 bg-white border rounded-xl text-xs" />
                    )}
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {!selected.engApprovedBy && (
                      <button onClick={() => runAction(`${selected.id}/approve-engineering`, { remarks })}
                        className="px-3 py-2 bg-indigo-600 text-white rounded-xl text-xs font-bold flex items-center gap-1">
                        <CheckCircle2 size={14} /> Approve Engineering
                      </button>
                    )}
                    {!selected.qaApprovedBy && (
                      <button onClick={() => runAction(`${selected.id}/approve-qa`, { remarks })}
                        className="px-3 py-2 bg-emerald-600 text-white rounded-xl text-xs font-bold flex items-center gap-1">
                        <CheckCircle2 size={14} /> Approve QA
                      </button>
                    )}
                    {selected.customerMrbRequired && !selected.mrbApprovedBy && (
                      <button onClick={() => runAction(`${selected.id}/approve-mrb`, { remarks, customerConcessionRef: mrbConcessionRef || undefined })}
                        className="px-3 py-2 bg-purple-600 text-white rounded-xl text-xs font-bold flex items-center gap-1">
                        <CheckCircle2 size={14} /> Approve Customer/MRB
                      </button>
                    )}
                    <button onClick={() => runAction(`${selected.id}/reject`, { remarks })}
                      className="px-3 py-2 bg-rose-600 text-white rounded-xl text-xs font-bold flex items-center gap-1">
                      <XCircle size={14} /> Reject
                    </button>
                  </div>
                </div>
              )}

              {selected.status === 'IMPLEMENTED' && (
                <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-200 text-xs text-emerald-900">
                  <strong>Cut-over Implemented</strong> by <strong>{selected.implementedBy}</strong>.
                  {selected.triggeredFaiNumber
                    ? <> Automatic Delta FAI opened: <span className="font-mono font-black">{selected.triggeredFaiNumber}</span></>
                    : <> No Delta FAI was opened automatically.</>}
                  {selected.cutoverNotes && (
                    <div className="mt-1.5 text-amber-800 flex items-start gap-1">
                      <AlertTriangle size={13} className="mt-0.5 shrink-0" /> {selected.cutoverNotes}
                    </div>
                  )}
                </div>
              )}

              {(selected.status === 'REJECTED' || selected.status === 'CANCELLED') && selected.rejectionReason && (
                <div className="p-4 rounded-2xl bg-rose-50 border border-rose-200 text-xs text-rose-900">
                  <strong>{selected.status === 'REJECTED' ? 'Rejected' : 'Cancelled'}:</strong> {selected.rejectionReason}
                </div>
              )}
            </>
          )}
        </div>
      </div>
    </div>
  );
};

export default EcnManagementPage;