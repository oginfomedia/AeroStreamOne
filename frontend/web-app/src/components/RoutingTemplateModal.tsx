import React, { useEffect, useState } from 'react';
import { X, Plus, Trash2, Loader2 } from 'lucide-react';
import toast from 'react-hot-toast';
import api from '../api/axios';
import productionApi from '../api/productionAxios';
import productionResourceApi from '../api/productionResourceAxios';
import { ApiResponse, RoutingOperation, RoutingTemplate, RoutingTemplateRequest, SpecialProcessType } from '../types/production';
import { Part, ControlledDocument } from '../types/inventory';
import { apiErrorMessage } from '../utils/apiError';
import { Machine, Employee, Skill, Tooling } from '../types/productionResource';

interface Props {
  isOpen: boolean;
  onClose: () => void;
  onSuccess: () => void;
  template: RoutingTemplate | null; // null = create
  readOnly?: boolean; // viewing a past (superseded) revision — inspect only, no save
}

const emptyOperation = (sequenceNumber: number): RoutingOperation => ({
  sequenceNumber, operationName: '', operationType: 'PRODUCTION', operationCode: '',
  expectedDurationMinutes: undefined, workstation: '', instructions: '', parameters: [],
});

export const RoutingTemplateModal: React.FC<Props> = ({ isOpen, onClose, onSuccess, template, readOnly = false }) => {
  const [partNumber, setPartNumber] = useState('');
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [isActive, setIsActive] = useState(true);
  const [operations, setOperations] = useState<RoutingOperation[]>([emptyOperation(1)]);
  const [saving, setSaving] = useState(false);
  const [parts, setParts] = useState<Part[]>([]);
  const [machines, setMachines] = useState<Machine[]>([]);
  const [employees, setEmployees] = useState<Employee[]>([]);
  const [skills, setSkills] = useState<Skill[]>([]);
  const [toolingList, setToolingList] = useState<Tooling[]>([]);
  // Transient, per-row "narrow the employee list by this skill" filter — never sent
  // to the backend, only the finally-chosen preferredEmployeeId/Name are.
  const [skillFilterByRow, setSkillFilterByRow] = useState<Record<number, string>>({});
  // RELEASED controlled documents of the routed part, for linking to operations.
  const [releasedDocs, setReleasedDocs] = useState<ControlledDocument[]>([]);

  useEffect(() => {
    if (isOpen) {
      api.get('/inventory').then(res => setParts(res.data.data)).catch(() => {});
      productionResourceApi.get<ApiResponse<Machine[]>>('/resources/machines')
        .then(res => setMachines(res.data.data.filter(m => m.status === 'ACTIVE'))).catch(() => {});
      productionResourceApi.get<ApiResponse<Employee[]>>('/resources/employees')
        .then(res => setEmployees(res.data.data)).catch(() => {});
      productionResourceApi.get<ApiResponse<Skill[]>>('/resources/skills')
        .then(res => setSkills(res.data.data)).catch(() => {});
      productionResourceApi.get<ApiResponse<Tooling[]>>('/resources/tooling')
        .then(res => setToolingList(res.data.data.filter(t => t.status === 'ACTIVE'))).catch(() => {});
      setSkillFilterByRow({});
      if (template) {
        setPartNumber(template.partNumber);
        setName(template.name);
        setDescription(template.description || '');
        setIsActive(template.isActive);
        setOperations(template.operations.length ? template.operations : [emptyOperation(1)]);
      } else {
        setPartNumber(''); setName(''); setDescription(''); setIsActive(true);
        setOperations([emptyOperation(1)]);
      }
    }
  }, [isOpen, template]);

  useEffect(() => {
    const part = parts.find(p => p.serialNumber === partNumber);
    if (!isOpen || !part) { setReleasedDocs([]); return; }
    api.get<ApiResponse<ControlledDocument[]>>(`/inventory/documents/part/${part.id}`)
      .then(res => setReleasedDocs((res.data.data || []).filter(d => d.status === 'RELEASED')))
      .catch(() => setReleasedDocs([]));
  }, [isOpen, partNumber, parts]);

  // Picking a part fills in Name/Description for you — remembering exact part numbers
  // by hand is error-prone, and the routing template is naturally "about" that part.
  const handlePartSelect = (skuCode: string) => {
    setPartNumber(skuCode);
    const part = parts.find(p => p.serialNumber === skuCode);
    if (part) {
      setName(part.name);
      setDescription(part.description || '');
    }
  };

  if (!isOpen) return null;

  const updateOp = (idx: number, patch: Partial<RoutingOperation>) => {
    setOperations(prev => prev.map((op, i) => i === idx ? { ...op, ...patch } : op));
  };

  const addOp = () => setOperations(prev => [...prev, emptyOperation(prev.length + 1)]);

  const removeOp = (idx: number) => {
    setOperations(prev => prev.filter((_, i) => i !== idx).map((op, i) => ({ ...op, sequenceNumber: i + 1 })));
  };

  const moveOp = (idx: number, dir: -1 | 1) => {
    setOperations(prev => {
      const next = [...prev];
      const target = idx + dir;
      if (target < 0 || target >= next.length) return prev;
      [next[idx], next[target]] = [next[target], next[idx]];
      return next.map((op, i) => ({ ...op, sequenceNumber: i + 1 }));
    });
  };

  const handleSave = async () => {
    if (!partNumber.trim() || !name.trim()) {
      toast.error('Part number and name are required.');
      return;
    }
    if (operations.some(op => !op.operationName.trim())) {
      toast.error('Every operation needs a name.');
      return;
    }
    const unnamedParam = operations.find(op => (op.parameters || []).some(p => !p.paramName?.trim()));
    if (unnamedParam) {
      toast.error(`Operation ${unnamedParam.sequenceNumber}: every inspection parameter needs a name.`);
      return;
    }
    const invalidSpecial = operations.find(
      op => op.operationType === 'SPECIAL_PROCESS' && (!op.specialProcessType || !op.requiredSkillId)
    );
    if (invalidSpecial) {
      toast.error(`Operation ${invalidSpecial.sequenceNumber}: Special Process requires both a Process Type and a Required NADCAP Skill.`);
      return;
    }
    const lastOp = operations[operations.length - 1];
    if (lastOp.operationType !== 'QA_INSPECTION') {
      toast.error('The last operation must be a QA Inspection step — nothing can reach final assembly without a quality check after its last production step.');
      return;
    }
    setSaving(true);
    try {
      const payload: RoutingTemplateRequest = { partNumber, name, description, isActive, operations };
      if (template) {
        await productionApi.put<ApiResponse<RoutingTemplate>>(`/production/routing-templates/${template.id}`, payload);
        toast.success(`Routing template "${name}" updated.`);
      } else {
        await productionApi.post<ApiResponse<RoutingTemplate>>('/production/routing-templates', payload);
        toast.success(`Routing template "${name}" created.`);
      }
      onSuccess();
      onClose();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Failed to save routing template.'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 bg-slate-900/60 backdrop-blur-md flex items-center justify-center p-4 z-50">
      <div className="bg-white rounded-2xl shadow-2xl w-full max-w-2xl border border-slate-200 flex flex-col max-h-[90vh]">
        <div className="bg-slate-50 px-6 py-4 border-b flex justify-between items-center shrink-0">
          <h2 className="text-lg font-black text-slate-900">
            {readOnly ? `Viewing Rev ${template?.revisionNumber ?? ''}` : template ? 'Edit' : 'New'} Routing Template
          </h2>
          <button onClick={onClose} className="p-2 text-slate-400 hover:text-slate-700 hover:bg-slate-100 rounded-xl transition-colors">
            <X size={20} />
          </button>
        </div>

        <fieldset disabled={readOnly} className="contents">
        <div className="p-6 overflow-y-auto flex-1 space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase tracking-wider">Part Number *</label>
              <select value={partNumber} onChange={e => handlePartSelect(e.target.value)}
                className="mt-1 w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono outline-none focus:ring-2 focus:ring-indigo-500">
                <option value="">— Select a part —</option>
                {parts.map(p => (
                  <option key={p.id} value={p.serialNumber}>{p.serialNumber} — {p.name}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase tracking-wider">Name *</label>
              <input value={name} onChange={e => setName(e.target.value)}
                className="mt-1 w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase tracking-wider">Description</label>
            <input value={description} onChange={e => setDescription(e.target.value)}
              className="mt-1 w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm outline-none focus:ring-2 focus:ring-indigo-500" />
          </div>
          <label className="flex items-center gap-2 text-xs font-bold text-slate-600">
            <input type="checkbox" checked={isActive} onChange={e => setIsActive(e.target.checked)} /> Active
          </label>

          <div className="pt-2 border-t border-slate-100">
            <div className="flex items-center justify-between mb-2">
              <h3 className="text-xs font-black text-slate-500 uppercase tracking-wider">Operations (in order)</h3>
              <button onClick={addOp} className="flex items-center gap-1 text-[11px] font-bold text-indigo-600 hover:text-indigo-700">
                <Plus size={14} /> Add Operation
              </button>
            </div>
            <div className="space-y-2">
              {operations.map((op, idx) => {
                const isLast = idx === operations.length - 1;
                const isQa = op.operationType === 'QA_INSPECTION';
                const isSpecial = op.operationType === 'SPECIAL_PROCESS';
                const skillFilter = skillFilterByRow[idx] || '';
                const filteredEmployees = skillFilter
                  ? employees.filter(e => e.skills.some(s => String(s.skillId) === skillFilter))
                  : employees;
                return (
                  <div key={idx} className={`border rounded-xl p-2 space-y-1.5 ${
                    isQa ? 'bg-indigo-50 border-indigo-200'
                      : isSpecial ? 'bg-violet-50 border-violet-200'
                      : 'bg-slate-50 border-slate-200'
                  }`}>
                    <div className="flex items-center gap-2">
                      <div className="flex flex-col text-slate-300">
                        <button onClick={() => moveOp(idx, -1)} disabled={idx === 0} className="hover:text-slate-600 disabled:opacity-30">▲</button>
                        <button onClick={() => moveOp(idx, 1)} disabled={idx === operations.length - 1} className="hover:text-slate-600 disabled:opacity-30">▼</button>
                      </div>
                      <span className="w-6 text-center text-xs font-black text-slate-400">{op.sequenceNumber}</span>
                      <input placeholder="Operation (e.g. Cutting)" value={op.operationName}
                        onChange={e => updateOp(idx, { operationName: e.target.value })}
                        className="flex-1 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                      <select value={op.operationType}
                        onChange={e => updateOp(idx, {
                          operationType: e.target.value as RoutingOperation['operationType'],
                          ...(e.target.value !== 'SPECIAL_PROCESS'
                            ? { specialProcessType: null, acceptanceSpec: '', witnessCouponRequired: false }
                            : {}),
                        })}
                        className={`px-2 py-1.5 border rounded-lg text-[11px] font-bold ${
                          isQa ? 'bg-indigo-100 border-indigo-300 text-indigo-700'
                            : isSpecial ? 'bg-violet-100 border-violet-300 text-violet-700'
                            : 'bg-white border-slate-200 text-slate-600'
                        }`}>
                        <option value="PRODUCTION">Production</option>
                        <option value="SPECIAL_PROCESS">Special Process (NADCAP)</option>
                        <option value="QA_INSPECTION">QA Inspection</option>
                      </select>
                      <input placeholder="Code" value={op.operationCode || ''}
                        onChange={e => updateOp(idx, { operationCode: e.target.value })}
                        className="w-20 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                      <input placeholder="Mins" type="number" value={op.expectedDurationMinutes ?? ''}
                        onChange={e => updateOp(idx, { expectedDurationMinutes: e.target.value ? Number(e.target.value) : undefined })}
                        className="w-16 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                      <button onClick={() => removeOp(idx)} className="text-slate-300 hover:text-red-500">
                        <Trash2 size={14} />
                      </button>
                      {isLast && !isQa && (
                        <span className="text-[9px] font-black text-red-500 uppercase whitespace-nowrap">Must be QA</span>
                      )}
                    </div>
                    <div className="flex items-center gap-2 pl-8">
                      <select value={op.preferredMachineId ?? ''}
                        onChange={e => {
                          const m = machines.find(mm => mm.id === Number(e.target.value));
                          updateOp(idx, { preferredMachineId: m?.id ?? null, preferredMachineCode: m?.machineCode ?? null });
                        }}
                        className="flex-1 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] text-slate-600">
                        <option value="">— Preferred machine —</option>
                        {machines.map(m => <option key={m.id} value={m.id}>{m.machineCode} — {m.name}</option>)}
                      </select>
                      <select value={skillFilter}
                        onChange={e => setSkillFilterByRow(prev => ({ ...prev, [idx]: e.target.value }))}
                        className="w-36 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] text-slate-600">
                        <option value="">— Filter by skill —</option>
                        {skills.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
                      </select>
                      <select value={op.preferredEmployeeId ?? ''}
                        onChange={e => {
                          const emp = employees.find(ee => ee.id === Number(e.target.value));
                          updateOp(idx, { preferredEmployeeId: emp?.id ?? null, preferredEmployeeName: emp?.name ?? null });
                        }}
                        className="flex-1 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] text-slate-600">
                        <option value="">— Preferred employee —</option>
                        {filteredEmployees.map(e => <option key={e.id} value={e.id}>{e.name}{e.designation ? ` (${e.designation})` : ''}</option>)}
                      </select>
                    </div>
                    {isSpecial && (
                      <div className="pl-8 grid grid-cols-3 gap-2 pt-1">
                        <select value={op.specialProcessType || ''}
                          onChange={e => updateOp(idx, { specialProcessType: (e.target.value || null) as SpecialProcessType | null })}
                          className="px-2 py-1.5 bg-white border border-violet-300 rounded-lg text-[11px] font-semibold text-violet-800">
                          <option value="">— Select Special Process * —</option>
                          <option value="HEAT_TREATMENT">Heat Treatment (AC7102)</option>
                          <option value="WELDING">Welding / Brazing (AC7110)</option>
                          <option value="NDT_ULTRASONIC">NDT — Ultrasonic (AC7114)</option>
                          <option value="NDT_XRAY">NDT — Radiographic / X-Ray</option>
                          <option value="NDT_MPI">NDT — Magnetic Particle (MPI)</option>
                          <option value="NDT_DYE_PENETRANT">NDT — Dye Penetrant (FPI)</option>
                          <option value="COMPOSITE_CURE">Composite Autoclave Cure (AC7118)</option>
                          <option value="SURFACE_TREATMENT">Anodizing / Plating (AC7108)</option>
                          <option value="OTHER">Other Special Process</option>
                        </select>
                        <input placeholder="Acceptance Spec (e.g. AMS 2770)" value={op.acceptanceSpec || ''}
                          onChange={e => updateOp(idx, { acceptanceSpec: e.target.value })}
                          className="px-2 py-1.5 bg-white border border-violet-200 rounded-lg text-[11px]" />
                        <label className="flex items-center gap-1.5 px-2 py-1.5 bg-white border border-violet-200 rounded-lg text-[11px] font-bold text-violet-700">
                          <input type="checkbox" checked={!!op.witnessCouponRequired}
                            onChange={e => updateOp(idx, { witnessCouponRequired: e.target.checked })} />
                          Witness Coupon Mandatory
                        </label>
                      </div>
                    )}
                    <div className="flex items-center gap-2 pl-8">
                      <span className={`text-[9px] font-black uppercase whitespace-nowrap ${isSpecial ? 'text-violet-700' : 'text-slate-400'}`}>
                        {isSpecial ? 'NADCAP Skill Gate *' : 'Required *'}
                      </span>
                      <select value={op.requiredSkillId ?? ''}
                        onChange={e => {
                          const s = skills.find(ss => ss.id === Number(e.target.value));
                          updateOp(idx, { requiredSkillId: s?.id ?? null, requiredSkillName: s?.name ?? null });
                        }}
                        className={`flex-1 px-2 py-1.5 bg-white border rounded-lg text-[11px] text-slate-600 ${isSpecial && !op.requiredSkillId ? 'border-violet-400' : 'border-slate-200'}`}>
                        <option value="">{isSpecial ? '— Select required NADCAP qualification * —' : '— No formal requirement —'}</option>
                        {skills.map(s => (
                          <option key={s.id} value={s.id}>
                            {s.name}{s.nadcapAccredited ? ` [NADCAP${s.nadcapProcessCode ? ` ${s.nadcapProcessCode}` : ''}]` : s.certificationRequired ? ' [Cert Req]' : ''}
                          </option>
                        ))}
                      </select>
                      {op.requiredSkillId != null && (
                        <input type="number" min={1} max={5} placeholder="Min level" value={op.minimumSkillLevel ?? ''}
                          onChange={e => updateOp(idx, { minimumSkillLevel: e.target.value ? Number(e.target.value) : undefined })}
                          className="w-20 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px]" />
                      )}
                      <label title="Required Inspection Item: mandates an independent 2nd inspector buy-off (badge/password) at completion"
                        className={`flex items-center gap-1 px-2 py-1.5 rounded-lg border text-[10px] font-black whitespace-nowrap cursor-pointer ${
                          op.riiRequired ? 'bg-rose-50 border-rose-300 text-rose-700' : 'bg-white border-slate-200 text-slate-500'
                        }`}>
                        <input type="checkbox" checked={!!op.riiRequired}
                          onChange={e => updateOp(idx, { riiRequired: e.target.checked })} />
                        RII 2nd Stamp
                      </label>
                    </div>
                    <div className="flex items-center gap-2 pl-8">
                      <span className="text-[9px] font-black text-slate-400 uppercase whitespace-nowrap">Tool</span>
                      <select value={op.requiredToolingId ?? ''}
                        onChange={e => {
                          const t = toolingList.find(tt => tt.id === Number(e.target.value));
                          updateOp(idx, { requiredToolingId: t?.id ?? null, requiredToolingName: t?.name ?? null });
                        }}
                        className="flex-1 px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] text-slate-600">
                        <option value="">— None / Not Required —</option>
                        {toolingList.map(t => <option key={t.id} value={t.id}>{t.toolCode} — {t.name}</option>)}
                      </select>
                    </div>
                    <div className="pl-8 space-y-2 pt-1 border-t border-slate-200/70">
                      {/* Released controlled document from the part's vault (Inventory → Edit Part).
                          Only RELEASED documents can be linked, so the shop floor never works from a draft. */}
                      <select value={op.controlledDocumentId ?? ''}
                        onChange={e => {
                          const id = e.target.value ? Number(e.target.value) : null;
                          const doc = releasedDocs.find(d => d.id === id);
                          const patch: Partial<RoutingOperation> = { controlledDocumentId: id };
                          if (doc?.docType === 'DRAWING' && !op.drawingNumber) patch.drawingNumber = doc.docNumber;
                          if (doc?.docType === 'CAD_MODEL' && !op.cadFileRef) patch.cadFileRef = doc.fileName;
                          if (doc?.docType === 'CNC_PROGRAM') {
                            if (!op.cncProgramRef) patch.cncProgramRef = doc.fileName;
                            if (!op.cncProgramRevision) patch.cncProgramRevision = doc.docRevision;
                          }
                          updateOp(idx, patch);
                        }}
                        className="w-full px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px]">
                        <option value="">
                          {releasedDocs.length ? 'Link a released controlled document (optional)...' : 'No released controlled documents for this part'}
                        </option>
                        {releasedDocs.map(d => (
                          <option key={d.id} value={d.id}>
                            {d.docNumber} · {d.docType} · {d.title} (part rev {d.partRevision}, doc rev {d.docRevision})
                          </option>
                        ))}
                      </select>
                      <div className="grid grid-cols-4 gap-2">
                        <input placeholder="Drawing # (e.g. DWG-100)" value={op.drawingNumber || ''}
                          onChange={e => updateOp(idx, { drawingNumber: e.target.value })}
                          className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] font-mono" />
                        <input placeholder="CAD Ref (e.g. BRKT.step)" value={op.cadFileRef || ''}
                          onChange={e => updateOp(idx, { cadFileRef: e.target.value })}
                          className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] font-mono" />
                        <input placeholder="CNC Prog (e.g. O1042.nc)" value={op.cncProgramRef || ''}
                          onChange={e => updateOp(idx, { cncProgramRef: e.target.value })}
                          className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] font-mono" />
                        <input placeholder="CNC Prog Rev (e.g. 3)" value={op.cncProgramRevision || ''}
                          onChange={e => updateOp(idx, { cncProgramRevision: e.target.value })}
                          className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px] font-mono" />
                      </div>
                      <textarea rows={2} placeholder="Digital Work Instructions (torque specs, setup steps, safety notes...)"
                        value={op.instructions || ''}
                        onChange={e => updateOp(idx, { instructions: e.target.value })}
                        className="w-full px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-[11px]" />
                      <div className="space-y-1">
                        <div className="flex items-center justify-between">
                          <span className="text-[10px] font-black text-slate-500 uppercase">
                            Inspection / Process Parameters (Nominal ± Tolerance)
                          </span>
                          <button type="button" onClick={() => {
                            const list = op.parameters || [];
                            updateOp(idx, {
                              parameters: [...list, {
                                sequenceNo: list.length + 1, paramName: '', nominalValue: 0,
                                tolerancePlus: 0, toleranceMinus: 0, unit: 'mm', critical: false,
                              }],
                            });
                          }} className="text-[10px] font-bold text-indigo-600 hover:underline">+ Add Parameter</button>
                        </div>
                        {(op.parameters || []).length > 0 && (
                          <div className="grid grid-cols-8 gap-1.5 text-[9px] font-black text-slate-400 uppercase px-0.5">
                            <span className="col-span-2">Name</span><span>Nominal</span><span>+ Tol</span><span>− Tol</span>
                            <span>Unit</span><span className="text-center">Critical</span><span />
                          </div>
                        )}
                        {(op.parameters || []).map((pm, pIdx) => {
                          const setParam = (patch: Partial<typeof pm>) => {
                            const next = [...(op.parameters || [])];
                            next[pIdx] = { ...pm, ...patch };
                            updateOp(idx, { parameters: next });
                          };
                          return (
                            <div key={pIdx} className="grid grid-cols-8 gap-1.5 items-center">
                              <input placeholder="Param (OD)" value={pm.paramName}
                                onChange={e => setParam({ paramName: e.target.value })}
                                className="col-span-2 px-2 py-1 bg-white border rounded text-[11px]" />
                              <input type="number" step="0.0001" placeholder="Nominal" value={pm.nominalValue}
                                onChange={e => setParam({ nominalValue: Number(e.target.value) })}
                                className="px-2 py-1 bg-white border rounded text-[11px]" />
                              {/* Tolerances are magnitudes: "-Tol 0.05" means nominal − 0.05. Math.abs stops a typed
                                  minus sign from silently inverting the band. */}
                              <input type="number" step="0.0001" min="0" placeholder="0.05" value={pm.tolerancePlus}
                                onChange={e => setParam({ tolerancePlus: Math.abs(Number(e.target.value)) })}
                                className="px-2 py-1 bg-white border rounded text-[11px]" />
                              <input type="number" step="0.0001" min="0" placeholder="0.05" value={pm.toleranceMinus}
                                onChange={e => setParam({ toleranceMinus: Math.abs(Number(e.target.value)) })}
                                className="px-2 py-1 bg-white border rounded text-[11px]" />
                              <input placeholder="mm" value={pm.unit || ''}
                                onChange={e => setParam({ unit: e.target.value })}
                                className="px-1.5 py-1 bg-white border rounded text-[11px]" />
                              <label className="flex justify-center" title="Critical: must be measured, and an out-of-tolerance value blocks acceptance">
                                <input type="checkbox" checked={!!pm.critical}
                                  onChange={e => setParam({ critical: e.target.checked })} />
                              </label>
                              <button type="button" onClick={() => {
                                updateOp(idx, { parameters: (op.parameters || []).filter((_, i) => i !== pIdx) });
                              }} className="text-slate-300 hover:text-red-500 justify-self-center"><Trash2 size={12} /></button>
                            </div>
                          );
                        })}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
        </fieldset>

        <div className="flex gap-3 p-6 pt-4 border-t border-slate-100 shrink-0">
          {readOnly ? (
            <button onClick={onClose} className="flex-1 py-2.5 text-slate-500 font-bold text-sm hover:bg-slate-50 rounded-xl transition-all">
              Close
            </button>
          ) : (
            <>
              <button onClick={onClose} className="flex-1 py-2.5 text-slate-500 font-bold text-sm hover:bg-slate-50 rounded-xl transition-all">
                Cancel
              </button>
              <button onClick={handleSave} disabled={saving}
                className="flex-1 flex items-center justify-center gap-2 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white font-bold text-sm rounded-xl transition-all disabled:opacity-60">
                {saving ? <Loader2 size={16} className="animate-spin" /> : null} {template ? 'Save Changes' : 'Create Template'}
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
};
