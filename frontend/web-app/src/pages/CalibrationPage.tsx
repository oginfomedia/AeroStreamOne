import React, { useEffect, useState } from 'react';
import qaApi from '../api/qaAxios';
import toast from 'react-hot-toast';
import {
  Gauge, Clock, CheckCircle2, Loader2, ChevronRight, AlertTriangle, PlusCircle, History,
} from 'lucide-react';
import { ApiResponse } from '../types/inventory';
import { Equipment, CalibrationRecord, CalibrationRequest, OutOfToleranceImpact, GageRrStudy, GageRrRequest } from '../types/qa';
import { RegisterEquipmentModal } from '../components/RegisterEquipmentModal';
import { useAuth } from '../context/AuthContext';
import { personLabel } from '../utils/personLabel';

const CalibrationPage = () => {
  const { user } = useAuth();
  const currentCalibratorLabel = personLabel(user?.fullName, user?.username);
  const [equipment, setEquipment] = useState<Equipment[]>([]);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<Equipment | null>(null);
  const [history, setHistory] = useState<CalibrationRecord[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [impactReport, setImpactReport] = useState<OutOfToleranceImpact | null>(null);
  const [impactLoading, setImpactLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [showRegister, setShowRegister] = useState(false);
  const [dueOnly, setDueOnly] = useState(false);

  const [form, setForm] = useState<CalibrationRequest>({
    certificateNumber: '', result: 'PASS', remarks: '',
    iso17025LabAccreditation: '', referenceStandardId: '', measurementUncertainty: '',
  });
  const [gageRrStudies, setGageRrStudies] = useState<GageRrStudy[]>([]);
  const [gageRrForm, setGageRrForm] = useState<GageRrRequest>({
    partCharacteristic: '', toleranceWidth: 0.1, numOperators: 3, numParts: 10, numTrials: 2,
    repeatabilityEv: 0.005, reproducibilityAv: 0.003, partVariationPv: undefined, remarks: '',
  });
  const [submittingGageRr, setSubmittingGageRr] = useState(false);

  const fetchEquipment = async (): Promise<Equipment[]> => {
    setLoading(true);
    try {
      const res = dueOnly
        ? await qaApi.get<ApiResponse<Equipment[]>>('/qa/calibration/equipment/due', { params: { withinDays: 30 } })
        : await qaApi.get<ApiResponse<Equipment[]>>('/qa/calibration/equipment');
      setEquipment(res.data.data);
      return res.data.data;
    } catch {
      toast.error('Failed to fetch equipment.');
      return [];
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchEquipment(); }, [dueOnly]); // eslint-disable-line react-hooks/exhaustive-deps

  const handleSelect = async (eq: Equipment) => {
    setSelected(eq);
    setImpactReport(null);
    setForm({
      certificateNumber: '', result: 'PASS', remarks: '',
      iso17025LabAccreditation: '', referenceStandardId: '', measurementUncertainty: '',
    });
    setHistoryLoading(true);
    try {
      const [histRes, grrRes] = await Promise.all([
        qaApi.get<ApiResponse<CalibrationRecord[]>>(`/qa/calibration/equipment/${eq.id}/history`),
        qaApi.get<ApiResponse<GageRrStudy[]>>(`/qa/calibration/equipment/${eq.id}/gage-rr`),
      ]);
      setHistory(histRes.data.data);
      setGageRrStudies(grrRes.data.data);
    } catch {
      setHistory([]);
      setGageRrStudies([]);
    } finally {
      setHistoryLoading(false);
    }
  };

  const handleRecordGageRr = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    if (!gageRrForm.partCharacteristic.trim()) {
      toast.error('Characteristic name is required for Gage R&R.');
      return;
    }
    setSubmittingGageRr(true);
    try {
      await toast.promise(
        qaApi.post(`/qa/calibration/equipment/${selected.id}/gage-rr`, gageRrForm),
        {
          loading: 'Running Gage R&R calculation...',
          success: `Gage R&R study recorded for ${selected.assetTag}`,
          error: (err) => err.response?.data?.message || 'Failed to record Gage R&R.',
        }
      );
      const res = await qaApi.get<ApiResponse<GageRrStudy[]>>(`/qa/calibration/equipment/${selected.id}/gage-rr`);
      setGageRrStudies(res.data.data);
    } catch {
    } finally {
      setSubmittingGageRr(false);
    }
  };

  const fetchImpactReport = async () => {
    if (!selected) return;
    setImpactLoading(true);
    try {
      const res = await qaApi.get<ApiResponse<OutOfToleranceImpact>>(`/qa/calibration/equipment/${selected.id}/impact-report`);
      setImpactReport(res.data.data);
    } catch (err: any) {
      setImpactReport(null);
      toast.error(err?.response?.data?.message || 'Failed to run impact trace.');
    } finally {
      setImpactLoading(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    if (!form.remarks.trim()) { toast.error('Remarks are mandatory for aerospace traceability.'); return; }

    setSubmitting(true);
    try {
      await toast.promise(
        qaApi.post(`/qa/calibration/equipment/${selected.id}/calibrate`, form),
        {
          loading: 'Recording calibration...',
          success: `Calibration recorded for ${selected.assetTag}.`,
          error: (err) => err.response?.data?.message || 'Failed to record calibration.',
        }
      );
      const updated = await fetchEquipment();
      const refreshed = updated.find(e => e.id === selected.id);
      if (refreshed) await handleSelect(refreshed);
    } catch {
      // toast.promise handles display
    } finally {
      setSubmitting(false);
    }
  };

  const dueLabel = (eq: Equipment) => {
    if (!eq.nextCalibrationDueAt) return { text: 'Never Calibrated', style: 'bg-slate-100 text-slate-500 border-slate-200' };
    if (eq.overdue) return { text: `OVERDUE — ${new Date(eq.nextCalibrationDueAt).toLocaleDateString()}`, style: 'bg-red-50 text-red-700 border-red-200' };
    return { text: `Due ${new Date(eq.nextCalibrationDueAt).toLocaleDateString()}`, style: 'bg-amber-50 text-amber-700 border-amber-200' };
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-blue-600 rounded-2xl text-white">
            <Gauge size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Gauge & Tool Calibration</h1>
            <p className="text-slate-500 text-sm font-medium">
              Equipment register with calibration due dates and history.
            </p>
          </div>
        </div>
        <button onClick={() => setShowRegister(true)}
          className="flex items-center gap-2 px-4 py-2.5 bg-blue-600 text-white text-sm font-black rounded-xl hover:bg-blue-700 transition shadow-lg shadow-blue-200">
          <PlusCircle size={16} /> Register Equipment
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* LEFT — Equipment list */}
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100 flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Clock size={16} className="text-amber-500" />
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Equipment Register</h2>
            </div>
            <button onClick={() => setDueOnly(!dueOnly)}
              className={`text-[10px] font-black px-3 py-1 rounded-full transition ${dueOnly ? 'bg-amber-500 text-white' : 'bg-slate-100 text-slate-500'}`}>
              {dueOnly ? 'DUE/OVERDUE ONLY' : 'SHOW ALL'}
            </button>
          </div>

          {loading ? (
            <div className="p-16 text-center"><Loader2 className="animate-spin text-blue-500 mx-auto" size={28} /></div>
          ) : equipment.length === 0 ? (
            <div className="p-16 text-center text-slate-300">
              <CheckCircle2 size={48} className="mx-auto mb-3 opacity-30" />
              <p className="font-bold uppercase tracking-widest text-xs">
                {dueOnly ? 'Nothing due for calibration' : 'No equipment registered yet'}
              </p>
            </div>
          ) : (
            <div className="divide-y divide-slate-50">
              {equipment.map(eq => {
                const badge = dueLabel(eq);
                return (
                  <button key={eq.id} onClick={() => handleSelect(eq)}
                    className={`w-full text-left p-5 hover:bg-slate-50 transition-all group ${
                      selected?.id === eq.id ? 'bg-blue-50 border-l-4 border-blue-600' : ''
                    }`}>
                    <div className="flex justify-between items-start">
                      <div>
                        <div className="font-black text-slate-900 group-hover:text-blue-600 transition-colors">{eq.name}</div>
                        <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                          {eq.assetTag} · {eq.equipmentType}{eq.location ? ` · ${eq.location}` : ''}
                        </div>
                      </div>
                      <ChevronRight size={16} className="text-slate-300 group-hover:text-blue-500 transition-colors" />
                    </div>
                    <span className={`inline-block mt-2 text-[10px] font-black px-2.5 py-1 rounded-full border ${badge.style}`}>
                      {eq.overdue && <AlertTriangle size={10} className="inline mr-1 -mt-0.5" />}
                      {badge.text}
                    </span>
                    {eq.status !== 'ACTIVE' && (
                      <span className="inline-block mt-2 ml-1.5 text-[10px] font-black px-2.5 py-1 rounded-full border bg-red-600 text-white border-red-600">
                        {eq.status.replace(/_/g, ' ')}
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
          )}
        </div>

        {/* RIGHT — Record calibration + history */}
        <div className="space-y-6">
          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-5 border-b border-slate-100 flex items-center gap-2">
              <Gauge size={16} className="text-blue-500" />
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Record Calibration</h2>
            </div>

            {!selected ? (
              <div className="p-16 text-center text-slate-300">
                <Gauge size={48} className="mx-auto mb-3 opacity-20" />
                <p className="font-bold uppercase tracking-widest text-xs">Select equipment to record a calibration</p>
              </div>
            ) : (
              <form onSubmit={handleSubmit} className="p-5 space-y-4">
                <div className="p-4 bg-slate-50 rounded-2xl border border-slate-100 flex items-center justify-between">
                  <div>
                    <div className="font-black text-slate-900">{selected.name}</div>
                    <div className="text-xs text-slate-500 font-medium mt-0.5">
                      {selected.assetTag} · every {selected.calibrationFrequencyDays} days
                    </div>
                  </div>
                  {selected.status !== 'ACTIVE' && (
                    <span className="text-[10px] font-black px-2.5 py-1 rounded-full bg-red-600 text-white">
                      {selected.status.replace(/_/g, ' ')}
                    </span>
                  )}
                </div>

                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-2 block tracking-wider">Result *</label>
                  <div className="grid grid-cols-3 gap-2">
                    {['PASS', 'FAIL', 'ADJUSTED'].map(r => (
                      <button key={r} type="button" onClick={() => setForm({ ...form, result: r })}
                        className={`py-2.5 rounded-xl font-black text-xs border-2 transition-all ${
                          form.result === r ? 'bg-slate-900 text-white border-slate-900' : 'bg-white text-slate-500 border-slate-200 hover:border-slate-400'
                        }`}>
                        {r}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Performed By (you)</label>
                    <input value={currentCalibratorLabel} readOnly
                      className="w-full px-4 py-2.5 bg-slate-100 border border-slate-200 rounded-xl text-sm text-slate-600 cursor-not-allowed" />
                  </div>
                  <div>
                    <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Certificate No.</label>
                    <input value={form.certificateNumber} onChange={e => setForm({ ...form, certificateNumber: e.target.value })}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                  </div>
                </div>

                <div className="p-3 bg-indigo-50/50 border border-indigo-100 rounded-2xl space-y-2.5">
                  <div className="text-[10px] font-black text-indigo-700 uppercase tracking-wider">
                    ISO 17025 Traceability & As-Found / As-Left Readings
                  </div>
                  <div className="grid grid-cols-3 gap-2">
                    <input placeholder="Lab Accred. (e.g. NABL CC-2104)" value={form.iso17025LabAccreditation || ''}
                      onChange={e => setForm({ ...form, iso17025LabAccreditation: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input placeholder="Ref Standard ID (NIST-...)" value={form.referenceStandardId || ''}
                      onChange={e => setForm({ ...form, referenceStandardId: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                    <input placeholder="Uncertainty (±0.002mm k=2)" value={form.measurementUncertainty || ''}
                      onChange={e => setForm({ ...form, measurementUncertainty: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                  </div>
                  <div className="grid grid-cols-4 gap-2">
                    <input type="number" step="0.0001" placeholder="Nominal"
                      value={form.nominalReference ?? ''}
                      onChange={e => setForm({ ...form, nominalReference: e.target.value !== '' ? Number(e.target.value) : undefined })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                    <input type="number" step="0.0001" placeholder="Tol ±"
                      value={form.toleranceLimit ?? ''}
                      onChange={e => setForm({ ...form, toleranceLimit: e.target.value !== '' ? Number(e.target.value) : undefined })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                    <input type="number" step="0.0001" placeholder="As-Found"
                      value={form.asFoundReading ?? ''}
                      onChange={e => setForm({ ...form, asFoundReading: e.target.value !== '' ? Number(e.target.value) : undefined })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                    <input type="number" step="0.0001" placeholder="As-Left"
                      value={form.asLeftReading ?? ''}
                      onChange={e => setForm({ ...form, asLeftReading: e.target.value !== '' ? Number(e.target.value) : undefined })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                  </div>
                </div>

                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">
                    Remarks * <span className="text-slate-400 font-normal normal-case">(required for traceability)</span>
                  </label>
                  <textarea required rows={2} value={form.remarks} onChange={e => setForm({ ...form, remarks: e.target.value })}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm resize-none" />
                </div>

                <button type="submit" disabled={submitting}
                  className="w-full py-3 rounded-xl font-black text-white bg-blue-600 hover:bg-blue-700 transition-all active:scale-95 flex items-center justify-center gap-2 shadow-lg disabled:opacity-60">
                  {submitting ? <Loader2 size={16} className="animate-spin" /> : <CheckCircle2 size={16} />}
                  Record Calibration
                </button>
              </form>
            )}
          </div>

          {selected && (
            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-5 border-b border-slate-100 flex items-center gap-2">
                <History size={16} className="text-slate-400" />
                <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                  Calibration History — {selected.assetTag}
                </h2>
              </div>
              {historyLoading ? (
                <div className="p-10 text-center"><Loader2 className="animate-spin text-blue-400 mx-auto" size={20} /></div>
              ) : history.length === 0 ? (
                <div className="p-10 text-center text-slate-300 text-xs font-bold uppercase tracking-widest">
                  No calibration events recorded yet
                </div>
              ) : (
                <div className="divide-y divide-slate-50">
                  {history.map(r => (
                    <div key={r.id} className="p-4">
                      <div className="flex items-center justify-between mb-1">
                        <span className={`px-3 py-1 rounded-full text-[10px] font-black border ${
                          r.result === 'PASS' ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                          : r.result === 'FAIL' ? 'bg-red-50 text-red-700 border-red-200'
                          : 'bg-amber-50 text-amber-700 border-amber-200'
                        }`}>{r.result}</span>
                        <span className="text-[10px] text-slate-400 font-bold">{new Date(r.calibratedAt).toLocaleString()}</span>
                      </div>
                      <p className="text-xs text-slate-600 font-medium italic">{r.remarks}</p>
                      {(r.asFoundReading != null || r.iso17025LabAccreditation || r.referenceStandardId) && (
                        <div className="mt-1.5 flex flex-wrap gap-1.5 text-[10px] font-mono">
                          {r.asFoundReading != null && (
                            <span className={`px-2 py-0.5 rounded border ${r.asFoundInTolerance === false ? 'bg-red-50 text-red-700 border-red-200' : 'bg-slate-50 text-slate-700 border-slate-200'}`}>
                              As-Found: {r.asFoundReading}{r.asLeftReading != null ? ` → As-Left: ${r.asLeftReading}` : ''}
                              {r.asFoundInTolerance != null ? ` (${r.asFoundInTolerance ? 'IN TOL' : 'OOT'})` : ''}
                            </span>
                          )}
                          {r.iso17025LabAccreditation && <span className="px-2 py-0.5 rounded bg-indigo-50 text-indigo-700">{r.iso17025LabAccreditation}</span>}
                          {r.referenceStandardId && <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-600">Std: {r.referenceStandardId}</span>}
                          {r.measurementUncertainty && <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-600">U: {r.measurementUncertainty}</span>}
                        </div>
                      )}
                      <div className="flex items-center justify-between mt-2">
                        <span className="text-[10px] text-slate-400 font-bold">
                          {personLabel(r.performedBy, r.performedByUsername)}{r.certificateNumber && ` · ${r.certificateNumber}`}
                        </span>
                        <span className="text-[10px] text-slate-400 font-bold">Next due {new Date(r.nextDueAt).toLocaleDateString()}</span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {selected && (
            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-5 border-b border-slate-100 flex items-center gap-2">
                <Gauge size={16} className="text-violet-500" />
                <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                  Gage R&amp;R (MSA) Studies — {selected.assetTag}
                </h2>
              </div>
              <form onSubmit={handleRecordGageRr} className="p-5 border-b border-slate-100 space-y-2.5">
                <div className="grid grid-cols-2 gap-2">
                  <input placeholder="Characteristic * (e.g. Bore OD)" value={gageRrForm.partCharacteristic}
                    onChange={e => setGageRrForm({ ...gageRrForm, partCharacteristic: e.target.value })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                  <input type="number" step="0.0001" placeholder="Tolerance Width *" value={gageRrForm.toleranceWidth}
                    onChange={e => setGageRrForm({ ...gageRrForm, toleranceWidth: Number(e.target.value) })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
                <div className="grid grid-cols-3 gap-2">
                  <input type="number" step="0.0001" placeholder="Repeatability EV *" value={gageRrForm.repeatabilityEv}
                    onChange={e => setGageRrForm({ ...gageRrForm, repeatabilityEv: Number(e.target.value) })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-mono" />
                  <input type="number" step="0.0001" placeholder="Reproducibility AV *" value={gageRrForm.reproducibilityAv}
                    onChange={e => setGageRrForm({ ...gageRrForm, reproducibilityAv: Number(e.target.value) })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-mono" />
                  <input type="number" step="0.0001" placeholder="Part Var PV (opt)" value={gageRrForm.partVariationPv ?? ''}
                    onChange={e => setGageRrForm({ ...gageRrForm, partVariationPv: e.target.value !== '' ? Number(e.target.value) : undefined })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
                <div className="flex gap-2">
                  <input placeholder="Study remarks" value={gageRrForm.remarks || ''}
                    onChange={e => setGageRrForm({ ...gageRrForm, remarks: e.target.value })}
                    className="flex-1 px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                  <button type="submit" disabled={submittingGageRr}
                    className="px-4 py-2 bg-violet-600 hover:bg-violet-700 text-white text-xs font-black rounded-xl disabled:opacity-60">
                    {submittingGageRr ? '...' : 'Run %GRR'}
                  </button>
                </div>
              </form>
              <div className="divide-y divide-slate-50">
                {gageRrStudies.length === 0 ? (
                  <div className="p-6 text-center text-xs font-bold text-slate-300 uppercase">No Gage R&amp;R studies recorded yet</div>
                ) : gageRrStudies.map(s => (
                  <div key={s.id} className="p-4 text-xs flex items-center justify-between">
                    <div>
                      <div className="font-bold text-slate-900">{s.partCharacteristic} · %GRR = {s.grrPercentTolerance}%</div>
                      <div className="text-[10px] font-mono text-slate-500">
                        EV={s.repeatabilityEv} · AV={s.reproducibilityAv} · GRR={s.grrCombined}{s.ndc != null ? ` · ndc=${s.ndc}` : ''}
                      </div>
                    </div>
                    <span className={`px-2.5 py-1 rounded-full text-[10px] font-black border ${
                      s.status === 'ACCEPTABLE' ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                      : s.status === 'MARGINAL' ? 'bg-amber-50 text-amber-700 border-amber-200'
                      : 'bg-red-50 text-red-700 border-red-200'
                    }`}>{s.status}</span>
                  </div>
                ))}
              </div>
            </div>
          )}

          {selected && (selected.status === 'OUT_OF_SERVICE' || history.some(h => h.result === 'FAIL')) && (
            <div className="bg-white rounded-3xl shadow-sm border border-red-200 overflow-hidden">
              <div className="p-5 border-b border-red-100 bg-red-50/60 flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <AlertTriangle size={16} className="text-red-600" />
                  <h2 className="font-black text-red-900 uppercase tracking-wider text-sm">
                    Out-of-Tolerance Impact Trace
                  </h2>
                </div>
                <button type="button" onClick={fetchImpactReport} disabled={impactLoading}
                  className="px-3 py-1.5 bg-red-600 hover:bg-red-700 text-white text-[10px] font-black rounded-xl disabled:opacity-60">
                  {impactLoading ? 'Tracing...' : 'Run Impact Trace'}
                </button>
              </div>
              {impactReport && (
                <div className="p-5 space-y-4 text-xs">
                  <p className="text-slate-600">
                    Failed on <b>{new Date(impactReport.failedCalibratedAt).toLocaleString()}</b> · Window since last passing calibration:{' '}
                    <b>{impactReport.windowStart ? new Date(impactReport.windowStart).toLocaleString() : 'All prior history'}</b>
                  </p>
                  <div>
                    <p className="font-black text-slate-700 uppercase text-[10px] mb-1">
                      Impacted QA Inspections ({impactReport.impactedInspections.length})
                    </p>
                    {impactReport.impactedInspections.length === 0 ? (
                      <p className="text-slate-400">None</p>
                    ) : (
                      <div className="divide-y divide-slate-100 border rounded-xl">
                        {impactReport.impactedInspections.map(ir => (
                          <div key={ir.id} className="p-2.5 flex justify-between">
                            <span>Part #{ir.partId} · Batch <b className="font-mono">{ir.batchNumber}</b> ({ir.decision})</span>
                            <span className="text-slate-400">{personLabel(ir.inspectorName, ir.inspectorUsername)} · {new Date(ir.inspectedAt).toLocaleDateString()}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                  <div>
                    <p className="font-black text-slate-700 uppercase text-[10px] mb-1">
                      Impacted FAIs ({impactReport.impactedFais.length})
                    </p>
                    {impactReport.impactedFais.length === 0 ? (
                      <p className="text-slate-400">None</p>
                    ) : (
                      <div className="divide-y divide-slate-100 border rounded-xl">
                        {impactReport.impactedFais.map(f => (
                          <div key={f.id} className="p-2.5 flex justify-between">
                            <span><b className="font-mono">{f.faiNumber}</b> · {f.partName || `Part #${f.partId}`} ({f.overallResult})</span>
                            <span className="text-slate-400">{personLabel(f.inspectorName, f.inspectorUsername)} · {f.performedAt ? new Date(f.performedAt).toLocaleDateString() : ''}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      <RegisterEquipmentModal isOpen={showRegister} onClose={() => setShowRegister(false)}
        onSuccess={() => { setShowRegister(false); fetchEquipment(); }} />
    </div>
  );
};

export default CalibrationPage;
