import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  AlertTriangle, CheckCircle2, Clock, GitBranch, Layers,
  Loader2, Plane, PlusCircle, ShieldAlert, Trash2, X
} from 'lucide-react';
import workOrderApi from '../api/workOrderAxios';
import {
  AdSbDirective, ApiResponse, ComponentNode, MelDeferral, MroAircraft
} from '../types/workOrder';

const dueStatusStyle: Record<string, string> = {
  OK: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  DUE_SOON: 'bg-amber-50 text-amber-700 border-amber-200',
  OVERDUE: 'bg-red-50 text-red-700 border-red-200',
};

const MroFleetPage: React.FC = () => {
  const [fleet, setFleet] = useState<MroAircraft[]>([]);
  const [selected, setSelected] = useState<MroAircraft | null>(null);
  const [tab, setTab] = useState<'checks' | 'components' | 'adsb' | 'mel'>('checks');
  const [loading, setLoading] = useState(true);

  const [components, setComponents] = useState<ComponentNode[]>([]);
  const [adSbs, setAdSbs] = useState<AdSbDirective[]>([]);
  const [mels, setMels] = useState<MelDeferral[]>([]);

  const [showRegister, setShowRegister] = useState(false);
  const [acForm, setAcForm] = useState({
    tailNumber: '', aircraftType: '', msn: '', operatorName: '',
    airframeHours: '', airframeCycles: '', aCheckIntervalHrs: '500', bCheckIntervalHrs: '1500',
    cCheckIntervalDays: '540', dCheckIntervalDays: '2190',
  });

  const [flightForm, setFlightForm] = useState({ flightHours: '', flightCycles: '' });
  const [compForm, setCompForm] = useState({
    parentComponentId: '', partNumber: '', partName: '', serialNumber: '', ataChapter: '', positionCode: '',
  });
  const [adSbForm, setAdSbForm] = useState({
    directiveType: 'AD', referenceNumber: '', title: '', ataChapter: '', complianceDueDate: '',
  });
  const [melForm, setMelForm] = useState({
    melReference: '', ataChapter: '', defectDescription: '', category: 'CAT_C', operationalLimitations: '',
  });

  const loadFleet = async (keepId?: number) => {
    setLoading(true);
    try {
      const res = await workOrderApi.get<ApiResponse<MroAircraft[]>>('/work-orders/mro/aircraft');
      const list = res.data.data || [];
      setFleet(list);
      const targetId = keepId ?? selected?.id;
      const pick = list.find(a => a.id === targetId) || list[0] || null;
      setSelected(pick);
      if (pick) loadSubRecords(pick.id);
    } catch {
      // handled by axios interceptor
    } finally {
      setLoading(false);
    }
  };

  const loadSubRecords = async (aircraftId: number) => {
    try {
      const [cRes, aRes, mRes] = await Promise.all([
        workOrderApi.get<ApiResponse<ComponentNode[]>>(`/work-orders/mro/aircraft/${aircraftId}/components`),
        workOrderApi.get<ApiResponse<AdSbDirective[]>>(`/work-orders/mro/aircraft/${aircraftId}/ad-sb`),
        workOrderApi.get<ApiResponse<MelDeferral[]>>(`/work-orders/mro/aircraft/${aircraftId}/mel`),
      ]);
      setComponents(cRes.data.data || []);
      setAdSbs(aRes.data.data || []);
      setMels(mRes.data.data || []);
    } catch {}
  };

  useEffect(() => { loadFleet(); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  const handleSelectAircraft = (a: MroAircraft) => {
    setSelected(a);
    loadSubRecords(a.id);
  };

  const handleRegisterAircraft = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const res = await workOrderApi.post<ApiResponse<MroAircraft>>('/work-orders/mro/aircraft', {
        tailNumber: acForm.tailNumber,
        aircraftType: acForm.aircraftType,
        msn: acForm.msn || undefined,
        operatorName: acForm.operatorName || undefined,
        airframeHours: acForm.airframeHours !== '' ? Number(acForm.airframeHours) : 0,
        airframeCycles: acForm.airframeCycles !== '' ? Number(acForm.airframeCycles) : 0,
        aCheckIntervalHrs: Number(acForm.aCheckIntervalHrs || 500),
        bCheckIntervalHrs: Number(acForm.bCheckIntervalHrs || 1500),
        cCheckIntervalDays: Number(acForm.cCheckIntervalDays || 540),
        dCheckIntervalDays: Number(acForm.dCheckIntervalDays || 2190),
      });
      toast.success(`Registered tail ${res.data.data.tailNumber}`);
      setShowRegister(false);
      setAcForm({ tailNumber: '', aircraftType: '', msn: '', operatorName: '', airframeHours: '', airframeCycles: '', aCheckIntervalHrs: '500', bCheckIntervalHrs: '1500', cCheckIntervalDays: '540', dCheckIntervalDays: '2190' });
      loadFleet(res.data.data.id);
    } catch {}
  };

  const handleLogFlight = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected || !flightForm.flightHours || !flightForm.flightCycles) return;
    try {
      await workOrderApi.post(`/work-orders/mro/aircraft/${selected.id}/flight-log`, {
        flightHours: Number(flightForm.flightHours),
        flightCycles: Number(flightForm.flightCycles),
      });
      toast.success('Flight hours & installed component times updated');
      setFlightForm({ flightHours: '', flightCycles: '' });
      loadFleet(selected.id);
    } catch {}
  };

  const handleCompleteCheck = async (checkType: string) => {
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/aircraft/${selected.id}/checks/${checkType}/complete`);
      toast.success(`${checkType.replace('_', ' ')} recorded & interval reset`);
      loadFleet(selected.id);
    } catch {}
  };

  const handleInstallComponent = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/aircraft/${selected.id}/components`, {
        parentComponentId: compForm.parentComponentId ? Number(compForm.parentComponentId) : undefined,
        partNumber: compForm.partNumber,
        partName: compForm.partName,
        serialNumber: compForm.serialNumber,
        ataChapter: compForm.ataChapter || undefined,
        positionCode: compForm.positionCode || undefined,
      });
      toast.success('Component installed');
      setCompForm({ parentComponentId: '', partNumber: '', partName: '', serialNumber: '', ataChapter: '', positionCode: '' });
      loadSubRecords(selected.id);
    } catch {}
  };

  const handleRemoveComponent = async (componentId: number) => {
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/components/${componentId}/remove`);
      toast.success('Component removed');
      loadSubRecords(selected.id);
    } catch {}
  };

  const handleAddAdSb = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/aircraft/${selected.id}/ad-sb`, {
        directiveType: adSbForm.directiveType,
        referenceNumber: adSbForm.referenceNumber,
        title: adSbForm.title,
        ataChapter: adSbForm.ataChapter || undefined,
        complianceDueDate: adSbForm.complianceDueDate || undefined,
      });
      toast.success('AD/SB directive added');
      setAdSbForm({ directiveType: 'AD', referenceNumber: '', title: '', ataChapter: '', complianceDueDate: '' });
      loadFleet(selected.id);
    } catch {}
  };

  const handleComplyAdSb = async (id: number, status: string) => {
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/ad-sb/${id}/comply`, { status });
      toast.success(`Directive marked ${status}`);
      loadFleet(selected.id);
    } catch {}
  };

  const handleAddMel = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/aircraft/${selected.id}/mel`, {
        melReference: melForm.melReference,
        ataChapter: melForm.ataChapter || undefined,
        defectDescription: melForm.defectDescription,
        category: melForm.category,
        operationalLimitations: melForm.operationalLimitations || undefined,
      });
      toast.success('MEL deferral logged');
      setMelForm({ melReference: '', ataChapter: '', defectDescription: '', category: 'CAT_C', operationalLimitations: '' });
      loadFleet(selected.id);
    } catch {}
  };

  const handleClearMel = async (id: number) => {
    if (!selected) return;
    try {
      await workOrderApi.post(`/work-orders/mro/mel/${id}/clear`);
      toast.success('MEL deferral cleared');
      loadFleet(selected.id);
    } catch {}
  };

  const flattenComponents = (nodes: ComponentNode[]): ComponentNode[] =>
    nodes.flatMap(n => [n, ...flattenComponents(n.children || [])]);

  const renderTreeNodes = (nodes: ComponentNode[], depth = 0): React.ReactNode =>
    nodes.map(n => (
      <React.Fragment key={n.id}>
        <div className="py-3 px-4 flex flex-wrap items-center justify-between gap-2 text-xs hover:bg-slate-50"
          style={{ paddingLeft: `${16 + depth * 24}px` }}>
          <div>
            <div className="font-black text-slate-900 flex items-center gap-2">
              {depth > 0 && <span className="text-slate-300">↳</span>}
              <span>{n.partName} ({n.partNumber})</span>
              <span className="font-mono text-[10px] px-2 py-0.5 rounded bg-indigo-50 text-indigo-700">S/N: {n.serialNumber}</span>
              <span className={`text-[10px] px-2 py-0.5 rounded-full font-black ${n.status === 'INSTALLED' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-500'}`}>
                {n.status}
              </span>
            </div>
            <div className="text-[11px] text-slate-500 mt-0.5">
              ATA: {n.ataChapter || '—'} · Pos: {n.positionCode || '—'} · TSN: {n.tsnHours}h / {n.csnCycles}c · TSO: {n.tsoHours}h
            </div>
          </div>
          {n.status === 'INSTALLED' && (
            <button onClick={() => handleRemoveComponent(n.id)}
              className="text-red-500 hover:text-red-700 flex items-center gap-1 text-[10px] font-black">
              <Trash2 size={12} /> Remove
            </button>
          )}
        </div>
        {n.children && n.children.length > 0 && renderTreeNodes(n.children, depth + 1)}
      </React.Fragment>
    ));

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-sky-600 rounded-2xl text-white"><Plane size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">MRO Fleet Registry & Airworthiness</h1>
            <p className="text-slate-500 text-sm font-medium">
              Aircraft hours/cycles, A/B/C/D Check due lists, installed component tree, AD/SB compliance & MEL/CDL deferrals.
            </p>
          </div>
        </div>
        <button onClick={() => setShowRegister(true)}
          className="flex items-center gap-2 px-4 py-2.5 bg-sky-600 text-white text-sm font-black rounded-xl hover:bg-sky-700 shadow-lg shadow-sky-200">
          <PlusCircle size={16} /> Register Aircraft
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* LEFT Fleet List */}
        <div className="lg:col-span-4 bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100">
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Fleet ({fleet.length})</h2>
          </div>
          {loading ? (
            <div className="p-12 text-center"><Loader2 className="animate-spin text-sky-500 mx-auto" size={26} /></div>
          ) : fleet.length === 0 ? (
            <div className="p-12 text-center text-xs font-bold text-slate-400 uppercase">No aircraft registered yet</div>
          ) : (
            <div className="divide-y divide-slate-50 max-h-[680px] overflow-y-auto">
              {fleet.map(a => (
                <button key={a.id} onClick={() => handleSelectAircraft(a)}
                  className={`w-full text-left p-4 hover:bg-slate-50 transition ${selected?.id === a.id ? 'bg-sky-50/70 border-l-4 border-sky-600' : ''}`}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="font-black text-slate-900 text-sm">{a.tailNumber} · {a.aircraftType}</div>
                      <div className="text-[11px] text-slate-500 font-semibold">
                        {a.operatorName || 'Operator N/A'} · MSN {a.msn || '—'}
                      </div>
                    </div>
                    <span className="text-[10px] font-black px-2 py-0.5 rounded-full bg-slate-100 text-slate-700">{a.status}</span>
                  </div>
                  <div className="mt-2 flex flex-wrap gap-2 text-[10px] font-bold text-slate-600">
                    <span>AF: {a.airframeHours}h / {a.airframeCycles}c</span>
                    {a.openAdSbCount > 0 && <span className="text-amber-700">· {a.openAdSbCount} AD/SB</span>}
                    {a.activeMelCount > 0 && <span className="text-red-600">· {a.activeMelCount} MEL</span>}
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        {/* RIGHT Aircraft Detail */}
        <div className="lg:col-span-8 bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {!selected ? (
            <div className="p-20 text-center text-xs font-bold text-slate-400 uppercase">Select or register an aircraft</div>
          ) : (
            <div>
              <div className="p-6 border-b border-slate-100 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <div className="text-xs font-black text-sky-600 uppercase">{selected.aircraftType} · MSN {selected.msn || '—'}</div>
                    <h2 className="text-2xl font-black text-slate-900">{selected.tailNumber}</h2>
                    <div className="text-xs text-slate-500 font-semibold mt-0.5">
                      Airframe: {selected.airframeHours}h/{selected.airframeCycles}c · Eng1: {selected.engine1Hours}h · Eng2: {selected.engine2Hours}h · APU: {selected.apuHours}h
                    </div>
                  </div>
                  <form onSubmit={handleLogFlight} className="flex items-center gap-2 bg-slate-50 p-2 rounded-2xl border border-slate-100">
                    <input type="number" step="0.1" min={0} required placeholder="+ Flight Hrs" value={flightForm.flightHours}
                      onChange={e => setFlightForm({ ...flightForm, flightHours: e.target.value })}
                      className="w-24 px-2.5 py-1.5 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input type="number" min={0} required placeholder="+ Cycles" value={flightForm.flightCycles}
                      onChange={e => setFlightForm({ ...flightForm, flightCycles: e.target.value })}
                      className="w-20 px-2.5 py-1.5 bg-white border border-slate-200 rounded-xl text-xs" />
                    <button type="submit" className="px-3 py-1.5 bg-slate-900 text-white text-xs font-black rounded-xl">Log Flight</button>
                  </form>
                </div>

                <div className="flex flex-wrap gap-1 bg-slate-100 p-1 rounded-xl w-fit">
                  {([
                    ['checks', 'A/B/C/D Checks'],
                    ['components', 'Component Tree'],
                    ['adsb', `AD / SB (${adSbs.length})`],
                    ['mel', `MEL / CDL (${mels.length})`],
                  ] as const).map(([key, label]) => (
                    <button key={key} onClick={() => setTab(key)}
                      className={`px-3 py-1.5 rounded-lg text-xs font-black transition ${
                        tab === key ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-500 hover:text-slate-700'
                      }`}>{label}</button>
                  ))}
                </div>
              </div>

              {/* TAB 1: Check Due Lists */}
              {tab === 'checks' && (
                <div className="p-6 grid grid-cols-1 sm:grid-cols-2 gap-4">
                  {selected.dueList.map(chk => (
                    <div key={chk.checkType} className={`p-4 rounded-2xl border ${dueStatusStyle[chk.status] || 'bg-slate-50'}`}>
                      <div className="flex items-center justify-between">
                        <span className="font-black text-sm">{chk.checkType.replace('_', ' ')}</span>
                        <span className="text-[10px] font-black uppercase px-2 py-0.5 rounded-full bg-white/70">{chk.status}</span>
                      </div>
                      <div className="text-xl font-black mt-2">
                        {Number(chk.remainingValue).toFixed(chk.basis === 'HOURS' ? 1 : 0)} {chk.basis === 'HOURS' ? 'hrs' : 'days'} remaining
                      </div>
                      <button onClick={() => handleCompleteCheck(chk.checkType)}
                        className="mt-3 px-3 py-1.5 bg-slate-900 text-white text-[11px] font-black rounded-xl hover:bg-slate-800 flex items-center gap-1">
                        <CheckCircle2 size={12} /> Record Check Completed
                      </button>
                    </div>
                  ))}
                </div>
              )}

              {/* TAB 2: Component Tree */}
              {tab === 'components' && (
                <div className="p-6 space-y-4">
                  <form onSubmit={handleInstallComponent} className="p-4 bg-slate-50 rounded-2xl border border-slate-100 grid grid-cols-2 sm:grid-cols-6 gap-2">
                    <select value={compForm.parentComponentId} onChange={e => setCompForm({ ...compForm, parentComponentId: e.target.value })}
                      className="px-2 py-2 bg-white border border-slate-200 rounded-xl text-xs">
                      <option value="">Top-Level Assembly</option>
                      {flattenComponents(components).filter(c => c.status === 'INSTALLED').map(c => (
                        <option key={c.id} value={c.id}>↳ Under {c.partName} ({c.serialNumber})</option>
                      ))}
                    </select>
                    <input required placeholder="Part #" value={compForm.partNumber} onChange={e => setCompForm({ ...compForm, partNumber: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input required placeholder="Component Name" value={compForm.partName} onChange={e => setCompForm({ ...compForm, partName: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input required placeholder="Serial #" value={compForm.serialNumber} onChange={e => setCompForm({ ...compForm, serialNumber: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input placeholder="ATA / Pos" value={compForm.ataChapter} onChange={e => setCompForm({ ...compForm, ataChapter: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <button type="submit" className="px-3 py-2 bg-sky-600 text-white text-xs font-black rounded-xl flex items-center justify-center gap-1">
                      <GitBranch size={13} /> Install
                    </button>
                  </form>
                  <div className="divide-y divide-slate-100 border border-slate-100 rounded-2xl overflow-hidden">
                    {components.length === 0 ? (
                      <div className="p-10 text-center text-xs font-bold text-slate-400 uppercase flex flex-col items-center gap-2">
                        <Layers size={24} className="opacity-30" /> No components installed yet
                      </div>
                    ) : renderTreeNodes(components)}
                  </div>
                </div>
              )}

              {/* TAB 3: AD / SB */}
              {tab === 'adsb' && (
                <div className="p-6 space-y-4">
                  <form onSubmit={handleAddAdSb} className="p-4 bg-slate-50 rounded-2xl border border-slate-100 grid grid-cols-2 sm:grid-cols-6 gap-2">
                    <select value={adSbForm.directiveType} onChange={e => setAdSbForm({ ...adSbForm, directiveType: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-bold">
                      <option value="AD">AD (Mandatory)</option>
                      <option value="SB">SB (Bulletin)</option>
                    </select>
                    <input required placeholder="Ref # (AD 2026-10)" value={adSbForm.referenceNumber} onChange={e => setAdSbForm({ ...adSbForm, referenceNumber: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input required placeholder="Directive Title" value={adSbForm.title} onChange={e => setAdSbForm({ ...adSbForm, title: e.target.value })}
                      className="sm:col-span-2 px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input type="date" value={adSbForm.complianceDueDate} onChange={e => setAdSbForm({ ...adSbForm, complianceDueDate: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <button type="submit" className="px-3 py-2 bg-sky-600 text-white text-xs font-black rounded-xl">+ Track</button>
                  </form>
                  <div className="divide-y divide-slate-100">
                    {adSbs.map(d => (
                      <div key={d.id} className="py-3 flex flex-wrap items-center justify-between gap-2 text-xs">
                        <div>
                          <div className="font-black text-slate-900">
                            <span className="px-2 py-0.5 rounded bg-slate-900 text-white text-[10px] mr-2">{d.directiveType}</span>
                            {d.referenceNumber} · {d.title}
                          </div>
                          <div className="text-[11px] text-slate-500 mt-0.5">
                            Due: {d.complianceDueDate || 'On-condition'} · Status: {d.status}
                            {d.compliedBy ? ` (by ${d.compliedBy})` : ''}
                          </div>
                        </div>
                        {d.status === 'OPEN' && (
                          <div className="flex gap-1.5">
                            <button onClick={() => handleComplyAdSb(d.id, 'COMPLIED')}
                              className="px-2.5 py-1 bg-emerald-600 text-white text-[10px] font-black rounded-lg">Mark Complied</button>
                            <button onClick={() => handleComplyAdSb(d.id, 'NOT_APPLICABLE')}
                              className="px-2.5 py-1 bg-slate-200 text-slate-700 text-[10px] font-black rounded-lg">N/A</button>
                          </div>
                        )}
                      </div>
                    ))}
                    {adSbs.length === 0 && <div className="py-8 text-center text-xs font-bold text-slate-400">No AD / SB tracked</div>}
                  </div>
                </div>
              )}

              {/* TAB 4: MEL / CDL */}
              {tab === 'mel' && (
                <div className="p-6 space-y-4">
                  <form onSubmit={handleAddMel} className="p-4 bg-slate-50 rounded-2xl border border-slate-100 grid grid-cols-2 sm:grid-cols-6 gap-2">
                    <input required placeholder="MEL 21-51-01" value={melForm.melReference} onChange={e => setMelForm({ ...melForm, melReference: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <select value={melForm.category} onChange={e => setMelForm({ ...melForm, category: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs font-bold">
                      <option value="CAT_A">CAT A (24h)</option>
                      <option value="CAT_B">CAT B (3 Days)</option>
                      <option value="CAT_C">CAT C (10 Days)</option>
                      <option value="CAT_D">CAT D (120 Days)</option>
                    </select>
                    <input required placeholder="Defect description" value={melForm.defectDescription} onChange={e => setMelForm({ ...melForm, defectDescription: e.target.value })}
                      className="sm:col-span-2 px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <input placeholder="Op limitations" value={melForm.operationalLimitations} onChange={e => setMelForm({ ...melForm, operationalLimitations: e.target.value })}
                      className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                    <button type="submit" className="px-3 py-2 bg-amber-600 text-white text-xs font-black rounded-xl flex items-center justify-center gap-1">
                      <ShieldAlert size={13} /> Defer
                    </button>
                  </form>
                  <div className="divide-y divide-slate-100">
                    {mels.map(m => (
                      <div key={m.id} className="py-3 flex flex-wrap items-center justify-between gap-2 text-xs">
                        <div>
                          <div className="font-black text-slate-900 flex items-center gap-2">
                            <span>{m.melReference} ({m.category})</span>
                            <span className={`text-[10px] px-2 py-0.5 rounded-full font-black ${
                              m.status === 'CLEARED' ? 'bg-emerald-50 text-emerald-700' : m.expired ? 'bg-red-100 text-red-700' : 'bg-amber-50 text-amber-700'
                            }`}>{m.status}</span>
                          </div>
                          <div className="text-[11px] text-slate-500 mt-0.5">
                            {m.defectDescription} · Expires: {new Date(m.expiryAt).toLocaleString()}
                          </div>
                        </div>
                        {m.status !== 'CLEARED' && (
                          <button onClick={() => handleClearMel(m.id)}
                            className="px-3 py-1 bg-emerald-600 text-white text-[10px] font-black rounded-lg flex items-center gap-1">
                            <Clock size={11} /> Clear Defect
                          </button>
                        )}
                      </div>
                    ))}
                    {mels.length === 0 && <div className="py-8 text-center text-xs font-bold text-slate-400">No MEL/CDL deferrals</div>}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Register Aircraft Modal */}
      {showRegister && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleRegisterAircraft} className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">Register Aircraft</h2>
              <button type="button" onClick={() => setShowRegister(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Tail Number *</label>
                <input required value={acForm.tailNumber} onChange={e => setAcForm({ ...acForm, tailNumber: e.target.value })}
                  placeholder="VT-ASQ" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Aircraft Type *</label>
                <input required value={acForm.aircraftType} onChange={e => setAcForm({ ...acForm, aircraftType: e.target.value })}
                  placeholder="B737-800 / A320NEO" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">MSN</label>
                <input value={acForm.msn} onChange={e => setAcForm({ ...acForm, msn: e.target.value })}
                  placeholder="41290" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Operator</label>
                <input value={acForm.operatorName} onChange={e => setAcForm({ ...acForm, operatorName: e.target.value })}
                  placeholder="AeroStream Airlines" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Airframe Hours</label>
                <input type="number" step="0.1" value={acForm.airframeHours} onChange={e => setAcForm({ ...acForm, airframeHours: e.target.value })}
                  placeholder="12500.0" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Airframe Cycles</label>
                <input type="number" value={acForm.airframeCycles} onChange={e => setAcForm({ ...acForm, airframeCycles: e.target.value })}
                  placeholder="6400" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setShowRegister(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-sky-600 text-white text-xs font-black rounded-xl flex items-center gap-1.5">
                <AlertTriangle size={14} className="hidden" /> Register Aircraft
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default MroFleetPage;
