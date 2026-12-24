import React, { useEffect, useState } from 'react';
import api from '../api/axios';
import { apiErrorMessage } from '../utils/apiError';
import toast from 'react-hot-toast';
import {
  ShieldCheck, PlusCircle, Calendar, ChevronRight, CheckCircle2, AlertTriangle, Loader2, X
} from 'lucide-react';
import { ApiResponse, AuditFinding, QualityAudit } from '../types/inventory';

const severityBadge = (sev: AuditFinding['severity']) => {
  if (sev === 'MAJOR_NC') return 'bg-red-50 text-red-700 border-red-200';
  if (sev === 'MINOR_NC') return 'bg-amber-50 text-amber-700 border-amber-200';
  return 'bg-sky-50 text-sky-700 border-sky-200';
};

const QualityAuditsPage = () => {
  const [audits, setAudits] = useState<QualityAudit[]>([]);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<QualityAudit | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  const [newAudit, setNewAudit] = useState({
    auditType: 'INTERNAL_AS9100',
    title: '',
    standardClauses: 'AS9100 §8.5.1, §7.1.5',
    departmentOrScope: '',
    leadAuditor: '',
    auditeeContact: '',
    plannedDate: '',
    summaryNotes: '',
  });
  const [creating, setCreating] = useState(false);

  const [findingForm, setFindingForm] = useState({
    clauseRef: '§8.5.1',
    severity: 'MINOR_NC',
    description: '',
    objectiveEvidence: '',
  });
  const [addingFinding, setAddingFinding] = useState(false);
  const [busyId, setBusyId] = useState<number | null>(null);

  const fetchAudits = async (): Promise<QualityAudit[]> => {
    setLoading(true);
    try {
      const res = await api.get<ApiResponse<QualityAudit[]>>('/inventory/audits');
      setAudits(res.data.data);
      return res.data.data;
    } catch {
      toast.error('Failed to fetch quality audits.');
      return [];
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchAudits(); }, []);

  const refreshSelected = async (id: number) => {
    const list = await fetchAudits();
    const match = list.find(a => a.id === id) || null;
    setSelected(match);
  };

  const handleCreateAudit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newAudit.title.trim() || !newAudit.leadAuditor.trim() || !newAudit.plannedDate) {
      toast.error('Title, lead auditor, and planned date are required.');
      return;
    }
    setCreating(true);
    try {
      const res = await toast.promise(
        api.post<ApiResponse<QualityAudit>>('/inventory/audits', {
          ...newAudit,
          plannedDate: `${newAudit.plannedDate}T09:00:00`,
        }),
        {
          loading: 'Scheduling audit...',
          success: 'Quality audit scheduled',
          error: (err) => apiErrorMessage(err, 'Failed to schedule audit'),
        }
      );
      setShowCreate(false);
      setNewAudit({
        auditType: 'INTERNAL_AS9100', title: '', standardClauses: 'AS9100 §8.5.1, §7.1.5',
        departmentOrScope: '', leadAuditor: '', auditeeContact: '', plannedDate: '', summaryNotes: '',
      });
      await refreshSelected(res.data.data.id);
    } catch {
    } finally {
      setCreating(false);
    }
  };

  const handleAdvanceStatus = async (status: string) => {
    if (!selected) return;
    try {
      await toast.promise(
        api.post(`/inventory/audits/${selected.id}/status`, { status }),
        {
          loading: `Moving audit to ${status}...`,
          success: `Audit moved to ${status}`,
          error: (err) => apiErrorMessage(err, 'Failed to update audit status'),
        }
      );
      await refreshSelected(selected.id);
    } catch {}
  };

  const handleAddFinding = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected || !findingForm.description.trim()) {
      toast.error('Finding description is required.');
      return;
    }
    setAddingFinding(true);
    try {
      await toast.promise(
        api.post(`/inventory/audits/${selected.id}/findings`, findingForm),
        {
          loading: 'Recording finding...',
          success: 'Audit finding added',
          error: (err) => apiErrorMessage(err, 'Failed to add finding'),
        }
      );
      setFindingForm({ clauseRef: '§8.5.1', severity: 'MINOR_NC', description: '', objectiveEvidence: '' });
      await refreshSelected(selected.id);
    } catch {
    } finally {
      setAddingFinding(false);
    }
  };

  const handleRaiseCapa = async (finding: AuditFinding) => {
    if (!selected) return;
    setBusyId(finding.id);
    try {
      await toast.promise(
        api.post(`/inventory/audits/findings/${finding.id}/raise-capa`, {
          ownerName: selected.auditeeContact || selected.leadAuditor,
        }),
        {
          loading: 'Creating CAPA...',
          success: (res) => `CAPA ${res.data.data.linkedCapaNumber} raised`,
          error: (err) => apiErrorMessage(err, 'Failed to raise CAPA'),
        }
      );
      await refreshSelected(selected.id);
    } catch {
    } finally {
      setBusyId(null);
    }
  };

  const handleVerifyCloseFinding = async (finding: AuditFinding) => {
    if (!selected) return;
    setBusyId(finding.id);
    try {
      await toast.promise(
        api.post(`/inventory/audits/findings/${finding.id}/verify-close`, {
          verificationNotes: 'Verified closed during audit follow-up',
        }),
        {
          loading: 'Verifying finding closure...',
          success: `${finding.findingNumber} verified & closed`,
          error: (err) => apiErrorMessage(err, 'Cannot close finding'),
        }
      );
      await refreshSelected(selected.id);
    } catch {
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-col md:flex-row justify-between items-start md:items-center gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-indigo-600 rounded-2xl text-white">
            <ShieldCheck size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Quality Audits — Internal, Customer &amp; AS9100</h1>
            <p className="text-slate-500 text-sm font-medium">
              Audit schedule, AS9100 clause findings, CAPA linkage &amp; verified closure.
            </p>
          </div>
        </div>
        <button type="button" onClick={() => setShowCreate(true)}
          className="px-4 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-black flex items-center gap-2 shadow-lg">
          <PlusCircle size={16} /> Schedule Audit
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center gap-2">
            <Calendar size={16} className="text-indigo-500" />
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Audit Schedule</h2>
          </div>
          {loading ? (
            <div className="p-16 text-center"><Loader2 className="animate-spin text-indigo-500 mx-auto" size={28} /></div>
          ) : audits.length === 0 ? (
            <div className="p-16 text-center text-slate-300 text-xs font-bold uppercase">No audits scheduled yet</div>
          ) : (
            <div className="divide-y divide-slate-50">
              {audits.map(a => (
                <button key={a.id} onClick={() => setSelected(a)}
                  className={`w-full text-left p-5 hover:bg-slate-50 transition-all ${
                    selected?.id === a.id ? 'bg-indigo-50 border-l-4 border-indigo-600' : ''
                  }`}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="font-black text-slate-900">{a.auditNumber} · {a.title}</div>
                      <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                        {a.auditType} · Lead: {a.leadAuditor} · Planned {new Date(a.plannedDate).toLocaleDateString()}
                      </div>
                    </div>
                    <ChevronRight size={16} className="text-slate-300" />
                  </div>
                  <div className="flex flex-wrap gap-1.5 mt-2">
                    <span className="text-[10px] font-black px-2.5 py-1 rounded-full border bg-indigo-50 text-indigo-700 border-indigo-200">{a.status}</span>
                    <span className="text-[10px] font-black px-2.5 py-1 rounded-full border bg-slate-100 text-slate-600 border-slate-200">
                      {a.findings.length} Findings
                    </span>
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center justify-between">
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm flex items-center gap-2">
              <AlertTriangle size={16} className="text-amber-500" /> Audit Details &amp; Findings
            </h2>
            {selected && selected.status !== 'CLOSED' && (
              <div className="flex gap-1.5">
                {selected.status === 'PLANNED' && (
                  <button onClick={() => handleAdvanceStatus('IN_PROGRESS')}
                    className="px-3 py-1 bg-amber-500 text-white rounded-lg text-[10px] font-black">Start Audit</button>
                )}
                {selected.status === 'IN_PROGRESS' && (
                  <button onClick={() => handleAdvanceStatus('COMPLETED')}
                    className="px-3 py-1 bg-indigo-600 text-white rounded-lg text-[10px] font-black">Complete Audit</button>
                )}
                {selected.status === 'COMPLETED' && (
                  <button onClick={() => handleAdvanceStatus('CLOSED')}
                    className="px-3 py-1 bg-emerald-600 text-white rounded-lg text-[10px] font-black">Close Audit</button>
                )}
              </div>
            )}
          </div>

          {!selected ? (
            <div className="p-16 text-center text-slate-300 text-xs font-bold uppercase">Select an audit to manage findings</div>
          ) : (
            <div className="p-5 space-y-4">
              <div className="p-4 bg-slate-50 rounded-2xl border border-slate-100 text-xs space-y-1">
                <div className="font-black text-slate-900 text-sm">{selected.auditNumber} — {selected.title}</div>
                <div className="text-slate-500">
                  Clauses: <b>{selected.standardClauses || '—'}</b> · Scope: <b>{selected.departmentOrScope || 'Plant-wide'}</b>
                </div>
              </div>

              {selected.status !== 'CLOSED' && (
                <form onSubmit={handleAddFinding} className="p-4 bg-slate-50 rounded-2xl border border-slate-200 space-y-2">
                  <div className="text-[10px] font-black uppercase text-slate-500">Record Finding</div>
                  <div className="grid grid-cols-2 gap-2">
                    <input placeholder="Clause (e.g. §8.5.1)" value={findingForm.clauseRef}
                      onChange={e => setFindingForm({ ...findingForm, clauseRef: e.target.value })}
                      className="px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                    <select value={findingForm.severity} onChange={e => setFindingForm({ ...findingForm, severity: e.target.value })}
                      className="px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-bold">
                      <option value="MAJOR_NC">MAJOR NC</option>
                      <option value="MINOR_NC">MINOR NC</option>
                      <option value="OFI">OFI (Opportunity for Improvement)</option>
                      <option value="OBSERVATION">OBSERVATION</option>
                    </select>
                  </div>
                  <textarea rows={2} placeholder="Finding description *" value={findingForm.description}
                    onChange={e => setFindingForm({ ...findingForm, description: e.target.value })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs resize-none" />
                  <div className="flex gap-2">
                    <input placeholder="Objective evidence" value={findingForm.objectiveEvidence}
                      onChange={e => setFindingForm({ ...findingForm, objectiveEvidence: e.target.value })}
                      className="flex-1 px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <button type="submit" disabled={addingFinding}
                      className="px-4 py-2 bg-slate-900 text-white rounded-xl text-xs font-black disabled:opacity-60">
                      {addingFinding ? '...' : 'Add Finding'}
                    </button>
                  </div>
                </form>
              )}

              <div className="divide-y divide-slate-100 border rounded-2xl">
                {selected.findings.length === 0 ? (
                  <div className="p-6 text-center text-xs text-slate-400 font-bold uppercase">No findings recorded yet</div>
                ) : selected.findings.map(f => (
                  <div key={f.id} className="p-3.5 text-xs space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-black text-slate-900">{f.findingNumber} · {f.clauseRef}</span>
                      <div className="flex items-center gap-1.5">
                        <span className={`px-2 py-0.5 rounded-full text-[9px] font-black border ${severityBadge(f.severity)}`}>{f.severity}</span>
                        <span className="px-2 py-0.5 rounded-full text-[9px] font-black bg-slate-100 text-slate-600">{f.status}</span>
                      </div>
                    </div>
                    <p className="text-slate-700">{f.description}</p>
                    {f.objectiveEvidence && <p className="text-[11px] text-slate-400 italic">Evidence: {f.objectiveEvidence}</p>}
                    <div className="flex items-center justify-between pt-1">
                      <span className="text-[10px] font-mono text-purple-700">
                        {f.linkedCapaNumber ? `Linked CAPA: ${f.linkedCapaNumber}` : 'No CAPA linked'}
                      </span>
                      <div className="flex gap-1.5">
                        {!f.linkedCapaId && f.status !== 'VERIFIED_CLOSED' && (
                          <button type="button" disabled={busyId === f.id} onClick={() => handleRaiseCapa(f)}
                            className="px-2.5 py-1 bg-purple-600 text-white rounded-lg text-[10px] font-black">
                            Raise CAPA
                          </button>
                        )}
                        {f.status !== 'VERIFIED_CLOSED' && (
                          <button type="button" disabled={busyId === f.id} onClick={() => handleVerifyCloseFinding(f)}
                            className="px-2.5 py-1 bg-emerald-600 text-white rounded-lg text-[10px] font-black flex items-center gap-1">
                            <CheckCircle2 size={10} /> Verify &amp; Close
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      {showCreate && (
        <div className="fixed inset-0 bg-slate-900/40 backdrop-blur-sm flex items-center justify-center p-4 z-50">
          <form onSubmit={handleCreateAudit} className="bg-white rounded-3xl p-6 max-w-lg w-full shadow-2xl space-y-3 border border-slate-100">
            <div className="flex justify-between items-center pb-2 border-b">
              <h3 className="font-black text-slate-900">Schedule Quality Audit</h3>
              <button type="button" onClick={() => setShowCreate(false)}><X size={18} className="text-slate-400" /></button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <select value={newAudit.auditType} onChange={e => setNewAudit({ ...newAudit, auditType: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                <option value="INTERNAL_AS9100">INTERNAL AS9100</option>
                <option value="CUSTOMER">CUSTOMER AUDIT</option>
                <option value="NADCAP">NADCAP AUDIT</option>
                <option value="SUPPLIER">SUPPLIER AUDIT</option>
              </select>
              <input type="date" required value={newAudit.plannedDate}
                onChange={e => setNewAudit({ ...newAudit, plannedDate: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <input required placeholder="Audit Title * (e.g. Q4 AS9100 Special Processes Audit)" value={newAudit.title}
              onChange={e => setNewAudit({ ...newAudit, title: e.target.value })}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            <div className="grid grid-cols-2 gap-3">
              <input required placeholder="Lead Auditor *" value={newAudit.leadAuditor}
                onChange={e => setNewAudit({ ...newAudit, leadAuditor: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input placeholder="Auditee Contact" value={newAudit.auditeeContact}
                onChange={e => setNewAudit({ ...newAudit, auditeeContact: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <input placeholder="Standard Clauses (e.g. AS9100 §8.5)" value={newAudit.standardClauses}
                onChange={e => setNewAudit({ ...newAudit, standardClauses: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input placeholder="Department / Scope" value={newAudit.departmentOrScope}
                onChange={e => setNewAudit({ ...newAudit, departmentOrScope: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <button type="submit" disabled={creating}
              className="w-full py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-black disabled:opacity-60">
              {creating ? 'Scheduling...' : 'Schedule Audit'}
            </button>
          </form>
        </div>
      )}
    </div>
  );
};

export default QualityAuditsPage;
