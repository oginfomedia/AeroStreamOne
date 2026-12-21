import React, { useEffect, useState } from 'react';
import api from '../api/axios';
import procurementApi from '../api/procurementAxios';
import { X, Package, MapPin, Hash, ChevronRight, CheckCircle, CalendarClock } from 'lucide-react';
import { ApiResponse, Part, Location, ProcurementType, PROCUREMENT_TYPE_OPTIONS } from '../types/inventory';
import { Supplier } from '../types/procurement';
import toast from 'react-hot-toast';
import { apiErrorMessage } from '../utils/apiError';
import { useAuth } from '../context/AuthContext';
import { CAN_VIEW_SUPPLIERS, hasAnyRole } from '../utils/permissions';
import { numVal, parseNum } from '../utils/numberInput';
import { parseSerialInput } from '../utils/serialInput';

interface Props {
  isOpen: boolean;
  onClose: () => void;
  onSuccess: (part?: Part | null) => void;
}

type Step = 'master' | 'stock';

export const AddPartModal = ({ isOpen, onClose, onSuccess }: Props) => {
  const [step, setStep] = useState<Step>('master');
  const [createdPart, setCreatedPart] = useState<Part | null>(null);

  const [masterData, setMasterData] = useState({
    name: '',
    serialNumber: '',
    partType: '',
    procurementType: 'BUY' as ProcurementType,
    criticality: 'MEDIUM',
    reorderLevel: '' as number | '',
    minStock: 0,
    maxStock: 0,
    safetyStock: 0,
    leadTimeDays: 0,
    batchRequired: true,
    serialRequired: false,
    expiryTracking: false,
    qcRequired: true,
    lifeLimited: false,
    lifeLimitHours: '' as number | '',
    lifeLimitCycles: '' as number | '',
    lifeLimitDays: '' as number | '',
    outTimeTracked: false,
    maxOutTimeMinutes: '' as number | '',
    storageTempRange: '',
    shelfLifeDays: 0,
    preferredSupplierId: '' as number | '',
    unitPrice: '' as number | '',
    taxRatePercent: '' as number | '',
    hsnCode: '',
    description: '',
    revision: 'A',
    drawingNumber: '',
    specification: '',
    effectivityFromDate: '',
    effectivitySerialFrom: '',
    effectivitySerialTo: '',
    exportControlled: false,
    exportControlRegime: 'NONE' as 'NONE' | 'EAR' | 'ITAR',
    eccnOrUsmlCode: '',
    minimumClearanceLevel: 'STANDARD' as 'STANDARD' | 'EXPORT_CONTROLLED' | 'ITAR_RESTRICTED',
  });

  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [locations, setLocations] = useState<Location[]>([]);

  const { user } = useAuth();
  const canViewSuppliers = hasAnyRole(user?.roles, CAN_VIEW_SUPPLIERS);

  useEffect(() => {
    // Only when the modal is actually open, and only for roles procurement-service lets read
    // suppliers — otherwise every Inventory page load fired a 403 "Access denied" toast.
    if (!isOpen) return;
    if (canViewSuppliers) {
      procurementApi.get('/suppliers').then(res => setSuppliers(res.data)).catch(() => {});
    }
    api.get<Location[]>('/inventory/locations', { params: { activeOnly: true } })
      .then(res => setLocations(res.data)).catch(() => {});
  }, [isOpen, canViewSuppliers]);

  // FIX 1: expiryDate moved here to Step 2 state — it is a batch/stock property,
  // NOT a part master property. Part master has no expiry, a specific received batch does.
  const [stockData, setStockData] = useState({
    quantity: 0,
    location: '',
    expiryDate: '',
    heatLotNumber: '',
    serialText: '',
  });

  if (!isOpen) return null;

  const handleReset = () => {
    setStep('master');
    setCreatedPart(null);
    setMasterData({
      name: '', serialNumber: '', partType: '', procurementType: 'BUY', criticality: 'MEDIUM', reorderLevel: '',
      minStock: 0, maxStock: 0, safetyStock: 0, leadTimeDays: 0,
      batchRequired: true, serialRequired: false, expiryTracking: false, qcRequired: true,
      lifeLimited: false, lifeLimitHours: '', lifeLimitCycles: '', lifeLimitDays: '',
      outTimeTracked: false, maxOutTimeMinutes: '', storageTempRange: '',
      shelfLifeDays: 0, preferredSupplierId: '',
      unitPrice: '', taxRatePercent: '', hsnCode: '', description: '',
      revision: 'A', drawingNumber: '', specification: '',
      effectivityFromDate: '', effectivitySerialFrom: '', effectivitySerialTo: '',
      exportControlled: false, exportControlRegime: 'NONE', eccnOrUsmlCode: '', minimumClearanceLevel: 'STANDARD',
    });
    setStockData({ quantity: 0, location: '', expiryDate: '', heatLotNumber: '', serialText: '' });
  };

  const handleClose = () => {
    handleReset();
    onClose();
  };

  // Step 1: POST /inventory — only master fields, no stock data
  const handleCreateMaster = async (e: React.FormEvent) => {
    e.preventDefault();

    if (masterData.batchRequired && masterData.serialRequired) {
      toast.error('ITM-BR-002: Batch and Serial tracking cannot both be enabled.');
      return;
    }
    if (masterData.expiryTracking && !masterData.shelfLifeDays) {
      toast.error('ITM-BR-003: Shelf life (days) is required when expiry tracking is enabled.');
      return;
    }
    if (masterData.lifeLimited
        && !Number(masterData.lifeLimitHours) && !Number(masterData.lifeLimitCycles) && !Number(masterData.lifeLimitDays)) {
      toast.error('ITM-BR-007: Life-Limited Parts require at least one limit (Hours, Cycles, or Days > 0).');
      return;
    }
    if (masterData.outTimeTracked && !Number(masterData.maxOutTimeMinutes)) {
      toast.error('ITM-BR-008: Max Out-Time (minutes) > 0 is required when Out-Time Tracking is on.');
      return;
    }
    const reorder = Number(masterData.reorderLevel || 0);
    // Min/Max of 0 means "not set" — only enforce ITM-BR-006 once the user has set a real limit
    if (masterData.minStock > 0 && masterData.minStock > reorder) {
      toast.error('ITM-BR-006: Min Stock must be <= Reorder Level.');
      return;
    }
    if (masterData.maxStock > 0 && reorder > masterData.maxStock) {
      toast.error('ITM-BR-006: Reorder Level must be <= Max Stock.');
      return;
    }

    // Optional planning fields default to 0 in the form but should be omitted (not sent as 0)
    // so the backend treats them as "not set" rather than a literal zero limit.
    const payload = {
      ...masterData,
      reorderLevel: reorder,
      minStock: masterData.minStock || undefined,
      maxStock: masterData.maxStock || undefined,
      safetyStock: masterData.safetyStock || undefined,
      leadTimeDays: masterData.leadTimeDays || undefined,
      shelfLifeDays: masterData.shelfLifeDays || undefined,
      lifeLimited: masterData.lifeLimited,
      lifeLimitHours: masterData.lifeLimitHours || undefined,
      lifeLimitCycles: masterData.lifeLimitCycles || undefined,
      lifeLimitDays: masterData.lifeLimitDays || undefined,
      outTimeTracked: masterData.outTimeTracked,
      maxOutTimeMinutes: masterData.maxOutTimeMinutes || undefined,
      storageTempRange: masterData.storageTempRange.trim() || undefined,
      preferredSupplierId: masterData.preferredSupplierId || undefined,
      unitPrice: masterData.unitPrice || undefined,
      taxRatePercent: masterData.taxRatePercent || undefined,
      hsnCode: masterData.hsnCode || undefined,
      description: masterData.description || undefined,
      revision: masterData.revision?.trim() || 'A',
      drawingNumber: masterData.drawingNumber || undefined,
      specification: masterData.specification || undefined,
      effectivityFromDate: masterData.effectivityFromDate || undefined,
      effectivitySerialFrom: masterData.effectivitySerialFrom || undefined,
      effectivitySerialTo: masterData.effectivitySerialTo || undefined,
      exportControlled: masterData.exportControlled,
      exportControlRegime: masterData.exportControlRegime,
      eccnOrUsmlCode: masterData.eccnOrUsmlCode.trim() || undefined,
      minimumClearanceLevel: masterData.minimumClearanceLevel,
    };

    try {
      const res = await toast.promise(
        api.post<ApiResponse<Part>>('/inventory', payload),
        {
          loading: 'Registering material master...',
          success: (r) => `Part "${r.data.data.name}" created. Now add initial stock.`,
          error: (err) => apiErrorMessage(err, 'Failed to create part.'),
        }
      );
      setCreatedPart(res.data.data);
      setStep('stock');
    } catch {
      // toast.promise handles display
    }
  };

  // Step 2: POST /inventory/{id}/inward-from-grn
  // FIX 2: expiryDate is now appended to URLSearchParams as ISO LocalDateTime
  // Backend @RequestParam LocalDateTime expiryDate reads "2024-12-31T00:00:00"
  // StockBalance.expiryDate gets saved → ExpiryScheduler can then use it
  const handleAddStock = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!createdPart) return;

    if (stockData.quantity <= 0) {
      toast.error('Quantity must be greater than zero.');
      return;
    }

    const params = new URLSearchParams({
      qty: String(stockData.quantity),
      location: stockData.location,
    });

    // FIX 2: Was missing — expiryDate collected but never sent to backend
    // Converts "2024-12-31" (HTML date input) → "2024-12-31T00:00:00" (Java LocalDateTime)
    if (stockData.expiryDate) {
      params.append('expiryDate', `${stockData.expiryDate}T00:00:00`);
    }
    if (stockData.heatLotNumber.trim()) {
      params.append('heatLotNumber', stockData.heatLotNumber.trim());
    }
    if (createdPart.serialRequired) {
      const serials = parseSerialInput(stockData.serialText);
      if (serials.length > 0 && serials.length !== stockData.quantity) {
        toast.error(`Enter exactly ${stockData.quantity} serial number(s), or leave blank to auto-generate.`);
        return;
      }
      serials.forEach(sn => params.append('serialNumbers', sn));
    }

    try {
      await toast.promise(
        api.post<ApiResponse<Part>>(`/inventory/${createdPart.id}/inward-from-grn?${params}`),
        {
          loading: 'Receiving stock and generating GRN...',
          success: (r) => {
            const batch = r.data.data.batchNumber;
            const grn = r.data.data.grnNumber ? ` GRN ${r.data.data.grnNumber} generated.` : '';
            return createdPart.qcRequired
              ? `Batch ${batch} received.${grn} Awaiting QA approval.`
              : `Batch ${batch} received.${grn} Available immediately (no QC required).`;
          },
          error: (err) => apiErrorMessage(err, 'Stock inward failed.'),
        }
      );
      onSuccess(createdPart);
      handleClose();
    } catch {
      // toast.promise handles display
    }
  };

  const handleSkipStock = () => {
    onSuccess(createdPart);
    handleClose();
  };

  return (
    <div className="fixed inset-0 bg-slate-900/60 backdrop-blur-md flex items-center justify-center p-4 z-50 animate-in fade-in duration-300">
      <div className="bg-white rounded-2xl shadow-2xl w-full max-w-2xl border border-slate-200 flex flex-col max-h-[90vh]">

        {/* Header */}
        <div className="bg-slate-50 px-6 py-4 border-b flex justify-between items-center shrink-0">
          <div className="flex items-center gap-3">
            <div className="p-2 bg-blue-600 rounded-lg text-white"><Package size={20} /></div>
            <div>
              <h2 className="text-xl font-bold text-slate-800 tracking-tight">
                {step === 'master' ? 'Register New Material' : 'Receive Initial Stock'}
              </h2>
              <p className="text-xs text-slate-500 font-medium uppercase tracking-wider">
                {step === 'master' ? 'Step 1 of 2 — Material Master' : `Step 2 of 2 — GRN Inward for: ${createdPart?.name}`}
              </p>
            </div>
          </div>
          <button onClick={handleClose} className="p-2 hover:bg-slate-200 rounded-full transition-colors text-slate-400">
            <X size={20} />
          </button>
        </div>

        {/* Step Indicator */}
        <div className="flex border-b border-slate-100 shrink-0">
          <div className={`flex-1 py-3 text-center text-xs font-black uppercase tracking-widest transition-colors
            ${step === 'master' ? 'bg-blue-600 text-white' : 'bg-emerald-50 text-emerald-600'}`}>
            {step === 'master' ? '1. Part Identity' :
              <span className="flex items-center justify-center gap-1"><CheckCircle size={12} /> Part Created</span>}
          </div>
          <div className={`flex-1 py-3 text-center text-xs font-black uppercase tracking-widest transition-colors
            ${step === 'stock' ? 'bg-blue-600 text-white' : 'bg-slate-50 text-slate-400'}`}>
            2. Stock Inward
          </div>
        </div>

        {/* ── STEP 1: Material Master ── */}
        {step === 'master' && (
          <form onSubmit={handleCreateMaster} className="flex flex-col flex-1 min-h-0">
          <div className="p-6 space-y-5 overflow-y-auto flex-1">
            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              <div className="md:col-span-2">
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Part Name *</label>
                <input type="text" placeholder="e.g. Turbine Blade Assembly" required value={masterData.name}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all font-medium"
                  onChange={e => setMasterData({ ...masterData, name: e.target.value })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block flex items-center gap-1.5">
                  <Hash size={12} /> Serial / SKU *
                </label>
                <input type="text" placeholder="Unique SKU Code" required value={masterData.serialNumber}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, serialNumber: e.target.value })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Part Type</label>
                <input type="text" placeholder="RAW_MATERIAL, CONSUMABLE..." value={masterData.partType}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, partType: e.target.value })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Revision</label>
                <input type="text" placeholder="e.g. A, B, C" value={masterData.revision} maxLength={20}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all font-mono uppercase"
                  onChange={e => setMasterData({ ...masterData, revision: e.target.value.toUpperCase() })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Drawing Number</label>
                <input type="text" placeholder="e.g. DWG-737-4410" value={masterData.drawingNumber}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all font-mono"
                  onChange={e => setMasterData({ ...masterData, drawingNumber: e.target.value })} />
              </div>
              <div className="md:col-span-2">
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Specification / Standard</label>
                <input type="text" placeholder="e.g. AMS 4027 / MIL-PRF-85285" value={masterData.specification}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, specification: e.target.value })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Effectivity Date</label>
                <input type="date" value={masterData.effectivityFromDate}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, effectivityFromDate: e.target.value })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Serial Effectivity (From → To)</label>
                <div className="grid grid-cols-2 gap-2">
                  <input type="text" placeholder="From S/N" value={masterData.effectivitySerialFrom}
                    className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-blue-500 text-sm font-mono"
                    onChange={e => setMasterData({ ...masterData, effectivitySerialFrom: e.target.value })} />
                  <input type="text" placeholder="To S/N" value={masterData.effectivitySerialTo}
                    className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-blue-500 text-sm font-mono"
                    onChange={e => setMasterData({ ...masterData, effectivitySerialTo: e.target.value })} />
                </div>
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Procurement Type</label>
                <select value={masterData.procurementType}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none font-semibold"
                  onChange={e => setMasterData({ ...masterData, procurementType: e.target.value as ProcurementType })}>
                  {PROCUREMENT_TYPE_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
                </select>
                <p className="text-[10px] text-slate-400 mt-1">{PROCUREMENT_TYPE_OPTIONS.find(o => o.value === masterData.procurementType)?.hint}</p>
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Criticality</label>
                <select value={masterData.criticality}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none font-semibold"
                  onChange={e => setMasterData({ ...masterData, criticality: e.target.value })}>
                  <option value="LOW">LOW</option>
                  <option value="MEDIUM">MEDIUM</option>
                  <option value="HIGH">HIGH</option>
                </select>
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Reorder Point</label>
                <input type="number" value={numVal(masterData.reorderLevel)} min={0} placeholder="Reorder point (e.g. 5)"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, reorderLevel: parseNum(e.target.value) })} />
              </div>
              {/* No expiry date in Step 1 — expiry belongs to the batch received in Step 2 */}

              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Min Stock (ITM-BR-006)</label>
                <input type="number" value={masterData.minStock || ''} min={0} placeholder="Min stock"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, minStock: Number(e.target.value) || 0 })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Max Stock (ITM-BR-006)</label>
                <input type="number" value={masterData.maxStock || ''} min={0} placeholder="Max stock"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, maxStock: Number(e.target.value) || 0 })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Safety Stock</label>
                <input type="number" value={masterData.safetyStock || ''} min={0} placeholder="Safety stock"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, safetyStock: Number(e.target.value) || 0 })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Lead Time (days)</label>
                <input type="number" value={masterData.leadTimeDays || ''} min={0} placeholder="Lead time (days)"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, leadTimeDays: Number(e.target.value) || 0 })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Unit Price (Rate)</label>
                <input type="number" value={masterData.unitPrice} min={0} step="0.01" placeholder="Unit price"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, unitPrice: e.target.value ? Number(e.target.value) : '' })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Tax Rate %</label>
                <input type="number" value={masterData.taxRatePercent} min={0} step="0.01" placeholder="e.g. 18"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setMasterData({ ...masterData, taxRatePercent: e.target.value ? Number(e.target.value) : '' })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">HSN Code</label>
                <input type="text" value={masterData.hsnCode} placeholder="e.g. 0501040165"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all font-mono"
                  onChange={e => setMasterData({ ...masterData, hsnCode: e.target.value })} />
              </div>
              <div className="md:col-span-2">
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Description</label>
                <textarea rows={2} value={masterData.description} placeholder="Short description shown when adding this part to a Work Order"
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all resize-none"
                  onChange={e => setMasterData({ ...masterData, description: e.target.value })} />
              </div>
              <div className="md:col-span-2">
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Preferred Supplier</label>
                <select value={masterData.preferredSupplierId}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none font-semibold"
                  onChange={e => setMasterData({ ...masterData, preferredSupplierId: e.target.value ? Number(e.target.value) : '' })}>
                  <option value="">None — auto-shortage PO uses the first certified supplier</option>
                  {suppliers.filter(s => s.active).map(s => (
                    <option key={s.id} value={s.id}>{s.name} ({s.vendorCode})</option>
                  ))}
                </select>
                <p className="text-[10px] text-slate-400 mt-1 font-medium">
                  If a Work Order needs more than what's APPROVED in stock, a shortage PO is auto-raised to this supplier.
                </p>
              </div>
            </div>

            {/* Tracking Flags — ITM-BR-002 (batch/serial mutually exclusive), ITM-BR-003, GRN-FR-003 */}
            <div className="grid grid-cols-2 md:grid-cols-4 gap-3 p-4 bg-slate-50 rounded-xl border border-slate-100">
              <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
                <input type="checkbox" checked={masterData.batchRequired}
                  onChange={e => setMasterData({ ...masterData, batchRequired: e.target.checked, serialRequired: e.target.checked ? false : masterData.serialRequired, lifeLimited: e.target.checked ? false : masterData.lifeLimited })} />
                Batch Required
              </label>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
                <input type="checkbox" checked={masterData.serialRequired}
                  onChange={e => setMasterData({ ...masterData, serialRequired: e.target.checked, batchRequired: e.target.checked ? false : masterData.batchRequired, lifeLimited: e.target.checked ? masterData.lifeLimited : false })} />
                Serial Required
              </label>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
                <input type="checkbox" checked={masterData.qcRequired}
                  onChange={e => setMasterData({ ...masterData, qcRequired: e.target.checked })} />
                QC Required
              </label>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
                <input type="checkbox" checked={masterData.expiryTracking}
                  onChange={e => setMasterData({ ...masterData, expiryTracking: e.target.checked })} />
                Expiry Tracking
              </label>
              {masterData.expiryTracking && (
                <div className="col-span-2 md:col-span-4">
                  <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Shelf Life (days) *</label>
                  <input type="number" value={masterData.shelfLifeDays || ''} min={1} required
                    placeholder="Required when Expiry Tracking is on"
                    className="w-full px-4 py-2.5 bg-white border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                    onChange={e => setMasterData({ ...masterData, shelfLifeDays: Number(e.target.value) || 0 })} />
                </div>
              )}
              <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer col-span-2 md:col-span-4 pt-1 border-t border-slate-200">
                <input type="checkbox" checked={masterData.lifeLimited}
                  onChange={e => setMasterData({
                    ...masterData,
                    lifeLimited: e.target.checked,
                    serialRequired: e.target.checked ? true : masterData.serialRequired,
                    batchRequired: e.target.checked ? false : masterData.batchRequired,
                  })} />
                Life-Limited Part (LLP — auto-enables Serial Tracking)
              </label>
              {masterData.lifeLimited && (
                <div className="col-span-2 md:col-span-4 grid grid-cols-3 gap-3">
                  <div>
                    <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Limit Hours</label>
                    <input type="number" min={0} step="0.5" placeholder="e.g. 5000" value={masterData.lifeLimitHours}
                      onChange={e => setMasterData({ ...masterData, lifeLimitHours: e.target.value ? Number(e.target.value) : '' })}
                      className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                  </div>
                  <div>
                    <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Limit Cycles</label>
                    <input type="number" min={0} placeholder="e.g. 2500" value={masterData.lifeLimitCycles}
                      onChange={e => setMasterData({ ...masterData, lifeLimitCycles: e.target.value ? Number(e.target.value) : '' })}
                      className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                  </div>
                  <div>
                    <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Limit Days</label>
                    <input type="number" min={0} placeholder="e.g. 1825" value={masterData.lifeLimitDays}
                      onChange={e => setMasterData({ ...masterData, lifeLimitDays: e.target.value ? Number(e.target.value) : '' })}
                      className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                  </div>
                </div>
              )}
              <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer col-span-2 md:col-span-4 pt-1 border-t border-slate-200">
                <input type="checkbox" checked={masterData.outTimeTracked}
                  onChange={e => setMasterData({ ...masterData, outTimeTracked: e.target.checked })} />
                Out-Time Tracked (Prepreg / Adhesive / Sealant Freezer Clock)
              </label>
              {masterData.outTimeTracked && (
                <div className="col-span-2 md:col-span-4 grid grid-cols-2 gap-3">
                  <div>
                    <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Max Out-Time (Minutes) *</label>
                    <input type="number" min={1} required placeholder="e.g. 4320 (72h)" value={masterData.maxOutTimeMinutes}
                      onChange={e => setMasterData({ ...masterData, maxOutTimeMinutes: e.target.value ? Number(e.target.value) : '' })}
                      className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                  </div>
                  <div>
                    <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Storage Temp Range</label>
                    <input type="text" placeholder="e.g. -18°C to -10°C Freezer" value={masterData.storageTempRange}
                      onChange={e => setMasterData({ ...masterData, storageTempRange: e.target.value })}
                      className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                  </div>
                </div>
              )}
              {!masterData.qcRequired && (
                <p className="col-span-2 md:col-span-4 text-[10px] text-emerald-600 font-medium">
                  QC not required — received stock will post directly to Available (skips PENDING_QA).
                </p>
              )}
            </div>

            {/* Step 5A: Export Control & Trade Compliance (ITAR / EAR) */}
            <div className="p-4 bg-red-50/40 rounded-xl border border-red-100 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-black text-red-900 uppercase tracking-wider">
                  Export Control Classification (ITAR / EAR)
                </span>
                <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer">
                  <input type="checkbox" checked={masterData.exportControlled}
                    onChange={e => {
                      const checked = e.target.checked;
                      setMasterData({
                        ...masterData,
                        exportControlled: checked,
                        exportControlRegime: !checked ? 'NONE' : (masterData.exportControlRegime === 'NONE' ? 'EAR' : masterData.exportControlRegime),
                        minimumClearanceLevel: !checked ? 'STANDARD' : (masterData.minimumClearanceLevel === 'STANDARD' ? 'EXPORT_CONTROLLED' : masterData.minimumClearanceLevel),
                      });
                    }} />
                  Export Controlled Technical Data
                </label>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Regime</label>
                  <select value={masterData.exportControlRegime}
                    onChange={e => {
                      const regime = e.target.value as 'NONE' | 'EAR' | 'ITAR';
                      setMasterData({
                        ...masterData,
                        exportControlRegime: regime,
                        exportControlled: regime !== 'NONE',
                        minimumClearanceLevel: regime === 'ITAR'
                          ? 'ITAR_RESTRICTED'
                          : regime === 'EAR'
                            ? 'EXPORT_CONTROLLED'
                            : 'STANDARD',
                      });
                    }}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-bold">
                    <option value="NONE">NONE (Unrestricted)</option>
                    <option value="EAR">EAR (Dual-Use)</option>
                    <option value="ITAR">ITAR (Defense / USML)</option>
                  </select>
                </div>
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">ECCN / USML Category</label>
                  <input type="text" placeholder="e.g. USML Cat VIII(h) / 9A991" value={masterData.eccnOrUsmlCode}
                    onChange={e => setMasterData({ ...masterData, eccnOrUsmlCode: e.target.value })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Min User Clearance</label>
                  <select value={masterData.minimumClearanceLevel}
                    onChange={e => setMasterData({ ...masterData, minimumClearanceLevel: e.target.value as any })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-bold">
                    <option value="STANDARD">STANDARD</option>
                    <option value="EXPORT_CONTROLLED">EXPORT_CONTROLLED</option>
                    <option value="ITAR_RESTRICTED">ITAR_RESTRICTED</option>
                  </select>
                </div>
              </div>
            </div>
          </div>
            <div className="flex gap-4 p-6 pt-4 border-t border-slate-100 shrink-0">
              <button type="button" onClick={handleClose}
                className="flex-1 px-4 py-3 border border-slate-200 rounded-xl hover:bg-slate-50 font-bold text-slate-600 transition-all">
                Cancel
              </button>
              <button type="submit"
                className="flex-[2] bg-blue-600 text-white py-3 rounded-xl font-bold hover:bg-blue-700 shadow-lg shadow-blue-200 transition-all active:scale-95 flex items-center justify-center gap-2">
                Create & Add Stock <ChevronRight size={16} />
              </button>
            </div>
          </form>
        )}

        {/* ── STEP 2: Stock Inward ── */}
        {step === 'stock' && (
          <form onSubmit={handleAddStock} className="flex flex-col flex-1 min-h-0">
          <div className="p-6 space-y-5 overflow-y-auto flex-1">
            <div className="p-4 bg-blue-50 rounded-xl border border-blue-100 text-xs text-blue-700 font-medium">
              {createdPart?.qcRequired
                ? <>Stock enters <strong>PENDING_QA</strong>. QA must approve before it becomes available for production.</>
                : <>This item does not require QC — stock will post directly to <strong>APPROVED</strong> and is immediately available.</>}
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Quantity *</label>
                <input type="number" min={1} required placeholder="Quantity" value={stockData.quantity || ''}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setStockData({ ...stockData, quantity: parseInt(e.target.value) || 0 })} />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block flex items-center gap-1.5">
                  <MapPin size={12} /> Warehouse Location
                </label>
                <select value={stockData.location}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setStockData({ ...stockData, location: e.target.value })}>
                  <option value="">— No location set —</option>
                  {locations.map(l => (
                    <option key={l.id} value={l.code}>{l.code} — {l.name}</option>
                  ))}
                </select>
              </div>
              <div>
                {/* FIX 1: Expiry date is HERE in Step 2 — it belongs to the batch being received */}
                {/* FIX 2: This value now gets sent in URLSearchParams to the backend */}
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block flex items-center gap-1.5">
                  <CalendarClock size={12} /> Batch Expiry Date
                </label>
                <input type="date" value={stockData.expiryDate}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all"
                  onChange={e => setStockData({ ...stockData, expiryDate: e.target.value })} />
                <p className="text-[10px] text-slate-400 mt-1 font-medium">
                  Used by Expiry Scheduler to auto-reject expired batches nightly.
                </p>
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Heat / Lot Number (optional)</label>
                <input type="text" placeholder="e.g. HEAT-6061-88A" value={stockData.heatLotNumber}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all font-mono"
                  onChange={e => setStockData({ ...stockData, heatLotNumber: e.target.value })} />
              </div>
              {createdPart?.serialRequired && (
                <div className="md:col-span-2">
                  <div className="flex items-center justify-between mb-1.5">
                    <label className="text-xs font-bold text-slate-500 uppercase">Serial Numbers (comma or newline separated)</label>
                    <span className="text-[10px] font-bold text-slate-400">
                      {parseSerialInput(stockData.serialText).length} / {stockData.quantity || 0} entered (blank = auto-generate)
                    </span>
                  </div>
                  <textarea rows={2} placeholder="e.g. SN-001, SN-002 (leave blank to auto-generate)"
                    value={stockData.serialText}
                    onChange={e => setStockData({ ...stockData, serialText: e.target.value })}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-blue-500/10 focus:border-blue-500 outline-none transition-all font-mono text-xs" />
                </div>
              )}
            </div>
          </div>

            <div className="flex gap-4 p-6 pt-4 border-t border-slate-100 shrink-0">
              <button type="button" onClick={handleSkipStock}
                className="flex-1 px-4 py-3 border border-slate-200 rounded-xl hover:bg-slate-50 font-bold text-slate-500 transition-all text-sm">
                Skip for Now
              </button>
              <button type="submit"
                className="flex-[2] bg-blue-600 text-white py-3 rounded-xl font-bold hover:bg-blue-700 shadow-lg shadow-blue-200 transition-all active:scale-95 flex items-center justify-center gap-2">
                Receive Stock <ChevronRight size={16} />
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
};
