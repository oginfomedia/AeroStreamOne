import React, { useEffect, useState } from 'react';
import {
  X, Factory, Settings, Activity, ClipboardCheck,
  CheckCircle2, PauseCircle, PlayCircle,
  Users, History, Package, Trash2, GitBranch, Link2,
  ChevronRight, Loader2, Edit3, Ban,
  Wrench, ShieldAlert, Boxes, AlertTriangle, Gauge, Hash, FileText
} from 'lucide-react';
import productionApi from '../api/productionAxios';
import api from '../api/axios';
import productionResourceApi from '../api/productionResourceAxios';
import qaApi from '../api/qaAxios';
import { Equipment } from '../types/qa';
import { useAuth } from '../context/AuthContext';
import { authApi } from '../api/authAxios';
import { IssueMaterialPickerModal } from './IssueMaterialPickerModal';
import { ReceiptModal } from './ReceiptModal';
import { DigitalTravelerDocument } from './DigitalTravelerDocument';
import { MaterialIssueRecord, Part as PartType, Location } from '../types/inventory';
import {
  ProductionOrder, ProductionOrderStatus,
  ApiResponse, ProductionStageLog, ShopFloorNcr, RoutingTemplate, SerializedUnit, AsBuiltGenealogy, GenealogyNode
} from '../types/production';
import { Machine, Employee } from '../types/productionResource';
import { hasAnyRole, CAN_DISPOSITION_NCR } from '../utils/permissions';
import { personLabel } from '../utils/personLabel';
import toast from 'react-hot-toast';
import { apiErrorMessage } from '../utils/apiError';

interface Props {
  order: ProductionOrder | null;
  isOpen: boolean;
  onClose: () => void;
  onSuccess: () => void;
  onEdit: (order: ProductionOrder) => void;
  onDelete: (order: ProductionOrder) => void;
  onCancel: (order: ProductionOrder) => void;
}

const statusStyle: Record<ProductionOrderStatus, string> = {
  PLANNED:            'bg-slate-100  text-slate-600  border-slate-200',
  RELEASED:           'bg-blue-50    text-blue-700   border-blue-200',
  IN_PRODUCTION:      'bg-amber-50   text-amber-700  border-amber-200',
  READY_FOR_ASSEMBLY: 'bg-teal-50    text-teal-700   border-teal-200',
  IN_ASSEMBLY:        'bg-violet-50  text-violet-700 border-violet-200',
  QUALITY_CHECK:      'bg-indigo-50  text-indigo-700 border-indigo-200',
  COMPLETED:          'bg-emerald-50 text-emerald-700 border-emerald-200',
  ON_HOLD:            'bg-orange-50  text-orange-700 border-orange-200',
  CANCELLED:          'bg-red-50     text-red-700    border-red-200',
};

const stageStatusStyle: Record<string, string> = {
  PENDING:     'bg-slate-100 text-slate-400 border-slate-200',
  IN_PROGRESS: 'bg-amber-100 text-amber-700 border-amber-300 animate-pulse',
  COMPLETED:   'bg-emerald-100 text-emerald-700 border-emerald-300',
  FAILED:      'bg-red-100 text-red-700 border-red-300',
};

interface VerifiedRii {
  username: string;
  fullName: string | null;
  badgeNumber: string | null;
  token: string;
  expiresAt: number;
}

interface StageForm {
  machineId: string;
  employeeId: string;
  operatorName: string;
  quantityProduced: string;
  quantityGood: string;
  quantityRework: string;
  quantityScrap: string;
  inspectedBy: string;
  calibratedToolTag: string;
  remarks: string;
  measurements?: Record<number, string>;
  runBatchRef: string;
  temperatureC: string;
  pressureBar: string;
  soakDurationMinutes: string;
  ndtMethod: string;
  witnessCouponRef: string;
  witnessCouponResult: '' | 'PASS' | 'FAIL' | 'NOT_APPLICABLE';
  riiMode: 'badge' | 'login';
  riiBadge: string;
  riiUsername: string;
  riiPassword: string;
  riiRemarks: string;
  riiVerifying: boolean;
  riiVerified: VerifiedRii | null;
}

// Roles qa-service lets read the calibration register (CalibrationController.listEquipment).
const CAN_READ_CALIBRATION = ['QA_INSPECTOR', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];
const TOOL_TAG_LIST_ID = 'calibrated-tool-tags';

const emptyForm: StageForm = {
  machineId: '', employeeId: '',
  operatorName: '', quantityProduced: '', quantityGood: '', quantityRework: '', quantityScrap: '', inspectedBy: '', calibratedToolTag: '', remarks: '',
  runBatchRef: '', temperatureC: '', pressureBar: '', soakDurationMinutes: '', ndtMethod: '', witnessCouponRef: '', witnessCouponResult: '',
  riiMode: 'badge', riiBadge: '', riiUsername: '', riiPassword: '', riiRemarks: '', riiVerifying: false, riiVerified: null,
};

export const ProductionOrderDetailModal: React.FC<Props> = ({ order, isOpen, onClose, onSuccess, onEdit, onDelete, onCancel }) => {
  const { user } = useAuth();
  const currentInspectorLabel = personLabel(user?.fullName, user?.username);
  const [activeTab, setActiveTab] = useState<'details' | 'materials' | 'stages' | 'serials'>('details');
  const [loading, setLoading] = useState(false);
  const [actionRemarks, setActionRemarks] = useState('');
  const [qaProducedQty, setQaProducedQty] = useState('');
  const [qaRejectedQty, setQaRejectedQty] = useState('0');
  const [ncrs, setNcrs] = useState<ShopFloorNcr[]>([]);
  const [resolvingNcrId, setResolvingNcrId] = useState<number | null>(null);
  const [resolveRemarks, setResolveRemarks] = useState('');
  const [ncrBusy, setNcrBusy] = useState<number | null>(null);
  const canResolveNcr = hasAnyRole(user?.roles, CAN_DISPOSITION_NCR);
  const [openStageId, setOpenStageId] = useState<number | null>(null);
  const [forms, setForms] = useState<Record<number, StageForm>>({});
  const [stageBusy, setStageBusy] = useState<number | null>(null);
  const [partsByPartId, setPartsByPartId] = useState<Record<number, PartType>>({});
  const [issueMaterialId, setIssueMaterialId] = useState<number | null>(null);
  const [locations, setLocations] = useState<Location[]>([]);
  const [outputLocationCode, setOutputLocationCode] = useState('');
  const [machines, setMachines] = useState<Machine[]>([]);
  const [employees, setEmployees] = useState<Employee[]>([]);
  // Only gauges usable right now — the server re-verifies the tag anyway (fail closed).
  const [calibratedTools, setCalibratedTools] = useState<Equipment[]>([]);
  const [serialUnits, setSerialUnits] = useState<SerializedUnit[]>([]);
  const [serialsLoading, setSerialsLoading] = useState(false);
  const [genealogy, setGenealogy] = useState<AsBuiltGenealogy | null>(null);
  const [genealogyLoading, setGenealogyLoading] = useState(false);
  const [treeModalRoot, setTreeModalRoot] = useState<GenealogyNode | null>(null);
  const [treeLoading, setTreeLoading] = useState(false);
  const [linkModalSerial, setLinkModalSerial] = useState<string | null>(null);
  const [linkDraftRows, setLinkDraftRows] = useState<{ materialId: number | ''; childSerialNumber: string; childBatchNumber: string; heatLotNumber: string; quantityUsed: number }[]>([]);
  const [linkSaving, setLinkSaving] = useState(false);
  const canViewGenealogy = hasAnyRole(user?.roles, CAN_READ_CALIBRATION);

  useEffect(() => {
    if (isOpen) {
      api.get<Location[]>('/inventory/locations', { params: { activeOnly: true } })
        .then(res => setLocations(res.data)).catch(() => {});
      productionResourceApi.get<ApiResponse<Machine[]>>('/resources/machines')
        .then(res => setMachines(res.data.data.filter(m => m.status === 'ACTIVE'))).catch(() => {});
      productionResourceApi.get<ApiResponse<Employee[]>>('/resources/employees', { params: { status: 'ACTIVE' } })
        .then(res => setEmployees(res.data.data)).catch(() => {});
      if (hasAnyRole(user?.roles, CAN_READ_CALIBRATION)) {
        qaApi.get<ApiResponse<Equipment[]>>('/qa/calibration/equipment', { params: { status: 'ACTIVE' } })
          .then(res => setCalibratedTools(res.data.data.filter(eq => !eq.overdue && eq.nextCalibrationDueAt)))
          .catch(() => {});
      }
    }
  }, [isOpen, user?.roles]);

  useEffect(() => {
    if (order && isOpen && activeTab === 'serials') {
      setSerialsLoading(true);
      productionApi.get<ApiResponse<SerializedUnit[]>>(`/production/${order.id}/serial-units`)
        .then(res => setSerialUnits(res.data.data))
        .catch(() => setSerialUnits([]))
        .finally(() => setSerialsLoading(false));
    }
  }, [order, isOpen, activeTab]);

  useEffect(() => {
    if (order && isOpen) {
      productionApi.get<ApiResponse<ShopFloorNcr[]>>(`/production/${order.id}/ncrs`)
        .then(res => setNcrs(res.data.data)).catch(() => setNcrs([]));
    }
  }, [order, isOpen]);
 
  useEffect(() => {
    if(order && isOpen) {
      setQaProducedQty(order.producedQuantity ? String(order.producedQuantity) : '');
      setQaRejectedQty('');
    }
  }, [order, isOpen]);

  // Fetch each BOM line's full Part (with live balances) for the Issue Material picker —
  // only meaningful for standalone orders, whose materials never got real stock issued.
  useEffect(() => {
    if (order && activeTab === 'materials' && !order.workOrderId) {
      order.materials.forEach(m => {
        if (m.partId) {
          api.get(`/inventory/${m.partId}`).then(res => {
            setPartsByPartId(prev => ({ ...prev, [m.partId]: res.data.data }));
          }).catch(() => {});
        }
      });
    }
  }, [order, activeTab]);

  if (!isOpen || !order) return null;

  const issueMaterialLine = order.materials.find(m => m.id === issueMaterialId) || null;

  // Called once IssueMaterialPickerModal successfully deducts real stock from
  // inventory-service. It only returns the updated Part, not the issued quantity, so
  // look up the MaterialIssueRecord it just created to get the real total — then record
  // that consumption on this BOM line via production-service's own (previously unwired)
  // consume endpoint.
  const handleMaterialIssued = async (response: PartType) => {
    const currentLine = issueMaterialLine;
    setIssueMaterialId(null);
    if (!currentLine) return;
    try {
      let consumedQty = currentLine.quantityRequired - (currentLine.quantityConsumed ?? 0);
      let batchSummary: string | undefined;
      let issueNo: string | undefined;
      let serialSummary: string | undefined;
      let heatSummary: string | undefined;
      if (response.materialIssueRecordId) {
        const rec = await api.get<ApiResponse<MaterialIssueRecord>>(`/inventory/material-issue-records/${response.materialIssueRecordId}`);
        const record = rec.data.data;
        consumedQty = record.totalQuantityIssued ?? consumedQty;
        issueNo = record.issueNumber || undefined;
        const lines = record.lines || [];
        const batches = Array.from(new Set(lines.map(l => l.batchNumber).filter(Boolean) as string[]));
        const sns = Array.from(new Set(lines.flatMap(l => (l.serialNumbers || '').split(',').map(s => s.trim()).filter(Boolean))));
        const heats = Array.from(new Set(lines.flatMap(l => (l.heatLotNumber || '').split(',').map(s => s.trim()).filter(Boolean))));
        if (batches.length) batchSummary = batches.join(',');
        if (sns.length) serialSummary = sns.join(',');
        if (heats.length) heatSummary = heats.join(',');
      }
      await productionApi.post(
        `/production/${order.id}/materials/${currentLine.id}/consume`,
        null,
        {
          params: {
            consumed: (currentLine.quantityConsumed ?? 0) + consumedQty,
            wasted: currentLine.quantityWasted ?? 0,
            ...(batchSummary ? { batchNumber: batchSummary } : {}),
            ...(issueNo ? { materialIssueNumber: issueNo } : {}),
            ...(serialSummary ? { serialNumbers: serialSummary } : {}),
            ...(heatSummary ? { heatLotNumber: heatSummary } : {}),
          },
        }
      );
      toast.success(`Recorded ${consumedQty} units consumed for ${currentLine.partName}.`);
      onSuccess();
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'Issued from inventory, but failed to record consumption on the order.');
    }
  };

  const handleAction = async (action: string, endpoint: string, params: Record<string, any> = {}) => {
    setLoading(true);
    try {
      await toast.promise(
        productionApi.post<ApiResponse<ProductionOrder>>(`/production/${order.id}/${endpoint}`, null, { params }),
        {
          loading: `${action} in progress...`,
          success: `Order ${order.poNumber} ${action} successfully`,
          error: (err) => err.response?.data?.message || `Failed to ${action}`,
        }
      );
      onSuccess();
    } catch {
    } finally {
      setLoading(false);
    }
  };

  const getForm = (stageId: number): StageForm => forms[stageId] || emptyForm;
  const setForm = (stageId: number, patch: Partial<StageForm>) =>
    setForms(prev => ({ ...prev, [stageId]: { ...getForm(stageId), ...patch } }));

  // Opens the Start-stage form and, where possible, pre-fills machine/employee from
  // this operation's routing-template "preferred" resource — previously the form
  // always opened blank even when a preferred machine/employee was set on the
  // template, forcing the same manual pick every single time. Still overridable
  // (e.g. if the preferred resource is busy/inactive) — this is a default, not a lock.
  const openStartForm = async (stage: ProductionStageLog, material: { partNumber?: string | null }) => {
    setOpenStageId(stage.id);
    if (!stage.routingOperationId || !material.partNumber) return;
    try {
      const res = await productionApi.get<ApiResponse<RoutingTemplate[]>>('/production/routing-templates', {
        params: { partNumber: material.partNumber },
      });
      const op = res.data.data[0]?.operations.find(o => o.id === stage.routingOperationId);
      if (!op) return;
      const patch: Partial<StageForm> = {};
      if (op.preferredMachineId && machines.some(mm => mm.id === op.preferredMachineId)) {
        patch.machineId = String(op.preferredMachineId);
      }
      if (op.preferredEmployeeId && employees.some(e => e.id === op.preferredEmployeeId)) {
        patch.employeeId = String(op.preferredEmployeeId);
      }
      if (Object.keys(patch).length > 0) setForm(stage.id, patch);
    } catch {
      // Best-effort convenience only — the form still opens blank and fully usable.
    }
  };

  const handleResolveNcr = async (ncrId: number) => {
    setNcrBusy(ncrId);
    try {
      await toast.promise(
        productionApi.post(`/production/ncrs/${ncrId}/resolve`, {
          resolvedBy: user?.username || 'Unknown',
          resolutionRemarks: resolveRemarks,
        }),
        {
          loading: 'Resolving NCR...',
          success: 'NCR resolved.',
          error: (err) => err.response?.data?.message || 'Failed to resolve NCR',
        }
      );
      setResolvingNcrId(null);
      setResolveRemarks('');
      productionApi.get<ApiResponse<ShopFloorNcr[]>>(`/production/${order!.id}/ncrs`)
        .then(res => setNcrs(res.data.data)).catch(() => {});
    } catch {
    } finally {
      setNcrBusy(null);
    }
  };

  const handleStartStage = async (materialId: number, stage: ProductionStageLog) => {
    const f = getForm(stage.id);
    if (!f.machineId || !f.employeeId) {
      toast.error('Select a machine and an employee to start this stage.');
      return;
    }
    setStageBusy(stage.id);
    try {
      await toast.promise(
        productionApi.post(`/production/${order.id}/materials/${materialId}/stages/${stage.id}/start`, {
          machineId: Number(f.machineId), employeeId: Number(f.employeeId),
          operatorName: f.operatorName,
          calibratedToolTag: f.calibratedToolTag.trim() || null,
        }),
        {
          loading: `Starting ${stage.stageName}...`,
          success: `${stage.stageName} started`,
          error: (err) => err.response?.data?.message || `Failed to start ${stage.stageName}`,
        }
      );
      setOpenStageId(null);
      onSuccess();
    } catch {
    } finally {
      setStageBusy(null);
    }
  };

  const verifyRiiInspector = async (stage: ProductionStageLog) => {
    const f = getForm(stage.id);
    const id = f.riiMode === 'badge' ? f.riiBadge.trim() : f.riiUsername.trim();
    if (!id || !f.riiPassword) {
      toast.error(f.riiMode === 'badge' ? 'Scan the RII inspector badge and enter password.' : 'Enter the RII inspector username and password.');
      return;
    }
    setForm(stage.id, { riiVerifying: true });
    try {
      const res = await authApi.post<{ signOffToken: string; username: string; fullName: string | null; badgeNumber: string | null; expiresAt: string }>(
        '/rii-cosign',
        {
          ...(f.riiMode === 'badge' ? { badgeNumber: id } : { username: id }),
          password: f.riiPassword,
          orderId: order.id,
          stageLogId: stage.id,
        }
      );
      const parsed = Date.parse(res.data.expiresAt);
      setForm(stage.id, {
        riiVerified: {
          username: res.data.username,
          fullName: res.data.fullName,
          badgeNumber: res.data.badgeNumber,
          token: res.data.signOffToken,
          expiresAt: Number.isNaN(parsed) ? Date.now() + 5 * 60 * 1000 : parsed,
        },
        riiPassword: '',
        riiVerifying: false,
      });
      toast.success(`RII Second Stamp verified: ${personLabel(res.data.fullName, res.data.username)}`);
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'RII inspector verification failed.');
      setForm(stage.id, { riiPassword: '', riiVerifying: false });
    }
  };

  const isRiiValid = (stageId: number) => {
    const v = getForm(stageId).riiVerified;
    return !!v && v.expiresAt > Date.now();
  };

  const renderRiiSignOffBox = (stage: ProductionStageLog) => {
    const f = getForm(stage.id);
    const valid = isRiiValid(stage.id);
    return (
      <div className="p-2.5 bg-rose-50/70 border border-rose-200 rounded-xl space-y-2">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[10px] font-black text-rose-700 uppercase">
            RII Independent 2nd Stamp Required *
          </span>
          {!valid && (
            <div className="flex bg-white rounded-lg border border-rose-200 p-0.5 text-[9px] font-black">
              {(['badge', 'login'] as const).map(mode => (
                <button key={mode} type="button" onClick={() => setForm(stage.id, { riiMode: mode })}
                  className={`px-2 py-0.5 rounded ${f.riiMode === mode ? 'bg-rose-600 text-white' : 'text-slate-500'}`}>
                  {mode === 'badge' ? 'SCAN BADGE' : 'LOGIN'}
                </button>
              ))}
            </div>
          )}
        </div>
        {valid && f.riiVerified ? (
          <div className="flex items-center justify-between p-2 bg-emerald-50 border border-emerald-200 rounded-lg text-[11px]">
            <span className="font-bold text-emerald-700">
              Verified: {personLabel(f.riiVerified.fullName, f.riiVerified.username)}
              {f.riiVerified.badgeNumber ? ` (${f.riiVerified.badgeNumber})` : ''}
              <span className="text-emerald-600/70 font-medium"> · until {new Date(f.riiVerified.expiresAt).toLocaleTimeString()}</span>
            </span>
            <button type="button" onClick={() => setForm(stage.id, { riiVerified: null })}
              className="text-[10px] font-black text-slate-500 hover:text-red-600">CHANGE</button>
          </div>
        ) : (
          <div className="grid grid-cols-[1fr_1fr_auto] gap-1.5"
            onKeyDown={e => { if (e.key === 'Enter') { e.preventDefault(); verifyRiiInspector(stage); } }}>
            {f.riiMode === 'badge' ? (
              <input placeholder="Scan RII badge..." value={f.riiBadge} autoComplete="off"
                onChange={e => setForm(stage.id, { riiBadge: e.target.value.toUpperCase() })}
                className="px-2 py-1.5 bg-white border border-rose-200 rounded-lg text-xs font-mono" />
            ) : (
              <input placeholder="RII inspector username" value={f.riiUsername} autoComplete="off"
                onChange={e => setForm(stage.id, { riiUsername: e.target.value })}
                className="px-2 py-1.5 bg-white border border-rose-200 rounded-lg text-xs" />
            )}
            <input type="password" placeholder="Password *" value={f.riiPassword} autoComplete="new-password"
              onChange={e => setForm(stage.id, { riiPassword: e.target.value })}
              className="px-2 py-1.5 bg-white border border-rose-200 rounded-lg text-xs" />
            <button type="button" disabled={f.riiVerifying} onClick={() => verifyRiiInspector(stage)}
              className="px-2.5 py-1.5 bg-rose-600 hover:bg-rose-700 text-white rounded-lg text-[10px] font-black disabled:opacity-50">
              {f.riiVerifying ? '...' : 'Verify RII'}
            </button>
          </div>
        )}
        <input placeholder="RII Buy-Off Remarks (optional)" value={f.riiRemarks}
          onChange={e => setForm(stage.id, { riiRemarks: e.target.value })}
          className="w-full px-2 py-1 bg-white border border-rose-100 rounded-lg text-[11px]" />
      </div>
    );
  };

  // PRODUCTION stages just report quantity produced — no accept/reject decision;
  // that's the following QA_INSPECTION stage's job.
  const handleCompleteProductionStage = async (materialId: number, stage: ProductionStageLog) => {
    const f = getForm(stage.id);
    const isSpecial = stage.operationType === 'SPECIAL_PROCESS';
    const isCouponFail = isSpecial && f.witnessCouponResult === 'FAIL';
    if (isSpecial && !f.runBatchRef.trim()) {
      toast.error('Furnace / Autoclave / NDT Run Batch # is required.');
      return;
    }
    if (isSpecial && stage.witnessCouponRequired && !f.witnessCouponResult) {
      toast.error('Witness Coupon Result (PASS or FAIL) is mandatory.');
      return;
    }
    const produced = isCouponFail ? 0 : Number(f.quantityProduced || 0);
    if (!isCouponFail && (produced <= 0 || produced > (stage.quantityIn || 0))) {
      toast.error(`Quantity produced must be between 1 and quantity in (${stage.quantityIn}).`);
      return;
    }
    if (stage.riiRequired && !isCouponFail && !isRiiValid(stage.id)) {
      toast.error('RII Second Stamp is required — verify the independent inspector first.');
      return;
    }
    setStageBusy(stage.id);
    try {
      await toast.promise(
        productionApi.post(`/production/${order.id}/materials/${materialId}/stages/${stage.id}/complete-production`, {
          quantityProduced: produced,
          operatorName: f.operatorName,
          remarks: f.remarks,
          calibratedToolTag: f.calibratedToolTag.trim() || null,
          runBatchRef: isSpecial ? (f.runBatchRef.trim() || null) : null,
          temperatureC: isSpecial && f.temperatureC !== '' ? Number(f.temperatureC) : null,
          pressureBar: isSpecial && f.pressureBar !== '' ? Number(f.pressureBar) : null,
          soakDurationMinutes: isSpecial && f.soakDurationMinutes !== '' ? Number(f.soakDurationMinutes) : null,
          ndtMethod: isSpecial ? (f.ndtMethod.trim() || null) : null,
          witnessCouponRef: isSpecial ? (f.witnessCouponRef.trim() || null) : null,
          witnessCouponResult: isSpecial && f.witnessCouponResult ? f.witnessCouponResult : null,
          riiSignOffToken: stage.riiRequired && !isCouponFail ? f.riiVerified?.token : null,
          riiRemarks: stage.riiRequired && !isCouponFail ? (f.riiRemarks.trim() || null) : null,
          measurements: (stage.measurements || [])
            .filter(m => f.measurements?.[m.id] != null && f.measurements[m.id] !== '')
            .map(m => ({ measurementId: m.id, actualValue: Number(f.measurements![m.id]) })),
        }),
        {
          loading: `Completing ${stage.stageName}...`,
          success: isCouponFail
            ? `${stage.stageName} marked FAILED — Shop-Floor NCR & rework attempt raised`
            : `${stage.stageName} completed`,
          error: (err) => err.response?.data?.message || `Failed to complete ${stage.stageName}`,
        }
      );
      setOpenStageId(null);
      onSuccess();
    } catch {
    } finally {
      setStageBusy(null);
    }
  };

  // QA_INSPECTION stages — the good/rework/scrap decision. Role-gated server-side to
  // QA_INSPECTOR/MANAGER/ADMIN.
  const handleCompleteInspectionStage = async (materialId: number, stage: ProductionStageLog) => {
    const f = getForm(stage.id);
    const good = Number(f.quantityGood || 0);
    const rework = Number(f.quantityRework || 0);
    const scrap = Number(f.quantityScrap || 0);
    if (good + rework + scrap !== (stage.quantityIn || 0)) {
      toast.error(`Good + Rework + Scrap must equal quantity in (${stage.quantityIn}).`);
      return;
    }
    if (stage.riiRequired && good > 0 && !isRiiValid(stage.id)) {
      toast.error('RII Second Stamp is required to accept parts — verify the independent inspector first.');
      return;
    }
    setStageBusy(stage.id);
    try {
      await toast.promise(
        productionApi.post(`/production/${order.id}/materials/${materialId}/stages/${stage.id}/complete-inspection`, {
          quantityGood: good, quantityRework: rework, quantityScrap: scrap,
          inspectedBy: user?.fullName?.trim() || user?.username || currentInspectorLabel, remarks: f.remarks,
          calibratedToolTag: f.calibratedToolTag.trim() || null,
          riiSignOffToken: stage.riiRequired && good > 0 ? f.riiVerified?.token : null,
          riiRemarks: stage.riiRequired && good > 0 ? (f.riiRemarks.trim() || null) : null,
          measurements: (stage.measurements || [])
            .filter(m => f.measurements?.[m.id] != null && f.measurements[m.id] !== '')
            .map(m => ({ measurementId: m.id, actualValue: Number(f.measurements![m.id]) })),
        }),
        {
          loading: `Completing ${stage.stageName}...`,
          success: `${stage.stageName} completed`,
          error: (err) => err.response?.data?.message || `Failed to complete ${stage.stageName}`,
        }
      );
      setOpenStageId(null);
      onSuccess();
    } catch {
    } finally {
      setStageBusy(null);
    }
  };

  // Free text with suggestions from the calibration register; optional. The backend
  // checks it against qa-service and rejects unknown / out-of-service / overdue gauges.
  const renderToolTagInput = (stageId: number, className = 'w-full') => (
    <div className={`relative ${className}`}>
      <Gauge size={12} className="absolute left-2 top-1/2 -translate-y-1/2 text-slate-400 pointer-events-none" />
      <input list={TOOL_TAG_LIST_ID} placeholder="Calibrated tool / gauge tag (optional)"
        className="w-full pl-6 pr-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs"
        value={getForm(stageId).calibratedToolTag}
        onChange={e => setForm(stageId, { calibratedToolTag: e.target.value })} />
    </div>
  );

  // Opens the controlled document linked on the routing operation (inventory document vault).
  const openControlledDocument = async (docId: number) => {
    try {
      const res = await api.get(`/inventory/documents/${docId}/download`, { responseType: 'blob' });
      const url = window.URL.createObjectURL(res.data);
      window.open(url, '_blank', 'noopener');
      setTimeout(() => window.URL.revokeObjectURL(url), 60_000);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Could not open the controlled document.'));
    }
  };

  const renderDigitalWorkInstructions = (stage: ProductionStageLog) => {
    const f = getForm(stage.id);
    const hasSpecs = stage.instructionsSnapshot || stage.drawingNumber || stage.cadFileRef || stage.cncProgramRef
      || stage.controlledDocumentId;
    const meas = stage.measurements || [];
    if (!hasSpecs && meas.length === 0) return null;
    return (
      <div className="p-2.5 bg-indigo-50/50 border border-indigo-100 rounded-xl space-y-2">
        {hasSpecs && (
          <div className="text-[11px] text-slate-700 space-y-1">
            <div className="flex flex-wrap gap-2 text-[10px] font-mono text-indigo-700">
              {stage.drawingNumber && <span>DWG: <b>{stage.drawingNumber}</b></span>}
              {stage.cadFileRef && <span>CAD: <b>{stage.cadFileRef}</b></span>}
              {stage.cncProgramRef && (
                <span>CNC: <b>{stage.cncProgramRef}</b>{stage.cncProgramRevision ? <> rev <b>{stage.cncProgramRevision}</b></> : null}</span>
              )}
              {stage.controlledDocumentId && (
                <button type="button" onClick={() => openControlledDocument(stage.controlledDocumentId!)}
                  className="underline font-bold hover:text-indigo-900">Open controlled document</button>
              )}
            </div>
            {stage.instructionsSnapshot && (
              <p className="whitespace-pre-wrap bg-white p-2 rounded-lg border border-indigo-100 text-[11px]">
                {stage.instructionsSnapshot}
              </p>
            )}
          </div>
        )}
        {meas.length > 0 && (
          <div className="space-y-1.5">
            <div className="text-[10px] font-black text-indigo-700 uppercase">
              Measured Values (Nominal ± Tol vs Actual)
            </div>
            {meas.map(m => {
              const raw = f.measurements?.[m.id] ?? (m.actualValue != null ? String(m.actualValue) : '');
              const val = raw !== '' ? Number(raw) : null;
              const min = m.nominalValue - m.toleranceMinus;
              const max = m.nominalValue + m.tolerancePlus;
              const ok = val != null && !Number.isNaN(val) ? (val >= min && val <= max) : null;
              return (
                <div key={m.id} className="flex items-center gap-2 bg-white px-2 py-1.5 rounded-lg border text-[11px]">
                  <span className="flex-1 font-semibold text-slate-700">
                    {m.critical && (
                      <span className="mr-1 px-1 py-0.5 rounded bg-rose-600 text-white text-[8px] font-black align-middle"
                        title="Critical: must be measured; out of tolerance blocks acceptance">CRITICAL</span>
                    )}
                    {m.paramName}: <span className="font-mono">{m.nominalValue} (+{m.tolerancePlus}/-{m.toleranceMinus}) {m.unit || ''}</span>
                  </span>
                  <input type="number" step="0.0001" placeholder="Actual" value={raw}
                    onChange={e => setForm(stage.id, {
                      measurements: { ...(f.measurements || {}), [m.id]: e.target.value },
                    })}
                    className="w-24 px-2 py-1 bg-slate-50 border rounded text-xs font-mono" />
                  {ok !== null && (
                    <span className={`px-1.5 py-0.5 rounded text-[9px] font-black ${ok ? 'bg-emerald-100 text-emerald-700' : 'bg-rose-100 text-rose-700'}`}>
                      {ok ? 'PASS' : 'OUT OF TOL'}
                    </span>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    );
  };

  // eDHR line under a stage: who signed it off (login) and which calibrated tool was used.
  const renderEdhr = (log: ProductionStageLog) => (log.operatorUsername || log.calibratedToolTag) ? (
    <span className="text-[8px] text-slate-400 font-bold text-center leading-tight">
      {log.operatorUsername && <>@{log.operatorUsername}</>}
      {log.operatorUsername && log.calibratedToolTag && ' · '}
      {log.calibratedToolTag && <span className="text-indigo-500">{log.calibratedToolTag}</span>}
    </span>
  ) : null;

  // Digital Traveler / eDHR — fetched fresh each time so it reflects the latest stages.
  const openTraveler = async () => {
    setGenealogyLoading(true);
    try {
      const res = await productionApi.get<ApiResponse<AsBuiltGenealogy>>(`/production/${order.id}/genealogy`);
      setGenealogy(res.data.data);
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'Failed to load the Digital Traveler');
    } finally {
      setGenealogyLoading(false);
    }
  };

  const renderStatusActions = () => {
    switch (order.status) {
      case ProductionOrderStatus.PLANNED:
        return (
          <button
            onClick={() => handleAction('Released', 'release')}
            disabled={loading}
            className="flex items-center gap-2 bg-blue-600 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-blue-700 transition shadow-lg shadow-blue-200 disabled:opacity-60"
          >
            <PlayCircle size={14} /> Release Order
          </button>
        );
      case ProductionOrderStatus.RELEASED:
        return (
          <button
            onClick={() => handleAction('Started', 'start')}
            disabled={loading}
            className="flex items-center gap-2 bg-amber-500 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-amber-600 transition shadow-lg shadow-amber-200 disabled:opacity-60"
          >
            <Activity size={14} /> Start Production
          </button>
        );
        case ProductionOrderStatus.IN_PRODUCTION:
        return (
          <div className="flex gap-2 items-end flex-wrap">
            <div className="flex flex-col gap-0.5">
              <label className="text-[9px] font-black text-slate-400 uppercase tracking-wide px-0.5">Produced Qty</label>
              <input type="number" min={0} value={qaProducedQty} onChange={e => setQaProducedQty(e.target.value)}
                placeholder="Produced qty"
                className="w-28 px-2 py-2 bg-white border border-slate-200 rounded-xl text-xs outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
            <div className="flex flex-col gap-0.5">
              <label className="text-[9px] font-black text-slate-400 uppercase tracking-wide px-0.5">Rejected Qty</label>
              <input type="number" min={0} value={qaRejectedQty} onChange={e => setQaRejectedQty(e.target.value)}
                placeholder="Rejected qty"
                className="w-28 px-2 py-2 bg-white border border-slate-200 rounded-xl text-xs outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
            <button
              onClick={() => {
                if (Number(qaProducedQty) <= 0){
                  toast.error('Enter the real produced quantity before sending to QA - it still shows the previous value (0) by default.');
                  return;
                }
                handleAction('Moved to QA', 'quality-check', {
                  producedQty: Number(qaProducedQty) || 0,
                  rejectedQty: Number(qaRejectedQty) || 0,
                });
              }}
              disabled={loading}
              className="flex items-center gap-2 bg-indigo-600 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-indigo-700 transition shadow-lg shadow-indigo-200 disabled:opacity-60"
              title="For orders with no BOM routing — skips the per-item operations flow"
            >
              <ClipboardCheck size={14} /> Send to QA (no routing)
            </button>
            <button
              onClick={() => handleAction('Put on Hold', 'hold', { reason: actionRemarks })}
              disabled={loading}
              className="flex items-center gap-2 bg-orange-500 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-orange-600 transition shadow-lg shadow-orange-200 disabled:opacity-60"
            >
              <PauseCircle size={14} /> Put on Hold
            </button>
          </div>
        );
        case ProductionOrderStatus.READY_FOR_ASSEMBLY:
        return (
          <button
            onClick={() => handleAction('Assembly Started', 'start-assembly')}
            disabled={loading}
            className="flex items-center gap-2 bg-teal-600 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-teal-700 transition shadow-lg shadow-teal-200 disabled:opacity-60"
          >
            <Boxes size={14} /> Start Final Assembly
          </button>
        );
      case ProductionOrderStatus.IN_ASSEMBLY:
        return (
          <div className="flex gap-2 items-end flex-wrap">
            <div className="flex flex-col gap-0.5">
              <label className="text-[9px] font-black text-slate-400 uppercase tracking-wide px-0.5">Produced Qty</label>
              <input type="number" min={0} value={qaProducedQty} onChange={e => setQaProducedQty(e.target.value)}
                placeholder="Produced qty"
                className="w-28 px-2 py-2 bg-white border border-slate-200 rounded-xl text-xs outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
            <div className="flex flex-col gap-0.5">
              <label className="text-[9px] font-black text-slate-400 uppercase tracking-wide px-0.5">Rejected Qty</label>
              <input type="number" min={0} value={qaRejectedQty} onChange={e => setQaRejectedQty(e.target.value)}
                placeholder="Rejected qty"
                className="w-28 px-2 py-2 bg-white border border-slate-200 rounded-xl text-xs outline-none focus:ring-2 focus:ring-indigo-500" />
            </div>
            <button
              onClick={() => {
                if(Number(qaProducedQty) <= 0) {
                  toast.error('Enter the real produced quantity before sending to QA - it still shows default (0)');
                  return;
                }
                handleAction('Moved to QA', 'quality-check', {
                  producedQty: Number(qaProducedQty) || 0,
                  rejectedQty: Number(qaRejectedQty) || 0,
                });
              }}
              disabled={loading}
              className="flex items-center gap-2 bg-indigo-600 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-indigo-700 transition shadow-lg shadow-indigo-200 disabled:opacity-60"
            >
              <ClipboardCheck size={14} /> Send to QA
            </button>
          </div>
        );
      case ProductionOrderStatus.QUALITY_CHECK:
        return order.outputPartId ? (
          <div className="flex gap-2 items-center flex-wrap">
            <select
              value={outputLocationCode}
              onChange={e => setOutputLocationCode(e.target.value)}
              className="px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-bold outline-none focus:ring-2 focus:ring-emerald-500"
            >
              <option value="">— Select warehouse location —</option>
              {locations.map(l => (
                <option key={l.id} value={l.code}>{l.code} — {l.name}</option>
              ))}
            </select>
            <button
              onClick={() => {
                if (!outputLocationCode) {
                  toast.error('Select which warehouse location the finished goods should be credited to.');
                  return;
                }
                handleAction('Completed', 'complete', { qualityPassed: true, outputLocationCode });
              }}
              disabled={loading}
              className="flex items-center gap-2 bg-emerald-600 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-emerald-700 transition shadow-lg shadow-emerald-200 disabled:opacity-60"
            >
              <CheckCircle2 size={14} /> Pass QA & Complete
            </button>
          </div>
        ) : (
          <div className="flex items-center gap-2 text-xs font-bold text-amber-700 bg-amber-50 border border-amber-200 rounded-xl px-3 py-2">
            <AlertTriangle size={14} />
            No Output Part set — close this and click Edit on the order to select the finished-goods
            Part before completing.
          </div>
        );
      case ProductionOrderStatus.ON_HOLD:
        return (
          <button
            onClick={() => handleAction('Resumed', 'start')}
            disabled={loading}
            className="flex items-center gap-2 bg-amber-500 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-amber-600 transition shadow-lg shadow-amber-200 disabled:opacity-60"
          >
            <PlayCircle size={14} /> Resume Production
          </button>
        );
      default:
        return null;
    }
  };

  // Order-level stages only (productionMaterialId null) — Final Assembly, plus any
  // legacy free-text entries added via the old generic "addStageLog" endpoint.
  const orderLevelStages = (order.stageLogs || []).filter(l => l.productionMaterialId == null);

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
      <div className="bg-white rounded-3xl shadow-2xl w-full max-w-4xl max-h-[90vh] overflow-hidden flex flex-col">

        {/* Header */}
        <div className="px-8 py-6 bg-slate-900 text-white flex items-start justify-between">
          <div>
            <div className="flex items-center gap-3 mb-1">
              <span className="font-mono text-indigo-400 font-black text-lg">{order.poNumber}</span>
              <span className={`px-2.5 py-0.5 rounded-full text-[10px] font-black border ${statusStyle[order.status]}`}>
                {order.status.replace(/_/g, ' ')}
              </span>
            </div>
            <h2 className="text-xl font-black">{order.productName}</h2>
            <div className="flex items-center gap-4 mt-2 flex-wrap">
              <span className="flex items-center gap-1 text-[11px] text-slate-400 font-bold">
                <Settings size={11} /> {order.productCode || 'N/A'}
              </span>
              <span className="flex items-center gap-1 text-[11px] text-slate-400 font-bold">
                <Users size={11} /> {order.assignedTeam || 'No Team Assigned'}
              </span>
              {order.woNumber && (
                <span className="flex items-center gap-1 text-[11px] text-slate-400 font-bold">
                  <Factory size={11} /> WO {order.woNumber}
                </span>
              )}
            </div>
          </div>
          <div className="flex items-center gap-1">
            {canViewGenealogy && (
              <button onClick={openTraveler} disabled={genealogyLoading} title="Digital Traveler / e-DHR (as-built record)"
                className="flex items-center gap-1.5 px-3 py-2 mr-1 bg-white/10 hover:bg-white/20 rounded-xl text-[11px] font-black text-white transition disabled:opacity-50">
                {genealogyLoading ? <Loader2 size={14} className="animate-spin" /> : <FileText size={14} />} e-DHR
              </button>
            )}
            {order.status !== ProductionOrderStatus.COMPLETED && order.status !== ProductionOrderStatus.CANCELLED && (
              <button onClick={() => onEdit(order)} title="Edit production order"
                className="p-2 hover:bg-white/10 rounded-xl transition text-slate-400 hover:text-white">
                <Edit3 size={18} />
              </button>
            )}
            {order.status !== ProductionOrderStatus.COMPLETED && order.status !== ProductionOrderStatus.CANCELLED && (
              <button onClick={() => onCancel(order)} title="Cancel production order"
                className="p-2 hover:bg-white/10 rounded-xl transition text-slate-400 hover:text-orange-400">
                <Ban size={18} />
              </button>
            )}
            {order.status !== ProductionOrderStatus.IN_PRODUCTION && (
              <button onClick={() => onDelete(order)} title="Delete production order"
                className="p-2 hover:bg-white/10 rounded-xl transition text-slate-400 hover:text-red-400">
                <Trash2 size={18} />
              </button>
            )}
            <button onClick={onClose} className="p-2 hover:bg-white/10 rounded-xl transition text-slate-400">
              <X size={20} />
            </button>
          </div>
        </div>

        {/* Ready for Final Assembly banner */}
        {order.status === ProductionOrderStatus.READY_FOR_ASSEMBLY && (
          <div className="px-8 py-3 bg-teal-50 border-b border-teal-100 flex items-center gap-2 text-teal-700">
            <Boxes size={16} />
            <p className="text-xs font-bold">Every BOM item has finished its routing — ready for final assembly.</p>
          </div>
        )}

        {/* Action Bar */}
        {(order.status !== ProductionOrderStatus.COMPLETED && order.status !== ProductionOrderStatus.CANCELLED) && (
          <div className="px-8 py-4 bg-slate-50 border-b border-slate-100 flex flex-col gap-2">
            <div className="flex items-center gap-3 flex-wrap">
              <span className="text-[10px] font-black text-slate-400 uppercase tracking-widest">Available Actions:</span>
              {renderStatusActions()}
              <input
                type="text"
                placeholder="Action notes..."
                className="ml-auto px-3 py-1.5 bg-white border border-slate-200 rounded-xl text-xs outline-none focus:ring-2 focus:ring-indigo-500 flex-1 max-w-[200px]"
                value={actionRemarks}
                onChange={e => setActionRemarks(e.target.value)}
              />
            </div>
            {(order.status === ProductionOrderStatus.IN_PRODUCTION || order.status === ProductionOrderStatus.IN_ASSEMBLY) && (
              <p className="text-[11px] text-slate-400 font-medium leading-relaxed">
                <strong className="text-slate-500">Produced / Rejected Qty</strong> is the count of finished{' '}
                <strong className="text-slate-500">{order.outputPartNumber || 'output-part'}</strong> units coming
                out of {order.status === ProductionOrderStatus.IN_ASSEMBLY ? 'final assembly' : 'this stage'} —
                it moves the order to QUALITY_CHECK and is separate from per-material scrap, which is recorded
                per routing step via the Good / Rework / Scrap fields under the "BOM &amp; Routing" tab.
              </p>
            )}
          </div>
        )}

        {/* Tabs */}
        <div className="flex border-b border-slate-100 px-8">
          {(['details', 'materials', 'stages', 'serials'] as const).map(tab => (
            <button
              key={tab}
              onClick={() => setActiveTab(tab)}
              className={`px-4 py-3.5 text-xs font-black uppercase tracking-wider transition border-b-2 -mb-px ${
                activeTab === tab
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-400 hover:text-slate-600'
              }`}
            >
              {tab === 'materials' ? 'BOM & Routing' : tab === 'serials' ? 'Serial Nos' : tab} {tab === 'materials' && `(${order.materials?.length || 0})`}
            </button>
          ))}
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto px-8 py-6">
          {activeTab === 'details' && (
            <div className="grid grid-cols-2 gap-4">
              {[
                { label: 'Planned Qty', value: order.plannedQuantity },
                { label: 'Produced Qty', value: order.producedQuantity },
                { label: 'Rejected Qty', value: order.rejectedQuantity },
                { label: 'Priority', value: order.priority },
                { label: 'Supervisor', value: order.supervisorName || '—' },
                { label: 'Production Line', value: order.productionLine || '—' },
                { label: 'Started At', value: order.actualStartDate ? new Date(order.actualStartDate).toLocaleString() : '—' },
                { label: 'Completed At', value: order.actualEndDate ? new Date(order.actualEndDate).toLocaleString() : '—' },
              ].map(item => (
                <div key={item.label} className="bg-slate-50 p-4 rounded-2xl border border-slate-100">
                  <p className="text-[10px] font-black text-slate-400 uppercase tracking-widest mb-1">{item.label}</p>
                  <p className="text-sm font-bold text-slate-800">{item.value}</p>
                </div>
              ))}
              {ncrs.filter(n => n.productionMaterialId == null).map(n => (
                <div key={n.id} className={`col-span-2 p-3 rounded-2xl border ${
                  n.status === 'RESOLVED' ? 'bg-emerald-50 border-emerald-200' : 'bg-amber-50 border-amber-200'
                }`}>
                  <div className="flex items-center gap-2">
                    <ShieldAlert size={14} className={`flex-shrink-0 ${n.status === 'RESOLVED' ? 'text-emerald-500' : 'text-amber-600'}`} />
                    <p className={`text-xs font-bold flex-1 ${n.status === 'RESOLVED' ? 'text-emerald-700' : 'text-amber-700'}`}>
                      {n.description || `Finished-goods reject: ${n.rejectedQuantity} units`}
                    </p>
                    <span className={`text-[9px] font-black uppercase px-1.5 py-0.5 rounded ${
                      n.status === 'RESOLVED' ? 'bg-emerald-100 text-emerald-700' : 'bg-amber-100 text-amber-700'
                    }`}>{n.status}</span>
                    {n.status === 'OPEN' && canResolveNcr && resolvingNcrId !== n.id && (
                      <button onClick={() => { setResolvingNcrId(n.id); setResolveRemarks(''); }}
                        className="text-[10px] font-black text-emerald-600 hover:text-emerald-700 uppercase px-2 py-1 bg-white border border-emerald-200 rounded-lg">
                        Resolve
                      </button>
                    )}
                  </div>
                  {n.status === 'RESOLVED' && n.resolvedBy && (
                    <p className="text-[10px] text-emerald-500 font-bold mt-1">Resolved by {n.resolvedBy}{n.resolutionRemarks ? ` — ${n.resolutionRemarks}` : ''}</p>
                  )}
                  {resolvingNcrId === n.id && (
                    <div className="mt-2 flex items-center gap-2">
                      <input placeholder="Resolution remarks (optional)" value={resolveRemarks}
                        onChange={e => setResolveRemarks(e.target.value)}
                        className="flex-1 px-2 py-1.5 bg-white border border-emerald-200 rounded-lg text-xs" />
                      <button disabled={ncrBusy === n.id} onClick={() => handleResolveNcr(n.id)}
                        className="px-3 py-1.5 bg-emerald-500 hover:bg-emerald-600 text-white text-[11px] font-black rounded-lg disabled:opacity-50">
                        {ncrBusy === n.id ? 'Resolving...' : 'Confirm'}
                      </button>
                      <button onClick={() => setResolvingNcrId(null)} className="text-slate-400 text-[11px] font-bold px-1">Cancel</button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}

          {activeTab === 'materials' && (
            <div className="space-y-5">
              {(order.materials?.length || 0) === 0 ? (
                <div className="text-center py-10 text-slate-300">
                  <Package size={40} className="mx-auto mb-2 opacity-20" />
                  <p className="text-xs font-bold uppercase tracking-widest">No materials linked</p>
                </div>
              ) : (
                order.materials.map(m => {
                  // Latest attempt per sequence, in sequence order — the real routing
                  // timeline for this one BOM line.
                  const allForMaterial = (order.stageLogs || [])
                    .filter(l => l.productionMaterialId === m.id)
                    .sort((a, b) => (a.sequenceNumber || 0) - (b.sequenceNumber || 0) || (a.attemptNumber || 0) - (b.attemptNumber || 0));
                  const bySequence = new Map<number, ProductionStageLog[]>();
                  allForMaterial.forEach(l => {
                    const seq = l.sequenceNumber || 0;
                    if (!bySequence.has(seq)) bySequence.set(seq, []);
                    bySequence.get(seq)!.push(l);
                  });
                  const sequences = Array.from(bySequence.keys()).sort((a, b) => a - b);
                  const materialNcrs = ncrs.filter(n => n.productionMaterialId === m.id);

                  // The one actionable stage right now: the latest attempt of the
                  // first non-COMPLETED sequence.
                  let actionable: ProductionStageLog | undefined;
                  for (const seq of sequences) {
                    const attempts = bySequence.get(seq)!;
                    const latest = attempts[attempts.length - 1];
                    if (latest.status !== 'COMPLETED') { actionable = latest; break; }
                  }

                  return (
                    <div key={m.id} className="bg-slate-50 rounded-2xl border border-slate-100 p-4">
                      <div className="flex items-center justify-between mb-3">
                        <div>
                          <p className="font-bold text-slate-800 text-sm flex items-center gap-2">
                            {m.partName}
                            {m.readyForAssembly && (
                              <span className="text-[9px] font-black uppercase text-emerald-600 bg-emerald-50 border border-emerald-200 px-1.5 py-0.5 rounded-full flex items-center gap-1">
                                <CheckCircle2 size={10} /> Ready for assembly
                              </span>
                            )}
                          </p>
                          <p className="text-[10px] text-slate-400 font-bold">
                            {m.partNumber ? `${m.partNumber} · ` : ''}Req: {m.quantityRequired} · Consumed: {m.quantityConsumed ?? 0} · Wasted: {m.quantityWasted ?? 0}
                          </p>
                          {(m.batchNumber || m.materialIssueNumber || m.serialNumbers || m.heatLotNumber) && (
                            <p className="text-[10px] text-slate-400 font-bold">
                              {m.batchNumber && <>Batch: <span className="text-slate-600">{m.batchNumber}</span></>}
                              {m.batchNumber && m.materialIssueNumber && ' · '}
                              {m.materialIssueNumber && <>Issue: <span className="text-slate-600">{m.materialIssueNumber}</span></>}
                              {m.heatLotNumber && <> · Heat/Lot: <span className="text-slate-600">{m.heatLotNumber}</span></>}
                              {m.serialNumbers && <> · Serials: <span className="text-sky-700 font-mono">{m.serialNumbers}</span></>}
                            </p>
                          )}
                        </div>
                        <span className="text-[10px] font-black px-2 py-1 bg-white border rounded-lg text-slate-600">{m.status}</span>
                      </div>

                      {/* Real inventory issuance — only for standalone orders (no Work Order),
                          which never get their materials physically issued anywhere else. */}
                      {!order.workOrderId && (m.quantityRequired - (m.quantityConsumed ?? 0)) > 0 && (
                        <div className="flex justify-end mb-3">
                          <button
                            onClick={() => setIssueMaterialId(m.id)}
                            disabled={!m.partId}
                            className="px-3 py-1.5 bg-blue-600 text-white text-[11px] font-black rounded-lg hover:bg-blue-700 transition shadow-lg shadow-blue-200 disabled:opacity-50"
                          >
                            Issue Material
                          </button>
                        </div>
                      )}

                      {sequences.length === 0 ? (
                        <p className="text-[11px] text-slate-400 italic">No routing generated yet — click "Start Production" to expand this BOM line's operations.</p>
                      ) : (
                        <div className="flex items-start gap-1 overflow-x-auto pb-1">
                          {sequences.map((seq, idx) => {
                            const attempts = bySequence.get(seq)!;
                            const latest = attempts[attempts.length - 1];
                            const isQA = latest.operationType === 'QA_INSPECTION';
                            const isSpecial = latest.operationType === 'SPECIAL_PROCESS';
                            return (
                              <React.Fragment key={seq}>
                                <div className="flex flex-col items-center gap-1 min-w-[96px]">
                                  <div className={`w-full text-center px-1.5 py-1 rounded-lg border text-[9px] font-black uppercase flex items-center justify-center gap-1 ${stageStatusStyle[latest.status]}`}>
                                    {isQA && <ShieldAlert size={10} />}
                                    {isSpecial && <span className="px-1 rounded bg-violet-600 text-white text-[7px]">SP</span>}
                                    {latest.riiRequired && <span className="px-1 rounded bg-rose-600 text-white text-[7px]">RII</span>}
                                    {latest.stageName}
                                  </div>
                                  <span className="text-[8px] text-slate-400 font-bold">
                                    {latest.status}{attempts.length > 1 ? ` · attempt ${latest.attemptNumber}` : ''}
                                  </span>
                                  {latest.status === 'COMPLETED' && (
                                    <span className='text-[8px] font-black text-center leading-tight'>
                                      {isQA ? (
                                        <>
                                          <span className='text-emreld-600'>Good {latest.quantityOut ?? 0}</span>
                                          {(latest.scrapCount ?? 0) > 0 && <span className='text-red-500'> . Scrap {latest.scrapCount}</span>}
                                        </>
                                      ) : (
                                        <span className='text-slate-500'>Produced {latest.quantityOut ?? 0} </span>
                                      )}
                                    </span>
                                  )}
                                  {isSpecial && latest.runBatchRef && (
                                    <span className="text-[8px] font-mono text-violet-700 bg-violet-50 px-1.5 py-0.5 rounded text-center">
                                      Run {latest.runBatchRef}{latest.witnessCouponResult ? ` · ${latest.witnessCouponResult}` : ''}
                                    </span>
                                  )}
                                  {latest.nadcapCertSnapshot && (
                                    <span className="text-[8px] font-mono text-emerald-700 text-center leading-tight">
                                      {latest.nadcapCertSnapshot}
                                    </span>
                                  )}
                                  {latest.riiInspectorUsername && (
                                    <span className="text-[8px] font-mono text-rose-700 bg-rose-50 px-1.5 py-0.5 rounded text-center leading-tight">
                                      RII: @{latest.riiInspectorUsername}{latest.riiInspectorBadge ? ` (${latest.riiInspectorBadge})` : ''}
                                    </span>
                                  )}
                                  {latest.status !== 'PENDING' && renderEdhr(latest)}
                                </div>
                                {idx < sequences.length - 1 && <ChevronRight size={14} className="text-slate-300 mt-2 shrink-0" />}
                              </React.Fragment>
                            );
                          })}
                        </div>
                      )}

                      {materialNcrs.length > 0 && (
                        <div className="mt-2 flex flex-wrap gap-1.5">
                          {materialNcrs.map(n => (
                            <div key={n.id} className="flex flex-col gap-1">
                              <span
                                className={`text-[9px] font-black uppercase px-2 py-1 rounded-lg border flex items-center gap-1 w-fit ${
                                  n.status === 'RESOLVED'
                                    ? 'bg-emerald-50 text-emerald-600 border-emerald-200'
                                    : n.disposition === 'SCRAP' ? 'bg-red-50 text-red-600 border-red-200' : 'bg-amber-50 text-amber-700 border-amber-200'
                                }`}>
                                <ShieldAlert size={10} /> {n.disposition}: {n.rejectedQuantity} ({n.stageName}) · {n.status}
                                {n.status === 'OPEN' && canResolveNcr && resolvingNcrId !== n.id && (
                                  <button onClick={() => { setResolvingNcrId(n.id); setResolveRemarks(''); }}
                                    className="ml-1 underline hover:no-underline">Resolve</button>
                                )}
                              </span>
                              {resolvingNcrId === n.id && (
                                <div className="flex items-center gap-1.5">
                                  <input placeholder="Remarks (optional)" value={resolveRemarks}
                                    onChange={e => setResolveRemarks(e.target.value)}
                                    className="px-2 py-1 bg-white border border-emerald-200 rounded-lg text-[10px] w-32" />
                                  <button disabled={ncrBusy === n.id} onClick={() => handleResolveNcr(n.id)}
                                    className="px-2 py-1 bg-emerald-500 hover:bg-emerald-600 text-white text-[9px] font-black rounded-lg disabled:opacity-50">
                                    {ncrBusy === n.id ? '...' : 'Confirm'}
                                  </button>
                                  <button onClick={() => setResolvingNcrId(null)} className="text-slate-400 text-[9px] font-bold">Cancel</button>
                                </div>
                              )}
                            </div>
                          ))}
                        </div>
                      )}

                      {/* Inline action for the current stage */}
                      {actionable && (
                        <div className="mt-3 pt-3 border-t border-slate-200">
                          {actionable.status === 'PENDING' && (
                            openStageId === actionable.id ? (
                              <div className="flex items-center gap-2 flex-wrap">
                                <select className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs flex-1 min-w-[140px]"
                                  value={getForm(actionable.id).machineId}
                                  onChange={e => setForm(actionable!.id, { machineId: e.target.value })}>
                                  <option value="">— Machine —</option>
                                  {machines.map(mm => <option key={mm.id} value={mm.id}>{mm.machineCode} — {mm.name}</option>)}
                                </select>
                                <select className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs flex-1 min-w-[140px]"
                                  value={getForm(actionable.id).employeeId}
                                  onChange={e => setForm(actionable!.id, { employeeId: e.target.value })}>
                                  <option value="">— Employee —</option>
                                  {employees.map(e => <option key={e.id} value={e.id}>{e.name}{e.designation ? ` (${e.designation})` : ''}</option>)}
                                </select>
                                {renderToolTagInput(actionable.id, 'flex-1 min-w-[180px]')}
                                <button disabled={stageBusy === actionable.id}
                                  onClick={() => handleStartStage(m.id, actionable!)}
                                  className="flex items-center gap-1 bg-amber-500 hover:bg-amber-600 text-white px-3 py-1.5 rounded-lg text-[11px] font-bold">
                                  {stageBusy === actionable.id ? <Loader2 size={12} className="animate-spin" /> : <PlayCircle size={12} />} Start
                                </button>
                                <button onClick={() => setOpenStageId(null)} className="text-slate-400 text-[11px] font-bold px-2">Cancel</button>
                              </div>
                            ) : (
                              <button onClick={() => openStartForm(actionable!, m)}
                                className="flex items-center gap-1.5 bg-amber-500 hover:bg-amber-600 text-white px-3 py-1.5 rounded-lg text-[11px] font-bold">
                                <PlayCircle size={12} /> Start {actionable.stageName}
                              </button>
                            )
                          )}
                          {actionable.status === 'IN_PROGRESS' && actionable.operationType === 'QA_INSPECTION' && (
                            openStageId === actionable.id ? (
                              <div className="space-y-2 bg-white p-3 rounded-xl border border-slate-200">
                                <p className="text-[10px] font-black text-indigo-500 uppercase flex items-center gap-1">
                                  <ShieldAlert size={11} /> QA Inspection · Quantity In: {actionable.quantityIn}
                                </p>
                                <div className="grid grid-cols-3 gap-2">
                                  <div>
                                    <label className="text-[9px] font-bold text-slate-400 uppercase">Good</label>
                                    <input type="number" placeholder="Good" className="w-full px-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs"
                                      value={getForm(actionable.id).quantityGood}
                                      onChange={e => setForm(actionable!.id, { quantityGood: e.target.value })} />
                                  </div>
                                  <div>
                                    <label className="text-[9px] font-bold text-amber-500 uppercase">Rework</label>
                                    <input type="number" placeholder="Rework" className="w-full px-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs"
                                      value={getForm(actionable.id).quantityRework}
                                      onChange={e => setForm(actionable!.id, { quantityRework: e.target.value })} />
                                  </div>
                                  <div>
                                    <label className="text-[9px] font-bold text-red-500 uppercase">Scrap</label>
                                    <input type="number" placeholder="Scrap" className="w-full px-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs"
                                      value={getForm(actionable.id).quantityScrap}
                                      onChange={e => setForm(actionable!.id, { quantityScrap: e.target.value })} />
                                  </div>
                                </div>
                                <div>
                                  <label className="text-[9px] font-bold text-slate-400 uppercase">Inspected by (you)</label>
                                  <input readOnly
                                    title="Inspection sign-off is recorded as the logged-in user"
                                    className="w-full px-2 py-1.5 bg-slate-100 border border-slate-200 rounded-lg text-xs text-slate-600 cursor-not-allowed"
                                    value={currentInspectorLabel} />
                                </div>
                                {renderDigitalWorkInstructions(actionable)}
                                {renderToolTagInput(actionable.id)}
                                {actionable.riiRequired && Number(getForm(actionable.id).quantityGood || 0) > 0 && renderRiiSignOffBox(actionable)}
                                <input placeholder="Remarks (reason for rework/scrap, if any)" className="w-full px-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs"
                                  value={getForm(actionable.id).remarks}
                                  onChange={e => setForm(actionable!.id, { remarks: e.target.value })} />
                                <div className="flex gap-2">
                                  <button disabled={stageBusy === actionable.id}
                                    onClick={() => handleCompleteInspectionStage(m.id, actionable!)}
                                    className="flex items-center gap-1.5 bg-emerald-600 hover:bg-emerald-700 text-white px-3 py-1.5 rounded-lg text-[11px] font-bold">
                                    {stageBusy === actionable.id ? <Loader2 size={12} className="animate-spin" /> : <CheckCircle2 size={12} />} Complete Inspection
                                  </button>
                                  <button onClick={() => setOpenStageId(null)} className="text-slate-400 text-[11px] font-bold px-2">Cancel</button>
                                </div>
                              </div>
                            ) : (
                              <button onClick={() => setOpenStageId(actionable!.id)}
                                className="flex items-center gap-1.5 bg-indigo-600 hover:bg-indigo-700 text-white px-3 py-1.5 rounded-lg text-[11px] font-bold">
                                <ShieldAlert size={12} /> Complete Inspection: {actionable.stageName}
                              </button>
                            )
                          )}
                          {actionable.status === 'IN_PROGRESS' && actionable.operationType !== 'QA_INSPECTION' && (
                            openStageId === actionable.id ? (
                              <div className="space-y-2 bg-white p-3 rounded-xl border border-slate-200">
                                {(() => {
                                  const f = getForm(actionable!.id);
                                  const isSpecial = actionable!.operationType === 'SPECIAL_PROCESS';
                                  const isCouponFail = isSpecial && f.witnessCouponResult === 'FAIL';
                                  return (
                                    <>
                                      <div className="flex items-center justify-between">
                                        <p className="text-[10px] font-black text-slate-500 uppercase">
                                          {isSpecial ? `NADCAP Special Process (${actionable!.specialProcessType || 'PROCESS'}) · ` : ''}
                                          Quantity In: {actionable!.quantityIn}
                                        </p>
                                        {actionable!.acceptanceSpec && (
                                          <span className="text-[10px] font-mono font-bold text-violet-700 bg-violet-50 px-2 py-0.5 rounded">
                                            Spec: {actionable!.acceptanceSpec}
                                          </span>
                                        )}
                                      </div>
                                      {actionable!.nadcapCertSnapshot && (
                                        <div className="text-[10px] font-mono text-emerald-700 bg-emerald-50 border border-emerald-200 px-2.5 py-1 rounded-lg">
                                          NADCAP Gate Verified: <b>{actionable!.nadcapCertSnapshot}</b>
                                        </div>
                                      )}
                                      {isSpecial && (
                                        <div className="p-2.5 bg-violet-50/70 border border-violet-200 rounded-xl space-y-2">
                                          <div className="text-[10px] font-black text-violet-700 uppercase">
                                            Special Process Run Log (Furnace / Autoclave / NDT)
                                          </div>
                                          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                                            <input placeholder="Run / Lot # * (e.g. HT-2026-09)"
                                              value={f.runBatchRef}
                                              onChange={e => setForm(actionable!.id, { runBatchRef: e.target.value })}
                                              className="px-2 py-1.5 bg-white border border-violet-300 rounded-lg text-xs font-mono" />
                                            <input type="number" step="0.1" placeholder="Temp (°C)"
                                              value={f.temperatureC}
                                              onChange={e => setForm(actionable!.id, { temperatureC: e.target.value })}
                                              className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                                            <input type="number" step="0.01" placeholder="Pressure (bar)"
                                              value={f.pressureBar}
                                              onChange={e => setForm(actionable!.id, { pressureBar: e.target.value })}
                                              className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                                            <input type="number" placeholder="Soak (mins)"
                                              value={f.soakDurationMinutes}
                                              onChange={e => setForm(actionable!.id, { soakDurationMinutes: e.target.value })}
                                              className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                                            <input placeholder="NDT Method (if NDT)"
                                              value={f.ndtMethod}
                                              onChange={e => setForm(actionable!.id, { ndtMethod: e.target.value })}
                                              className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs" />
                                            <input placeholder="Witness Coupon Ref #"
                                              value={f.witnessCouponRef}
                                              onChange={e => setForm(actionable!.id, { witnessCouponRef: e.target.value })}
                                              className="px-2 py-1.5 bg-white border border-slate-200 rounded-lg text-xs font-mono" />
                                          </div>
                                          <div className="flex items-center gap-2 flex-wrap">
                                            <span className="text-[10px] font-black text-violet-700 uppercase">
                                              Witness Coupon{actionable!.witnessCouponRequired ? ' *' : ''}:
                                            </span>
                                            {(['PASS', 'FAIL', 'NOT_APPLICABLE'] as const)
                                              .filter(opt => !(actionable!.witnessCouponRequired && opt === 'NOT_APPLICABLE'))
                                              .map(opt => (
                                                <button key={opt} type="button"
                                                  onClick={() => setForm(actionable!.id, {
                                                    witnessCouponResult: opt,
                                                    ...(opt === 'FAIL' ? { quantityProduced: '0' } : {}),
                                                  })}
                                                  className={`px-2.5 py-1 rounded-lg text-[10px] font-black border ${
                                                    f.witnessCouponResult === opt
                                                      ? (opt === 'FAIL' ? 'bg-red-600 text-white border-red-600'
                                                          : opt === 'PASS' ? 'bg-emerald-600 text-white border-emerald-600'
                                                          : 'bg-slate-700 text-white border-slate-700')
                                                      : 'bg-white text-slate-600 border-slate-200'
                                                  }`}>
                                                  {opt === 'NOT_APPLICABLE' ? 'N/A' : opt}
                                                </button>
                                              ))}
                                          </div>
                                          {isCouponFail && (
                                            <p className="text-[10px] font-bold text-red-600">
                                              Witness coupon FAILED — submitting will mark this stage FAILED (0 output), raise a Shop-Floor NCR (REWORK), and queue an automatic redo attempt.
                                            </p>
                                          )}
                                        </div>
                                      )}
                                      <div>
                                        <label className="text-[9px] font-bold text-slate-400 uppercase">Quantity Produced</label>
                                        <input type="number" disabled={isCouponFail} placeholder="Qty produced"
                                          className="w-full px-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs disabled:opacity-50"
                                          value={isCouponFail ? '0' : f.quantityProduced}
                                          onChange={e => setForm(actionable!.id, { quantityProduced: e.target.value })} />
                                      </div>
                                      {renderDigitalWorkInstructions(actionable!)}
                                      {renderToolTagInput(actionable!.id)}
                                      {actionable!.riiRequired && !isCouponFail && renderRiiSignOffBox(actionable!)}
                                      <input placeholder={isCouponFail ? 'Remarks (deviation / coupon failure details)' : 'Remarks'}
                                        className="w-full px-2 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs"
                                        value={f.remarks}
                                        onChange={e => setForm(actionable!.id, { remarks: e.target.value })} />
                                      <div className="flex gap-2">
                                        <button disabled={stageBusy === actionable!.id}
                                          onClick={() => handleCompleteProductionStage(m.id, actionable!)}
                                          className={`flex items-center gap-1.5 text-white px-3 py-1.5 rounded-lg text-[11px] font-bold ${
                                            isCouponFail ? 'bg-red-600 hover:bg-red-700' : 'bg-emerald-600 hover:bg-emerald-700'
                                          }`}>
                                          {stageBusy === actionable!.id ? <Loader2 size={12} className="animate-spin" /> : <CheckCircle2 size={12} />}
                                          {isCouponFail ? 'Record Coupon FAIL & NCR' : 'Complete Stage'}
                                        </button>
                                        <button onClick={() => setOpenStageId(null)} className="text-slate-400 text-[11px] font-bold px-2">Cancel</button>
                                      </div>
                                    </>
                                  );
                                })()}
                              </div>
                            ) : (
                              <button onClick={() => setOpenStageId(actionable!.id)}
                                className={`flex items-center gap-1.5 text-white px-3 py-1.5 rounded-lg text-[11px] font-bold ${
                                  actionable.operationType === 'SPECIAL_PROCESS'
                                    ? 'bg-violet-600 hover:bg-violet-700'
                                    : 'bg-indigo-600 hover:bg-indigo-700'
                                }`}>
                                <Wrench size={12} /> Complete {actionable.stageName}
                              </button>
                            )
                          )}
                        </div>
                      )}
                    </div>
                  );
                })
              )}
            </div>
          )}

          {activeTab === 'stages' && (
            <div className="space-y-4">
              {orderLevelStages.length === 0 ? (
                <div className="text-center py-10 text-slate-300">
                  <History size={40} className="mx-auto mb-2 opacity-20" />
                  <p className="text-xs font-bold uppercase tracking-widest">No order-level stage logs recorded</p>
                  <p className="text-[10px] mt-1">Per-BOM-line routing stages are on the "BOM & Routing" tab.</p>
                </div>
              ) : (
                orderLevelStages.map((log, i) => (
                  <div key={log.id} className="flex gap-4">
                    <div className="flex flex-col items-center">
                      <div className="w-6 h-6 rounded-full bg-indigo-100 text-indigo-600 flex items-center justify-center text-[10px] font-black">
                        {i + 1}
                      </div>
                      {i < orderLevelStages.length - 1 && <div className="w-px flex-1 bg-slate-100 my-1" />}
                    </div>
                    <div className="flex-1 bg-slate-50 p-3 rounded-2xl border border-slate-100">
                      <div className="flex items-center justify-between mb-1">
                        <p className="text-xs font-black text-slate-800">{log.stageName}</p>
                        <span className="text-[10px] font-bold text-slate-400">
                          {log.startedAt ? new Date(log.startedAt).toLocaleString() : new Date(log.loggedAt).toLocaleString()}
                        </span>
                      </div>
                      <p className="text-[10px] text-slate-500">{log.remarks || 'No remarks'}</p>
                      <div className="mt-1 flex gap-2">
                         <span className="text-[9px] font-black uppercase text-indigo-500 bg-indigo-50 px-1.5 py-0.5 rounded">Status: {log.status}</span>
                         {log.operatorName && <span className="text-[9px] font-black uppercase text-slate-400">By: {log.operatorName}</span>}
                         {log.operatorUsername && <span className="text-[9px] font-black text-slate-400">@{log.operatorUsername}</span>}
                         {log.calibratedToolTag && <span className="text-[9px] font-black uppercase text-indigo-500 bg-indigo-50 px-1.5 py-0.5 rounded">Tool: {log.calibratedToolTag}</span>}
                         {log.status === 'COMPLETED' && log.stageName === 'Final Assembly' && (
                          <>
                            <span className='text-[9px] font-black uppercase text-emreld-600 bg-emreld-50 px-1.5 py-0.5 rounded'>Produced: {order.producedQuantity ?? 0}</span>
                            {(order.rejectedQuantity ?? 0) > 0 && (
                              <span className='text-[9px] font-black uppercase text-red-500 bg-red-50 px-1.5 py-0.5 rounded'>Rejected: {order.rejectedQuantity}</span>
                            )}
                          </>
                         )}
                      </div>
                    </div>
                  </div>
                ))
              )}
            </div>
          )}

          {activeTab === 'serials' && (
            <div className="space-y-3">
              {serialsLoading ? (
                <div className="flex justify-center py-10 text-slate-300"><Loader2 size={24} className="animate-spin" /></div>
              ) : serialUnits.length === 0 ? (
                <div className="text-center py-10 text-slate-300">
                  <Hash size={40} className="mx-auto mb-2 opacity-20" />
                  <p className="text-xs font-bold uppercase tracking-widest">No serialized units</p>
                  <p className="text-[10px] mt-1">Serial numbers are assigned when the order is completed with QA passed.</p>
                </div>
              ) : (
                <>
                  <p className="text-[10px] font-black text-slate-400 uppercase tracking-widest">
                    {serialUnits.length} unit{serialUnits.length === 1 ? '' : 's'} · genealogy: materials &amp; batches on "BOM &amp; Routing", operators &amp; tools on each stage
                  </p>
                  <div className="overflow-x-auto rounded-2xl border border-slate-100">
                    <table className="w-full text-xs">
                      <thead className="bg-slate-50 text-[10px] font-black uppercase text-slate-400">
                        <tr>
                          <th className="text-left px-3 py-2">Serial No</th>
                          <th className="text-left px-3 py-2">Part</th>
                          <th className="text-left px-3 py-2">Batch</th>
                          <th className="text-left px-3 py-2">Status</th>
                          <th className="text-left px-3 py-2">Built By</th>
                          <th className="text-left px-3 py-2">Built At</th>
                          <th className="text-right px-3 py-2">Genealogy</th>
                        </tr>
                      </thead>
                      <tbody>
                        {serialUnits.map(u => (
                          <tr key={u.id} className="border-t border-slate-100">
                            <td className="px-3 py-2 font-mono font-bold text-slate-800">{u.serialNumber}</td>
                            <td className="px-3 py-2 text-slate-600">{u.partNumber || '—'}</td>
                            <td className="px-3 py-2 text-slate-600">{u.outputBatchNumber || '—'}</td>
                            <td className="px-3 py-2">
                              <span className="text-[9px] font-black uppercase px-1.5 py-0.5 rounded bg-emerald-50 text-emerald-700 border border-emerald-200">{u.status}</span>
                            </td>
                            <td className="px-3 py-2 text-slate-600">{u.builtBy || '—'}</td>
                            <td className="px-3 py-2 text-slate-500">{new Date(u.builtAt).toLocaleString()}</td>
                            <td className="px-3 py-2 text-right">
                              <div className="flex justify-end gap-1.5">
                                <button
                                  type="button"
                                  disabled={treeLoading}
                                  onClick={async () => {
                                    setTreeLoading(true);
                                    try {
                                      const res = await productionApi.get<ApiResponse<GenealogyNode>>(
                                        `/production/serial/${encodeURIComponent(u.serialNumber)}/genealogy-tree`
                                      );
                                      setTreeModalRoot(res.data.data);
                                    } catch (err: any) {
                                      toast.error(apiErrorMessage(err, 'Failed to load genealogy tree'));
                                    } finally {
                                      setTreeLoading(false);
                                    }
                                  }}
                                  className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-indigo-50 text-indigo-700 hover:bg-indigo-100 text-[10px] font-black"
                                >
                                  <GitBranch size={11} /> Genealogy Tree
                                </button>
                                <button
                                  type="button"
                                  onClick={async () => {
                                    setLinkModalSerial(u.serialNumber);
                                    try {
                                      const gRes = await productionApi.get<ApiResponse<AsBuiltGenealogy>>(
                                        `/production/serial/${encodeURIComponent(u.serialNumber)}/genealogy`
                                      );
                                      const existingLinks = gRes.data.data.genealogyLinks || [];
                                      if (existingLinks.length > 0) {
                                        setLinkDraftRows(existingLinks.map(l => ({
                                          materialId: l.childMaterialId ?? '',
                                          childSerialNumber: l.childSerialNumber || '',
                                          childBatchNumber: l.childBatchNumber || '',
                                          heatLotNumber: l.heatLotNumber || '',
                                          quantityUsed: l.quantityUsed ?? 1,
                                        })));
                                      } else {
                                        setLinkDraftRows(order.materials.map(m => ({
                                          materialId: m.id,
                                          childSerialNumber: '',
                                          childBatchNumber: m.batchNumber || '',
                                          heatLotNumber: m.heatLotNumber || '',
                                          quantityUsed: 1,
                                        })));
                                      }
                                    } catch {
                                      setLinkDraftRows([]);
                                    }
                                  }}
                                  className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-slate-100 text-slate-700 hover:bg-slate-200 text-[10px] font-black"
                                >
                                  <Link2 size={11} /> Link Children
                                </button>
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </>
              )}
            </div>
          )}
        </div>

        <datalist id={TOOL_TAG_LIST_ID}>
          {calibratedTools.map(eq => (
            <option key={eq.id} value={eq.assetTag}>
              {eq.name}{eq.nextCalibrationDueAt ? ` — cal due ${new Date(eq.nextCalibrationDueAt).toLocaleDateString()}` : ''}
            </option>
          ))}
        </datalist>

        {/* Footer */}
        <div className="px-8 py-5 border-t border-slate-100 flex justify-end">
           <button
            onClick={onClose}
            className="px-8 py-2.5 bg-slate-900 text-white text-sm font-black rounded-2xl hover:bg-slate-800 transition shadow-lg"
          >
            Close
          </button>
        </div>
      </div>

      <ReceiptModal
        isOpen={!!genealogy}
        onClose={() => setGenealogy(null)}
        title="Digital Traveler / e-DHR"
        documentNumber={order.poNumber}
        plain
      >
        {genealogy && <DigitalTravelerDocument genealogy={genealogy} machines={machines} employees={employees} />}
      </ReceiptModal>

      <IssueMaterialPickerModal
        isOpen={!!issueMaterialId}
        onClose={() => setIssueMaterialId(null)}
        part={issueMaterialLine ? partsByPartId[issueMaterialLine.partId] || null : null}
        suggestedQuantity={issueMaterialLine ? issueMaterialLine.quantityRequired - (issueMaterialLine.quantityConsumed ?? 0) : 0}
        issuedBy={user?.username}
        onIssued={handleMaterialIssued}
      />

      {treeModalRoot && (
        <div className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
          <div className="bg-white rounded-3xl shadow-2xl w-full max-w-3xl max-h-[85vh] flex flex-col border border-slate-200">
            <div className="px-6 py-4 border-b flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <GitBranch className="text-indigo-600" size={18} />
                <div>
                  <h3 className="text-sm font-black text-slate-900">Serial Genealogy Tree</h3>
                  <p className="text-[11px] font-mono text-slate-500">{treeModalRoot.serialNumber} · {treeModalRoot.partNumber || treeModalRoot.partName}</p>
                </div>
              </div>
              <button onClick={() => setTreeModalRoot(null)} className="p-1.5 text-slate-400 hover:text-slate-700 rounded-lg"><X size={18} /></button>
            </div>
            <div className="p-6 overflow-y-auto flex-1 space-y-2">
              {(() => {
                const renderNode = (node: GenealogyNode, depth: number): React.ReactNode => (
                  <div key={`${depth}-${node.serialNumber || node.batchNumber || node.partNumber}`} style={{ marginLeft: `${depth * 20}px` }}
                    className="border border-slate-200 rounded-xl p-3 bg-slate-50/70 space-y-1.5">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className={`px-2 py-0.5 rounded text-[9px] font-black uppercase ${
                          node.nodeType === 'ASSEMBLY'
                            ? 'bg-indigo-100 text-indigo-700'
                            : node.nodeType === 'SERIAL_COMPONENT'
                              ? 'bg-sky-100 text-sky-700'
                              : 'bg-amber-100 text-amber-800'
                        }`}>
                          {node.nodeType}
                        </span>
                        {node.serialNumber && <span className="font-mono text-xs font-black text-slate-900">{node.serialNumber}</span>}
                        <span className="text-xs font-bold text-slate-700">{node.partNumber ? `${node.partNumber} · ` : ''}{node.partName || '—'}</span>
                      </div>
                      {node.quantityUsed != null && <span className="text-[10px] font-bold text-slate-500">Qty: {node.quantityUsed}</span>}
                    </div>
                    <div className="flex flex-wrap gap-3 text-[10px] text-slate-500 font-mono">
                      {node.batchNumber && <span>Batch: <b>{node.batchNumber}</b></span>}
                      {node.heatLotNumber && <span>Heat/Lot: <b>{node.heatLotNumber}</b></span>}
                      {node.materialIssueNumber && <span>Issue: <b>{node.materialIssueNumber}</b></span>}
                      {node.sourcePoNumber && <span>PO: <b>{node.sourcePoNumber}</b></span>}
                      {node.builtBy && <span>Built by: <b>{node.builtBy}</b></span>}
                    </div>
                    {node.children && node.children.length > 0 && (
                      <div className="pt-1.5 space-y-1.5">{node.children.map(ch => renderNode(ch, depth + 1))}</div>
                    )}
                  </div>
                );
                return renderNode(treeModalRoot, 0);
              })()}
            </div>
          </div>
        </div>
      )}

      {linkModalSerial && (
        <div className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-900/60 backdrop-blur-sm p-4">
          <div className="bg-white rounded-3xl shadow-2xl w-full max-w-2xl max-h-[85vh] flex flex-col border border-slate-200">
            <div className="px-6 py-4 border-b flex items-center justify-between">
              <div>
                <h3 className="text-sm font-black text-slate-900">Link Child Serials / Heat-Lots</h3>
                <p className="text-[11px] font-mono text-slate-500">Parent Serial: {linkModalSerial}</p>
              </div>
              <button onClick={() => setLinkModalSerial(null)} className="p-1.5 text-slate-400 hover:text-slate-700 rounded-lg"><X size={18} /></button>
            </div>
            <div className="p-5 overflow-y-auto flex-1 space-y-3">
              {linkDraftRows.map((row, idx) => (
                <div key={idx} className="grid grid-cols-12 gap-2 items-center bg-slate-50 p-2.5 rounded-xl border border-slate-200 text-xs">
                  <select className="col-span-4 px-2 py-1.5 bg-white border rounded-lg"
                    value={row.materialId}
                    onChange={e => {
                      const mid = e.target.value ? Number(e.target.value) : '';
                      const mat = order.materials.find(m => m.id === mid);
                      setLinkDraftRows(prev => prev.map((r, i) => i === idx ? {
                        ...r,
                        materialId: mid,
                        childBatchNumber: mat?.batchNumber || r.childBatchNumber,
                        heatLotNumber: mat?.heatLotNumber || r.heatLotNumber,
                      } : r));
                    }}>
                    <option value="">— BOM Material —</option>
                    {order.materials.map(m => <option key={m.id} value={m.id}>{m.partNumber || m.partName}</option>)}
                  </select>
                  <input placeholder="Child Serial (optional)" className="col-span-3 px-2 py-1.5 bg-white border rounded-lg font-mono"
                    value={row.childSerialNumber}
                    onChange={e => setLinkDraftRows(prev => prev.map((r, i) => i === idx ? { ...r, childSerialNumber: e.target.value } : r))} />
                  <input placeholder="Batch" className="col-span-2 px-2 py-1.5 bg-white border rounded-lg font-mono"
                    value={row.childBatchNumber}
                    onChange={e => setLinkDraftRows(prev => prev.map((r, i) => i === idx ? { ...r, childBatchNumber: e.target.value } : r))} />
                  <input placeholder="Heat/Lot" className="col-span-2 px-2 py-1.5 bg-white border rounded-lg font-mono"
                    value={row.heatLotNumber}
                    onChange={e => setLinkDraftRows(prev => prev.map((r, i) => i === idx ? { ...r, heatLotNumber: e.target.value } : r))} />
                  <button type="button" onClick={() => setLinkDraftRows(prev => prev.filter((_, i) => i !== idx))}
                    className="col-span-1 text-slate-400 hover:text-red-500 flex justify-center"><Trash2 size={14} /></button>
                </div>
              ))}
              <button type="button"
                onClick={() => setLinkDraftRows(prev => [...prev, { materialId: '', childSerialNumber: '', childBatchNumber: '', heatLotNumber: '', quantityUsed: 1 }])}
                className="text-xs font-bold text-indigo-600 hover:underline">
                + Add Child Link Row
              </button>
            </div>
            <div className="px-6 py-4 border-t flex justify-end gap-2">
              <button type="button" onClick={() => setLinkModalSerial(null)} className="px-4 py-2 text-xs font-bold text-slate-500">Cancel</button>
              <button type="button" disabled={linkSaving}
                onClick={async () => {
                  setLinkSaving(true);
                  try {
                    await productionApi.post(
                      `/production/${order.id}/serial-units/${encodeURIComponent(linkModalSerial)}/link-children`,
                      {
                        children: linkDraftRows
                          .filter(r => r.materialId !== '' || r.childSerialNumber.trim() || r.childBatchNumber.trim())
                          .map(r => ({
                            materialId: r.materialId === '' ? null : r.materialId,
                            childSerialNumber: r.childSerialNumber.trim() || null,
                            childBatchNumber: r.childBatchNumber.trim() || null,
                            heatLotNumber: r.heatLotNumber.trim() || null,
                            quantityUsed: r.quantityUsed || 1,
                          })),
                      }
                    );
                    toast.success(`Genealogy links saved for ${linkModalSerial}.`);
                    setLinkModalSerial(null);
                    onSuccess();
                  } catch (err: any) {
                    toast.error(apiErrorMessage(err, 'Failed to save child links'));
                  } finally {
                    setLinkSaving(false);
                  }
                }}
                className="px-5 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-black disabled:opacity-50">
                {linkSaving ? 'Saving...' : 'Save Links'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
