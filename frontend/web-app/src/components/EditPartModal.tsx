import React, { useState, useEffect } from 'react';
import api from '../api/axios';
import procurementApi from '../api/procurementAxios';
import { X, Edit3, ShieldAlert, Star, Trash2, FileText, Upload, Download, Lock } from 'lucide-react';
import { Part, ApprovedSupplier, PartAlternate, AlternateType, ControlledDocument, ControlledDocType, ProcurementType, PROCUREMENT_TYPE_OPTIONS } from '../types/inventory';
import { Supplier } from '../types/procurement';
import toast from 'react-hot-toast';
import { notifyPendingDocsChanged } from '../pages/DocumentsAwaitingRelease';
import { apiErrorMessage } from '../utils/apiError';
import { useAuth } from '../context/AuthContext';
import { CAN_MANAGE_PROCUREMENT, CAN_VIEW_SUPPLIERS, hasAnyRole } from '../utils/permissions';
import { numVal, parseNum } from '../utils/numberInput';

interface Props {
  isOpen: boolean;
  part: Part | null;
  onClose: () => void;
  onSuccess: () => void;
}

// Matches backend updatePart() which only accepts master fields:
// name, partType, criticality, reorderLevel, serialNumber
// Stock/batch/location are managed via StockAdjustmentModal

export const EditPartModal = ({ isOpen, part, onClose, onSuccess }: Props) => {
  const { user } = useAuth();
  const canManageApprovedSuppliers = hasAnyRole(user?.roles, CAN_MANAGE_PROCUREMENT);
  const [formData, setFormData] = useState({
    name: '',
    partType: '',
    procurementType: 'BUY' as ProcurementType,
    criticality: 'MEDIUM',
    reorderLevel: '' as number | '',
    minStock: 0,
    maxStock: 0,
    safetyStock: 0,
    leadTimeDays: 0,
    itemStatus: 'ACTIVE',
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
  const [approvedSuppliers, setApprovedSuppliers] = useState<ApprovedSupplier[]>([]);
  const [addSupplierId, setAddSupplierId] = useState<number | ''>('');
  const [allParts, setAllParts] = useState<Part[]>([]);
  const [alternates, setAlternates] = useState<PartAlternate[]>([]);
  const [newAltPartId, setNewAltPartId] = useState<number | ''>('');
  const [newAltType, setNewAltType] = useState<AlternateType>('SUBSTITUTE');
  const [newAltRef, setNewAltRef] = useState('');
  const [documents, setDocuments] = useState<ControlledDocument[]>([]);
  const [docAccessError, setDocAccessError] = useState<string | null>(null);
  const [docType, setDocType] = useState<ControlledDocType>('DRAWING');
  const [docTitle, setDocTitle] = useState('');
  const [docFile, setDocFile] = useState<File | null>(null);
  const [uploadingDoc, setUploadingDoc] = useState(false);
  // Changing the key remounts the <input type="file">, which is the only way to clear its
  // displayed filename after an upload (a file input's value can't be set from React).
  const [fileInputKey, setFileInputKey] = useState(0);

  const canViewSuppliers = hasAnyRole(user?.roles, CAN_VIEW_SUPPLIERS);
  useEffect(() => {
    // Only when open, and only for roles allowed to read suppliers (avoids a 403 toast on page load).
    if (isOpen && canViewSuppliers) {
      procurementApi.get('/suppliers').then(res => setSuppliers(res.data)).catch(() => {});
    }
  }, [isOpen, canViewSuppliers]);

  const fetchApprovedSuppliers = () => {
    if (!part) return;
    api.get(`/inventory/parts/${part.id}/suppliers`)
      .then(res => setApprovedSuppliers(res.data.data)).catch(() => setApprovedSuppliers([]));
  };

  const fetchAlternates = () => {
    if (!part) return;
    api.get(`/inventory/parts/${part.id}/alternates`)
      .then(res => setAlternates(res.data.data || [])).catch(() => setAlternates([]));
  };

  const fetchDocuments = () => {
    if (!part) return;
    setDocAccessError(null);
    api.get(`/inventory/documents/part/${part.id}`)
      .then(res => setDocuments(res.data.data || []))
      .catch(err => {
        setDocuments([]);
        if (err?.response?.status === 403) {
          setDocAccessError(apiErrorMessage(err, 'Access denied due to Export Control (ITAR/EAR) restrictions.'));
        }
      });
  };

  useEffect(() => {
    if (isOpen) {
      api.get('/inventory').then(res => setAllParts(res.data.data || [])).catch(() => {});
    }
  }, [isOpen]);

  useEffect(() => {
    fetchApprovedSuppliers();
    fetchAlternates();
    fetchDocuments();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [part]);

  const handleUploadDocument = async () => {
    if (!part || !docFile) return;
    const fd = new FormData();
    fd.append('partId', String(part.id));
    fd.append('partRevision', part.revision || 'A');
    fd.append('docType', docType);
    if (docTitle.trim()) fd.append('title', docTitle.trim());
    fd.append('file', docFile);
    setUploadingDoc(true);
    try {
      await api.post('/inventory/documents/upload', fd, { headers: { 'Content-Type': 'multipart/form-data' } });
      toast.success('Controlled document uploaded. It is now listed under Docs Awaiting Release.');
      notifyPendingDocsChanged();
      setDocTitle('');
      setDocFile(null);
      setFileInputKey(k => k + 1);
      fetchDocuments();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Upload failed.'));
    } finally {
      setUploadingDoc(false);
    }
  };

  const handleReleaseDoc = async (docId: number) => {
    try {
      await api.post(`/inventory/documents/${docId}/release`);
      toast.success('Document released & locked.');
      notifyPendingDocsChanged();
      fetchDocuments();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Release failed.'));
    }
  };

  const handleDownloadDoc = async (doc: ControlledDocument) => {
    try {
      const res = await api.get(`/inventory/documents/${doc.id}/download`, { responseType: 'blob' });
      const url = window.URL.createObjectURL(res.data);
      const a = document.createElement('a');
      a.href = url;
      a.download = doc.fileName;
      a.click();
      window.URL.revokeObjectURL(url);
    } catch {
      toast.error('Failed to download file.');
    }
  };

  const handleAddAlternate = async () => {
    if (!part || !newAltPartId) return;
    try {
      await api.post(`/inventory/parts/${part.id}/alternates`, {
        alternatePartId: Number(newAltPartId),
        alternateType: newAltType,
        approvalRef: newAltRef || undefined,
      });
      setNewAltPartId('');
      setNewAltRef('');
      toast.success('Alternate part linked.');
      fetchAlternates();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Failed to add alternate.'));
    }
  };

  const handleRemoveAlternate = async (alt: PartAlternate) => {
    if (!part) return;
    if (!window.confirm(`Remove ${alt.alternateSkuCode || 'this part'} (${alt.alternateType}) as an approved alternate?`)) return;
    try {
      await api.delete(`/inventory/parts/${part.id}/alternates/${alt.alternatePartId}`);
      toast.success('Alternate removed.');
      fetchAlternates();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to remove alternate.'));
    }
  };

  const handleAddApprovedSupplier = async () => {
    if (!part || !addSupplierId) return;
    try {
      await api.post(`/inventory/parts/${part.id}/suppliers`, { supplierId: Number(addSupplierId), preferred: approvedSuppliers.length === 0 });
      setAddSupplierId('');
      fetchApprovedSuppliers();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Failed to add approved supplier.'));
    }
  };

  const handleRemoveApprovedSupplier = async (supplierId: number) => {
    if (!part) return;
    try {
      await api.delete(`/inventory/parts/${part.id}/suppliers/${supplierId}`);
      fetchApprovedSuppliers();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Failed to remove approved supplier.'));
    }
  };

  const handleMarkPreferred = async (supplierId: number) => {
    if (!part) return;
    try {
      await api.post(`/inventory/parts/${part.id}/suppliers`, { supplierId, preferred: true });
      fetchApprovedSuppliers();
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'Failed to mark preferred supplier.'));
    }
  };

  useEffect(() => {
    if (part) {
      setFormData({
        name: part.name,
        partType: part.partType || '',
        procurementType: (part.procurementType || 'BUY') as ProcurementType,
        criticality: part.criticality || 'MEDIUM',
        reorderLevel: part.reorderLevel ?? '',
        minStock: part.minStock || 0,
        maxStock: part.maxStock || 0,
        safetyStock: part.safetyStock || 0,
        leadTimeDays: part.leadTimeDays || 0,
        itemStatus: part.itemStatus || 'ACTIVE',
        batchRequired: part.batchRequired,
        serialRequired: part.serialRequired,
        expiryTracking: part.expiryTracking,
        qcRequired: part.qcRequired,
        lifeLimited: !!part.lifeLimited,
        lifeLimitHours: part.lifeLimitHours ?? '',
        lifeLimitCycles: part.lifeLimitCycles ?? '',
        lifeLimitDays: part.lifeLimitDays ?? '',
        outTimeTracked: !!part.outTimeTracked,
        maxOutTimeMinutes: part.maxOutTimeMinutes ?? '',
        storageTempRange: part.storageTempRange || '',
        shelfLifeDays: part.shelfLifeDays || 0,
        preferredSupplierId: part.preferredSupplierId || '',
        unitPrice: part.unitPrice || '',
        taxRatePercent: part.taxRatePercent || '',
        hsnCode: part.hsnCode || '',
        description: part.description || '',
        revision: part.revision || 'A',
        drawingNumber: part.drawingNumber || '',
        specification: part.specification || '',
        effectivityFromDate: part.effectivityFromDate || '',
        effectivitySerialFrom: part.effectivitySerialFrom || '',
        effectivitySerialTo: part.effectivitySerialTo || '',
        exportControlled: !!part.exportControlled,
        exportControlRegime: (part.exportControlRegime || 'NONE') as 'NONE' | 'EAR' | 'ITAR',
        eccnOrUsmlCode: part.eccnOrUsmlCode || '',
        minimumClearanceLevel: (part.minimumClearanceLevel || 'STANDARD') as 'STANDARD' | 'EXPORT_CONTROLLED' | 'ITAR_RESTRICTED',
      });
    }
  }, [part]);

  if (!isOpen || !part) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();

    if (formData.batchRequired && formData.serialRequired) {
      toast.error('ITM-BR-002: Batch and Serial tracking cannot both be enabled.');
      return;
    }
    if (formData.expiryTracking && !formData.shelfLifeDays) {
      toast.error('ITM-BR-003: Shelf life (days) is required when expiry tracking is enabled.');
      return;
    }
    if (formData.lifeLimited
        && !Number(formData.lifeLimitHours) && !Number(formData.lifeLimitCycles) && !Number(formData.lifeLimitDays)) {
      toast.error('ITM-BR-007: Life-Limited Parts require at least one limit (Hours, Cycles, or Days > 0).');
      return;
    }
    if (formData.outTimeTracked && !Number(formData.maxOutTimeMinutes)) {
      toast.error('ITM-BR-008: Max Out-Time (minutes) > 0 is required when Out-Time Tracking is on.');
      return;
    }
    const reorder = Number(formData.reorderLevel || 0);
    if (formData.minStock > 0 && formData.minStock > reorder) {
      toast.error('ITM-BR-006: Min Stock must be <= Reorder Level.');
      return;
    }
    if (formData.maxStock > 0 && reorder > formData.maxStock) {
      toast.error('ITM-BR-006: Reorder Level must be <= Max Stock.');
      return;
    }

    // Only master fields — serialNumber sent to maintain SKU identity
    // Backend: part.setSkuCode(dto.getSerialNumber()) — must not be changed here
    const payload = {
      name: formData.name,
      partType: formData.partType,
      procurementType: formData.procurementType,
      criticality: formData.criticality,
      reorderLevel: reorder,
      serialNumber: part.serialNumber, // preserve existing SKU — never let user change SKU
      minStock: formData.minStock || undefined,
      maxStock: formData.maxStock || undefined,
      safetyStock: formData.safetyStock || undefined,
      leadTimeDays: formData.leadTimeDays || undefined,
      itemStatus: formData.itemStatus,
      batchRequired: formData.batchRequired,
      serialRequired: formData.serialRequired,
      expiryTracking: formData.expiryTracking,
      qcRequired: formData.qcRequired,
      shelfLifeDays: formData.shelfLifeDays || undefined,
      lifeLimited: formData.lifeLimited,
      lifeLimitHours: formData.lifeLimitHours || undefined,
      lifeLimitCycles: formData.lifeLimitCycles || undefined,
      lifeLimitDays: formData.lifeLimitDays || undefined,
      outTimeTracked: formData.outTimeTracked,
      maxOutTimeMinutes: formData.maxOutTimeMinutes || undefined,
      storageTempRange: formData.storageTempRange.trim() || undefined,
      preferredSupplierId: formData.preferredSupplierId || undefined,
      unitPrice: formData.unitPrice || undefined,
      taxRatePercent: formData.taxRatePercent || undefined,
      hsnCode: formData.hsnCode || undefined,
      description: formData.description || undefined,
      // Revision is not sent: it only changes through an ECN/ECO cut-over.
      // Engineering text fields are always sent: '' tells the server to clear the value.
      drawingNumber: formData.drawingNumber.trim(),
      specification: formData.specification.trim(),
      effectivityFromDate: formData.effectivityFromDate || undefined,
      clearEffectivityFromDate: !formData.effectivityFromDate && !!part?.effectivityFromDate,
      effectivitySerialFrom: formData.effectivitySerialFrom.trim(),
      effectivitySerialTo: formData.effectivitySerialTo.trim(),
      exportControlled: formData.exportControlled,
      exportControlRegime: formData.exportControlRegime,
      eccnOrUsmlCode: formData.eccnOrUsmlCode.trim(),
      minimumClearanceLevel: formData.minimumClearanceLevel,
    };

    try {
      await toast.promise(
        api.put(`/inventory/${part.id}`, payload),
        {
          loading: 'Updating material master...',
          success: 'Master record updated successfully.',
          error: (err) => apiErrorMessage(err, 'Update failed.'),
        }
      );
      onSuccess();
      onClose();
    } catch (err) {
      // toast.promise handles display
    }
  };

  return (
    <div className="fixed inset-0 bg-slate-900/60 backdrop-blur-md flex items-center justify-center p-4 z-50 animate-in fade-in zoom-in-95 duration-200">
      <div className="bg-white rounded-2xl shadow-2xl w-full max-w-md border border-slate-200 flex flex-col max-h-[90vh]">

        <div className="bg-slate-50 px-6 py-4 border-b flex justify-between items-center rounded-t-2xl shrink-0">
          <div className="flex items-center gap-3">
            <div className="p-2 bg-indigo-600 rounded-lg text-white">
              <Edit3 size={18} />
            </div>
            <div>
              <h2 className="text-lg font-bold text-slate-800 tracking-tight">Edit Material Master</h2>
              <p className="text-[10px] text-slate-500 font-bold uppercase tracking-widest">
                SKU: {part.serialNumber} · ID: #{part.id}
              </p>
            </div>
          </div>
          <button onClick={onClose} className="text-slate-400 hover:text-black transition-colors">
            <X size={20} />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="flex flex-col flex-1 min-h-0">
        <div className="p-6 space-y-5 overflow-y-auto flex-1">
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Part Name *</label>
            <input
              type="text"
              value={formData.name}
              required
              className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-indigo-500/10 focus:border-indigo-500 outline-none transition-all font-medium"
              onChange={e => setFormData({ ...formData, name: e.target.value })}
            />
          </div>

          <div>
            <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Part Type / Category</label>
            <input
              type="text"
              value={formData.partType}
              placeholder="RAW_MATERIAL, CONSUMABLE, SPARE_PART..."
              className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-indigo-500/10 focus:border-indigo-500 outline-none transition-all"
              onChange={e => setFormData({ ...formData, partType: e.target.value })}
            />
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Revision</label>
              <input
                type="text"
                value={formData.revision}
                readOnly
                title="The revision changes only through an ECN / ECO cut-over"
                className="w-full px-4 py-2.5 bg-slate-100 border border-slate-200 rounded-xl outline-none font-mono uppercase text-slate-500 cursor-not-allowed"
              />
              <p className="text-[10px] text-slate-400 mt-1">Changed only via ECN / ECO</p>
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Drawing Number</label>
              <input
                type="text"
                value={formData.drawingNumber}
                placeholder="DWG-737-4410"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-mono"
                onChange={e => setFormData({ ...formData, drawingNumber: e.target.value })}
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Specification / Standard</label>
            <input
              type="text"
              value={formData.specification}
              placeholder="AMS 4027 / MIL-PRF-85285"
              className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500"
              onChange={e => setFormData({ ...formData, specification: e.target.value })}
            />
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Effectivity Date</label>
              <input
                type="date"
                value={formData.effectivityFromDate}
                className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 text-xs"
                onChange={e => setFormData({ ...formData, effectivityFromDate: e.target.value })}
              />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Serial From</label>
              <input
                type="text"
                value={formData.effectivitySerialFrom}
                placeholder="SN-001"
                className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 text-xs font-mono"
                onChange={e => setFormData({ ...formData, effectivitySerialFrom: e.target.value })}
              />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Serial To</label>
              <input
                type="text"
                value={formData.effectivitySerialTo}
                placeholder="SN-999"
                className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 text-xs font-mono"
                onChange={e => setFormData({ ...formData, effectivitySerialTo: e.target.value })}
              />
            </div>
          </div>

          <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Procurement Type</label>
                <select value={formData.procurementType}
                  className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:ring-4 focus:ring-indigo-500/10 focus:border-indigo-500 outline-none font-semibold"
                  onChange={e => setFormData({ ...formData, procurementType: e.target.value as ProcurementType })}>
                  {PROCUREMENT_TYPE_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
                </select>
                <p className="text-[10px] text-slate-400 mt-1">{PROCUREMENT_TYPE_OPTIONS.find(o => o.value === formData.procurementType)?.hint}</p>
              </div>
              
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Criticality</label>
              <select
                value={formData.criticality}
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, criticality: e.target.value })}
              >
                <option value="LOW">LOW</option>
                <option value="MEDIUM">MEDIUM</option>
                <option value="HIGH">HIGH</option>
              </select>
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Reorder Point</label>
              <input
                type="number"
                value={numVal(formData.reorderLevel)}
                min={0}
                placeholder="Reorder level"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, reorderLevel: parseNum(e.target.value) })}
              />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Min Stock</label>
              <input type="number" value={formData.minStock || ''} min={0} placeholder="Min stock"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, minStock: parseInt(e.target.value) || 0 })} />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Max Stock</label>
              <input type="number" value={formData.maxStock || ''} min={0} placeholder="Max stock"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, maxStock: parseInt(e.target.value) || 0 })} />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Safety Stock</label>
              <input type="number" value={formData.safetyStock || ''} min={0} placeholder="Safety stock"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, safetyStock: parseInt(e.target.value) || 0 })} />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Lead Time (days)</label>
              <input type="number" value={formData.leadTimeDays || ''} min={0} placeholder="Lead time (days)"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, leadTimeDays: parseInt(e.target.value) || 0 })} />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Item Status</label>
              <select value={formData.itemStatus}
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, itemStatus: e.target.value })}>
                <option value="ACTIVE">ACTIVE</option>
                <option value="INACTIVE">INACTIVE</option>
                <option value="DISCONTINUED">DISCONTINUED</option>
              </select>
            </div>
          </div>

          {/* Tracking Flags — ITM-BR-002 (batch/serial mutually exclusive), ITM-BR-003, GRN-FR-003 */}
          <div className="grid grid-cols-2 gap-3 p-4 bg-slate-50 rounded-xl border border-slate-100">
            <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
              <input type="checkbox" checked={formData.batchRequired}
                onChange={e => setFormData({ ...formData, batchRequired: e.target.checked, serialRequired: e.target.checked ? false : formData.serialRequired, lifeLimited: e.target.checked ? false : formData.lifeLimited })} />
              Batch Required
            </label>
            <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
              <input type="checkbox" checked={formData.serialRequired}
                onChange={e => setFormData({ ...formData, serialRequired: e.target.checked, batchRequired: e.target.checked ? false : formData.batchRequired, lifeLimited: e.target.checked ? formData.lifeLimited : false })} />
              Serial Required
            </label>
            <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
              <input type="checkbox" checked={formData.qcRequired}
                onChange={e => setFormData({ ...formData, qcRequired: e.target.checked })} />
              QC Required
            </label>
            <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer">
              <input type="checkbox" checked={formData.expiryTracking}
                onChange={e => setFormData({ ...formData, expiryTracking: e.target.checked })} />
              Expiry Tracking
            </label>
            {formData.expiryTracking && (
              <div className="col-span-2">
                <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block">Shelf Life (days) *</label>
                <input type="number" value={formData.shelfLifeDays || ''} min={1} required placeholder="Shelf life (days)"
                  className="w-full px-4 py-2.5 bg-white border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                  onChange={e => setFormData({ ...formData, shelfLifeDays: parseInt(e.target.value) || 0 })} />
              </div>
            )}
            <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer col-span-2 pt-1 border-t border-slate-200">
              <input type="checkbox" checked={formData.lifeLimited}
                onChange={e => setFormData({
                  ...formData,
                  lifeLimited: e.target.checked,
                  serialRequired: e.target.checked ? true : formData.serialRequired,
                  batchRequired: e.target.checked ? false : formData.batchRequired,
                })} />
              Life-Limited Part (LLP — auto-enables Serial Tracking)
            </label>
            {formData.lifeLimited && (
              <div className="col-span-2 grid grid-cols-3 gap-3">
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Limit Hours</label>
                  <input type="number" min={0} step="0.5" placeholder="e.g. 5000" value={formData.lifeLimitHours}
                    onChange={e => setFormData({ ...formData, lifeLimitHours: e.target.value ? Number(e.target.value) : '' })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Limit Cycles</label>
                  <input type="number" min={0} placeholder="e.g. 2500" value={formData.lifeLimitCycles}
                    onChange={e => setFormData({ ...formData, lifeLimitCycles: e.target.value ? Number(e.target.value) : '' })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Limit Days</label>
                  <input type="number" min={0} placeholder="e.g. 1825" value={formData.lifeLimitDays}
                    onChange={e => setFormData({ ...formData, lifeLimitDays: e.target.value ? Number(e.target.value) : '' })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
              </div>
            )}
            <label className="flex items-center gap-2 text-xs font-bold text-slate-600 cursor-pointer col-span-2 pt-1 border-t border-slate-200">
              <input type="checkbox" checked={formData.outTimeTracked}
                onChange={e => setFormData({ ...formData, outTimeTracked: e.target.checked })} />
              Out-Time Tracked (Prepreg / Adhesive / Sealant Freezer Clock)
            </label>
            {formData.outTimeTracked && (
              <div className="col-span-2 grid grid-cols-2 gap-3">
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Max Out-Time (Minutes) *</label>
                  <input type="number" min={1} required placeholder="e.g. 4320 (72h)" value={formData.maxOutTimeMinutes}
                    onChange={e => setFormData({ ...formData, maxOutTimeMinutes: e.target.value ? Number(e.target.value) : '' })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs font-mono" />
                </div>
                <div>
                  <label className="text-[10px] font-bold text-slate-500 uppercase mb-1 block">Storage Temp Range</label>
                  <input type="text" placeholder="e.g. -18°C to -10°C Freezer" value={formData.storageTempRange}
                    onChange={e => setFormData({ ...formData, storageTempRange: e.target.value })}
                    className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                </div>
              </div>
            )}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Unit Price (Rate)</label>
              <input type="number" value={formData.unitPrice} min={0} step="0.01" placeholder="Unit price"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, unitPrice: e.target.value ? Number(e.target.value) : '' })} />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Tax Rate %</label>
              <input type="number" value={formData.taxRatePercent} min={0} step="0.01" placeholder="e.g. 18"
                className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
                onChange={e => setFormData({ ...formData, taxRatePercent: e.target.value ? Number(e.target.value) : '' })} />
            </div>
          </div>

          <div>
            <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">HSN Code</label>
            <input type="text" value={formData.hsnCode} placeholder="e.g. 0501040165"
              className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-mono"
              onChange={e => setFormData({ ...formData, hsnCode: e.target.value })} />
          </div>

          <div>
            <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Description</label>
            <textarea rows={2} value={formData.description} placeholder="Short description shown when adding this part to a Work Order"
              className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-medium resize-none"
              onChange={e => setFormData({ ...formData, description: e.target.value })} />
          </div>

          <div>
            <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Preferred Supplier</label>
            <select value={formData.preferredSupplierId}
              className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl outline-none focus:border-indigo-500 font-bold"
              onChange={e => setFormData({ ...formData, preferredSupplierId: e.target.value ? Number(e.target.value) : '' })}>
              <option value="">None — auto-shortage PO uses the first certified supplier</option>
              {/* Only active suppliers can be picked. A part whose current preferred supplier was
                  deactivated later still shows it (marked) so the saved value isn't silently lost. */}
              {suppliers.filter(s => s.active || s.id === formData.preferredSupplierId).map(s => (
                <option key={s.id} value={s.id}>
                  {s.name} ({s.vendorCode}){!s.active ? ' (deactivated)' : ''}
                </option>
              ))}
            </select>
            <p className="text-[10px] text-slate-400 mt-1 font-medium">
              If a Work Order needs more than what's APPROVED in stock, a shortage PO is auto-raised to this supplier.
            </p>
          </div>

          <div className="p-4 bg-slate-50 rounded-xl border border-slate-100 space-y-3">
            <label className="text-xs font-bold text-slate-500 uppercase block tracking-wider">Approved Suppliers</label>
            {approvedSuppliers.length === 0 ? (
              <p className="text-xs text-slate-400">
                {canManageApprovedSuppliers ? 'No approved suppliers yet — add one below.' : 'No approved suppliers yet.'}
              </p>
            ) : (
              <div className="space-y-1.5">
                {approvedSuppliers.map(as => {
                  const s = suppliers.find(x => x.id === as.supplierId);
                  return (
                    <div key={as.supplierId} className="flex items-center justify-between gap-2 bg-white px-3 py-2 rounded-lg border border-slate-200">
                      <span className="text-sm font-semibold text-slate-700 truncate">
                        {s ? `${s.name} (${s.vendorCode})` : `Supplier #${as.supplierId}`}
                      </span>
                      {canManageApprovedSuppliers && (
                        <div className="flex items-center gap-2 shrink-0">
                          <button type="button" onClick={() => handleMarkPreferred(as.supplierId)}
                            title={as.preferred ? 'Preferred supplier' : 'Mark as preferred'}
                            className={as.preferred ? 'text-amber-500' : 'text-slate-300 hover:text-amber-500'}>
                            <Star size={16} fill={as.preferred ? 'currentColor' : 'none'} />
                          </button>
                          <button type="button" onClick={() => handleRemoveApprovedSupplier(as.supplierId)}
                            title="Remove" className="text-slate-300 hover:text-red-600">
                            <Trash2 size={16} />
                          </button>
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
            {canManageApprovedSuppliers && (
              <div className="flex gap-2">
                <select value={addSupplierId}
                  className="flex-1 px-3 py-2 bg-white border border-slate-200 rounded-lg text-sm outline-none focus:border-indigo-500"
                  onChange={e => setAddSupplierId(e.target.value ? Number(e.target.value) : '')}>
                  <option value="">Add an approved supplier...</option>
                  {suppliers.filter(s => s.active && !approvedSuppliers.some(as => as.supplierId === s.id)).map(s => (
                    <option key={s.id} value={s.id}>{s.name} ({s.vendorCode})</option>
                  ))}
                </select>
                <button type="button" onClick={handleAddApprovedSupplier} disabled={!addSupplierId}
                  className="px-3 py-2 bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-bold rounded-lg transition-all disabled:opacity-50">
                  Add
                </button>
              </div>
            )}
          </div>

          <div className="p-4 bg-slate-50 rounded-xl border border-slate-100 space-y-3">
            <label className="text-xs font-bold text-slate-500 uppercase block tracking-wider">
              Alternate / Substitute Parts (PMA / TSO)
            </label>
            {alternates.length === 0 ? (
              <p className="text-xs text-slate-400">No alternates configured.</p>
            ) : (
              <div className="space-y-1.5">
                {alternates.map(a => (
                  <div key={a.id} className="flex items-center justify-between gap-2 bg-white px-3 py-2 rounded-lg border border-slate-200">
                    <div className="min-w-0">
                      <div className="text-xs font-bold text-slate-800 truncate">
                        {a.alternateSkuCode} · {a.alternatePartName} (Rev {a.alternateRevision || 'A'})
                      </div>
                      <div className="text-[10px] text-slate-500">
                        {a.alternateType}{a.approvalRef ? ` · Ref: ${a.approvalRef}` : ''}
                      </div>
                    </div>
                    <button type="button" onClick={() => handleRemoveAlternate(a)}
                      className="text-slate-300 hover:text-red-600 shrink-0">
                      <Trash2 size={15} />
                    </button>
                  </div>
                ))}
              </div>
            )}
            <div className="grid grid-cols-1 gap-2">
              <div className="flex gap-2">
                <select value={newAltPartId}
                  className="flex-1 px-3 py-2 bg-white border border-slate-200 rounded-lg text-xs outline-none focus:border-indigo-500"
                  onChange={e => setNewAltPartId(e.target.value ? Number(e.target.value) : '')}>
                  <option value="">Select alternate part...</option>
                  {allParts.filter(p => p.id !== part.id && !alternates.some(a => a.alternatePartId === p.id)).map(p => (
                    <option key={p.id} value={p.id}>{p.serialNumber} · {p.name} (Rev {p.revision || 'A'})</option>
                  ))}
                </select>
                <select value={newAltType}
                  className="px-2 py-2 bg-white border border-slate-200 rounded-lg text-xs font-bold outline-none"
                  onChange={e => setNewAltType(e.target.value as AlternateType)}>
                  <option value="SUBSTITUTE">SUBSTITUTE</option>
                  <option value="ALTERNATE">ALTERNATE</option>
                  <option value="PMA">PMA</option>
                  <option value="TSO">TSO</option>
                </select>
              </div>
              <div className="flex gap-2">
                <input type="text" value={newAltRef} placeholder="Approval ref (e.g. FAA-PMA-123 / DER)"
                  className="flex-1 px-3 py-2 bg-white border border-slate-200 rounded-lg text-xs outline-none focus:border-indigo-500"
                  onChange={e => setNewAltRef(e.target.value)} />
                <button type="button" onClick={handleAddAlternate} disabled={!newAltPartId}
                  className="px-3 py-2 bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold rounded-lg disabled:opacity-50">
                  Link
                </button>
              </div>
            </div>
          </div>

          <div className="p-4 bg-slate-50 rounded-xl border border-slate-100 space-y-3">
            <label className="text-xs font-bold text-slate-500 uppercase flex items-center gap-1.5 tracking-wider">
              <FileText size={13} /> Controlled Drawings, CAD & CNC Programs
            </label>
            {docAccessError ? (
              <div className="p-3 bg-red-50 border border-red-200 rounded-xl flex items-start gap-2 text-xs text-red-800">
                <Lock size={15} className="text-red-600 shrink-0 mt-0.5" />
                <div>
                  <div className="font-black uppercase tracking-wider text-[10px]">Trade Compliance Gate Locked</div>
                  <div className="mt-0.5 font-medium">{docAccessError}</div>
                </div>
              </div>
            ) : documents.length === 0 ? (
              <p className="text-xs text-slate-400">No controlled documents attached yet.</p>
            ) : (
              <div className="space-y-1.5">
                {documents.map(d => (
                  <div key={d.id} className="bg-white px-3 py-2 rounded-lg border border-slate-200 flex items-center justify-between gap-2">
                    <div className="min-w-0">
                      <div className="text-xs font-bold text-slate-800 truncate">
                        {d.docNumber} · {d.title} <span className="font-mono text-[10px] text-indigo-600">(Rev {d.partRevision})</span>
                      </div>
                      <div className="text-[10px] text-slate-500 truncate">
                        {d.docType} · {d.status} · SHA256: {d.sha256Checksum.slice(0, 12)}...
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      {d.status === 'DRAFT' && (
                        <button type="button" onClick={() => handleReleaseDoc(d.id)} title="Release & Lock"
                          className="px-2 py-1 bg-emerald-50 text-emerald-700 rounded text-[10px] font-bold flex items-center gap-1">
                          <Lock size={11} /> Release
                        </button>
                      )}
                      <button type="button" onClick={() => handleDownloadDoc(d)} title="Download"
                        className="p-1.5 text-slate-500 hover:text-indigo-600">
                        <Download size={14} />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
            <div className="grid grid-cols-2 gap-2">
              <select value={docType} onChange={e => setDocType(e.target.value as ControlledDocType)}
                className="px-2.5 py-2 bg-white border border-slate-200 rounded-lg text-xs font-bold">
                <option value="DRAWING">DRAWING (.pdf)</option>
                <option value="CAD_MODEL">CAD_MODEL (.step/.igs)</option>
                <option value="CNC_PROGRAM">CNC_PROGRAM (.nc/.gcode)</option>
                <option value="WORK_INSTRUCTION">WORK_INSTRUCTION</option>
                <option value="SPECIFICATION">SPECIFICATION</option>
              </select>
              <input type="text" value={docTitle} onChange={e => setDocTitle(e.target.value)}
                placeholder="Document title" className="px-2.5 py-2 bg-white border border-slate-200 rounded-lg text-xs" />
            </div>
            <div className="flex gap-2 items-center">
              <input key={fileInputKey} type="file" onChange={e => setDocFile(e.target.files?.[0] || null)}
                className="flex-1 text-xs text-slate-600" disabled={!!docAccessError} />
              <button type="button" onClick={handleUploadDocument} disabled={!docFile || uploadingDoc || !!docAccessError}
                className="px-3 py-2 bg-indigo-600 text-white rounded-lg text-xs font-bold flex items-center gap-1 disabled:opacity-50">
                <Upload size={13} /> {uploadingDoc ? 'Uploading...' : 'Upload'}
              </button>
            </div>
          </div>

          {/* Step 5A: Export Control Classification */}
          <div className="p-4 bg-red-50/40 rounded-xl border border-red-100 space-y-3">
            <div className="flex items-center justify-between gap-2">
              <label className="text-xs font-black text-red-900 uppercase tracking-wider">Export Control (ITAR / EAR)</label>
              <label className="flex items-center gap-1.5 text-xs font-bold text-slate-700 cursor-pointer">
                <input type="checkbox" checked={formData.exportControlled}
                  onChange={e => {
                    const checked = e.target.checked;
                    setFormData({
                      ...formData,
                      exportControlled: checked,
                      exportControlRegime: !checked ? 'NONE' : (formData.exportControlRegime === 'NONE' ? 'EAR' : formData.exportControlRegime),
                      minimumClearanceLevel: !checked ? 'STANDARD' : (formData.minimumClearanceLevel === 'STANDARD' ? 'EXPORT_CONTROLLED' : formData.minimumClearanceLevel),
                    });
                  }} />
                Controlled
              </label>
            </div>
            <div className="grid grid-cols-1 gap-2">
              <div className="grid grid-cols-2 gap-2">
                <select value={formData.exportControlRegime}
                  onChange={e => {
                    const regime = e.target.value as 'NONE' | 'EAR' | 'ITAR';
                    setFormData({
                      ...formData,
                      exportControlRegime: regime,
                      exportControlled: regime !== 'NONE',
                      minimumClearanceLevel: regime === 'ITAR'
                        ? 'ITAR_RESTRICTED'
                        : regime === 'EAR'
                          ? 'EXPORT_CONTROLLED'
                          : 'STANDARD',
                    });
                  }}
                  className="px-3 py-2 bg-white border border-slate-200 rounded-lg text-xs font-bold">
                  <option value="NONE">NONE</option>
                  <option value="EAR">EAR (Dual-Use)</option>
                  <option value="ITAR">ITAR (Defense)</option>
                </select>
                <select value={formData.minimumClearanceLevel}
                  onChange={e => setFormData({ ...formData, minimumClearanceLevel: e.target.value as any })}
                  className="px-3 py-2 bg-white border border-slate-200 rounded-lg text-xs font-bold">
                  <option value="STANDARD">STANDARD</option>
                  <option value="EXPORT_CONTROLLED">EXPORT_CONTROLLED</option>
                  <option value="ITAR_RESTRICTED">ITAR_RESTRICTED</option>
                </select>
              </div>
              <input type="text" value={formData.eccnOrUsmlCode} placeholder="ECCN / USML code (e.g. USML Cat VIII)"
                onChange={e => setFormData({ ...formData, eccnOrUsmlCode: e.target.value })}
                className="px-3 py-2 bg-white border border-slate-200 rounded-lg text-xs font-mono" />
            </div>
          </div>

          {/* ERP notice — explain why stock fields are not here */}
          <div className="p-4 bg-amber-50 rounded-xl border border-amber-100 flex gap-3">
            <ShieldAlert size={18} className="text-amber-500 mt-0.5 shrink-0" />
            <p className="text-[10px] leading-relaxed text-amber-700 font-medium">
              Physical quantities, batch assignments, and QA statuses are managed via
              <strong> Stock Adjustments</strong> and <strong>QA Decisions</strong> to maintain ledger integrity.
            </p>
          </div>

        </div>
          <div className="flex gap-3 p-6 pt-4 border-t border-slate-100 shrink-0">
            <button type="button" onClick={onClose} className="flex-1 py-3 text-slate-500 font-bold text-sm hover:bg-slate-50 rounded-xl transition-all">
              Cancel
            </button>
            <button type="submit" className="flex-[2] bg-slate-900 text-white py-3 rounded-xl font-bold hover:bg-black transition-all active:scale-[0.98] shadow-lg">
              Update Master Record
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
