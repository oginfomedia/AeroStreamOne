import React, { useState, useEffect } from 'react';
import { useLocation, Link } from 'react-router-dom';
import { ShoppingCart, Plus, RefreshCw, Trash2, Edit3, ChevronDown, ChevronRight, AlertTriangle, ShieldCheck, Globe, Lock, Download, FileText, Truck, CheckCircle2, Search, X } from 'lucide-react';
import { SearchableSelect } from '../components/SearchableSelect';
import toast from 'react-hot-toast';
import procurementApi from '../api/procurementAxios';
import api from '../api/axios';
import { Supplier, PurchaseOrderResponse, PurchaseOrderRequest, POLineItemDTO, OrganizationProfile, PurchaseRequisition, ExportLicence, ExportLicenceRequest, SupplierAsn, SupplierPoDocument } from '../types/procurement';
import { MaterialReceiptFromPOModal } from '../components/MaterialReceiptFromPOModal';
import { POApprovalModal } from '../components/POApprovalModal';
import { ReceiptModal } from '../components/ReceiptModal';
import { POReceiptDocument } from '../components/POReceiptDocument';
import { Part, isPurchasable, MaterialReceipt } from '../types/inventory';
import { useAuth } from '../context/AuthContext';
import { CAN_MANAGE_PROCUREMENT, CAN_APPROVE_PROCUREMENT, CAN_MANAGE_PARTS, CAN_VIEW_EXPORT_LICENCES, hasAnyRole } from '../utils/permissions';
import { numVal, parseNum } from '../utils/numberInput';

type POLineItemForm = Omit<POLineItemDTO, 'quantity' | 'unitPrice'> & {
  quantity: number | '';
  unitPrice: number | '';
};

const ProcurementOrders = () => {
  const { user } = useAuth();
  const canManage = hasAnyRole(user?.roles, CAN_MANAGE_PROCUREMENT);
  const canApprove = hasAnyRole(user?.roles, CAN_APPROVE_PROCUREMENT);
  const canReceiveMaterial = hasAnyRole(user?.roles, CAN_MANAGE_PARTS);
  // STORE_KEEPER reaches this page read-only; it has no access to PRs or export licences,
  // so those calls are skipped (procurementApi toasts every 403).
  const canViewLicences = hasAnyRole(user?.roles, CAN_VIEW_EXPORT_LICENCES);
  const [orders, setOrders] = useState<PurchaseOrderResponse[]>([]);
  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [parts, setParts] = useState<Part[]>([]);
  // Gate receipts still waiting for a GRN — keyed by PO number, so a PO whose goods are
  // already at the gate doesn't offer "Record Material Receipt" a second time.
  const [pendingGateReceipts, setPendingGateReceipts] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(false);
  const [showModal, setShowModal] = useState(false);
  const [selectedPOForGRN, setSelectedPOForGRN] = useState<PurchaseOrderResponse | null>(null);
  const [selectedPOForApproval, setSelectedPOForApproval] = useState<PurchaseOrderResponse | null>(null);
  const [editingPO, setEditingPO] = useState<PurchaseOrderResponse | null>(null);
  const [expandedId, setExpandedId] = useState<number | null>(null);
  const [asnsByPo, setAsnsByPo] = useState<Record<number, SupplierAsn[]>>({});
  const [docsByPo, setDocsByPo] = useState<Record<number, SupplierPoDocument[]>>({});
  const [selectedPOForReceipt, setSelectedPOForReceipt] = useState<PurchaseOrderResponse | null>(null);
  const [orgProfile, setOrgProfile] = useState<OrganizationProfile | null>(null);
  const [activeTab, setActiveTab] = useState<'orders' | 'licences'>('orders');
  const [poSearch, setPoSearch] = useState('');
  const [exportLicences, setExportLicences] = useState<ExportLicence[]>([]);
  const [showLicenceModal, setShowLicenceModal] = useState(false);
  const [editingLicence, setEditingLicence] = useState<ExportLicence | null>(null);
  const [licenceForm, setLicenceForm] = useState<ExportLicenceRequest>({
    licenceNumber: '',
    licenceType: 'DSP_5',
    regime: 'ITAR',
    authority: 'DDTC',
    eccnOrUsmlCategory: '',
    destinationCountry: '',
    endUserName: '',
    screeningStatus: 'PENDING',
    screeningNotes: '',
    authorizedQty: undefined,
    authorizedValue: undefined,
    currency: 'USD',
    issueDate: '',
    expiryDate: '',
    status: 'ACTIVE',
    notes: '',
  });
  const canScreenEndUsers = hasAnyRole(user?.roles, ['MANAGER', 'ADMIN']);

  const location = useLocation();
  const state = location.state as { prefillItems?: any[], woNumber?: string } | null;

  // Form State
  const [supplierId, setSupplierId] = useState<number | ''>('');
  const [purchaseRequisitionId, setPurchaseRequisitionId] = useState<number | ''>('');
  const [availablePrs, setAvailablePrs] = useState<PurchaseRequisition[]>([]);
  const [deliveryDate, setDeliveryDate] = useState('');
  const [currency, setCurrency] = useState('USD');
  const [remarks, setRemarks] = useState('');
  const [items, setItems] = useState<POLineItemForm[]>([
    { skuCode: '', quantity: '', unitPrice: '', uom: 'PCS' }
  ]);
  const [shipToName, setShipToName] = useState('');
  const [shipToAddress, setShipToAddress] = useState('');
  const [shipToState, setShipToState] = useState('');
  const [shipToStateCode, setShipToStateCode] = useState('');
  const [paymentTerms, setPaymentTerms] = useState('');
  const [payment, setPayment] = useState('');
  const [deliveryTerms, setDeliveryTerms] = useState('');
  const [exciseDuty, setExciseDuty] = useState('');
  const [termsAndConditions, setTermsAndConditions] = useState('');
  // Step 5B: AS9100 §8.4 Flow-Down & Export Compliance
  const [requireCoc, setRequireCoc] = useState(true);
  const [requireCounterfeitPrevention, setRequireCounterfeitPrevention] = useState(true);
  const [requireRightOfAccess, setRequireRightOfAccess] = useState(true);
  const [requireRecordRetention, setRequireRecordRetention] = useState(true);
  const [minShelfLifePercent, setMinShelfLifePercent] = useState<number | ''>('');
  const [flowDownNotes, setFlowDownNotes] = useState('');
  const [exportLicenceId, setExportLicenceId] = useState<number | ''>('');
  const [endUserName, setEndUserName] = useState('');
  const [endUserCountry, setEndUserCountry] = useState('');
  const [endUseStatement, setEndUseStatement] = useState('');

  const fetchData = async () => {
    setLoading(true);
    try {
      // Assuming a GET /purchase-orders endpoint exists, otherwise we just handle creation for now
      // Since we didn't explicitly implement GET /purchase-orders in backend, we'll gracefully handle 404s
      const [suppRes, orderRes, partsRes, orgRes, prRes, licRes] = await Promise.allSettled([
        procurementApi.get('/suppliers'),
        procurementApi.get('/purchase-orders'),
        api.get('/inventory'),
        procurementApi.get('/organization-profile'),
        canManage ? procurementApi.get('/purchase-requisitions') : Promise.reject(new Error('skipped')),
        canViewLicences ? procurementApi.get('/purchase-orders/export-licences') : Promise.reject(new Error('skipped')),
      ]);

      // Separate call so a store-side failure never blocks the PO list itself.
      api.get('/inventory/material-receipts').then(res => {
        const map: Record<string, string> = {};
        (res.data.data as MaterialReceipt[]).forEach(mr => {
          if (mr.poNumber && mr.status === 'RECEIVED_AT_GATE') map[mr.poNumber] = mr.mrNumber;
        });
        setPendingGateReceipts(map);
      }).catch(() => {});

      if (suppRes.status === 'fulfilled') setSuppliers(suppRes.value.data);
      if (orderRes.status === 'fulfilled') setOrders(orderRes.value.data);
      // PO line items must reference a real inventory SKU, otherwise GRN part-ID
      // resolution fails later — this list is what the item picker is built from.
      if (partsRes.status === 'fulfilled') setParts(partsRes.value.data.data);
      if (orgRes.status === 'fulfilled') setOrgProfile(orgRes.value.data);
      // Only DRAFT PRs are "approved and ready" — see the PR approval workflow (Fix 3):
      // a PR only reaches DRAFT after being approved from PENDING_APPROVAL.
      if (prRes.status === 'fulfilled') setAvailablePrs(prRes.value.data.filter((pr: PurchaseRequisition) => pr.status === 'DRAFT'));
      if (licRes.status === 'fulfilled') setExportLicences(licRes.value.data);
    } catch (err) {
      console.error(err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
  }, []);

  useEffect(() => {
    if (canManage && state?.prefillItems && state.prefillItems.length > 0) {
      setItems(state.prefillItems.map(i => ({ skuCode: i.skuCode, quantity: i.quantity, unitPrice: '', uom: 'PCS' })));
      setShowModal(true);
      if (state.woNumber) {
        setRemarks(`Material shortage for Work Order: ${state.woNumber}`);
      }
      // Clear state so it doesn't reopen on refresh
      window.history.replaceState({}, document.title);
    }
  }, [state]);

  const resetForm = () => {
    setSupplierId('');
    setPurchaseRequisitionId('')
    setDeliveryDate('');
    setCurrency('USD');
    setRemarks('');
    setItems([{ skuCode: '', quantity: '', unitPrice: '', uom: 'PCS' }]);
    // Ship-to defaults to our own address (goods normally arrive at our own site);
    // payment/delivery/excise/T&C default to the Organization Profile's boilerplate —
    // all editable per PO from here.
    setShipToName(orgProfile?.companyName || '');
    setShipToAddress(orgProfile?.addressLine || '');
    setShipToState(orgProfile?.state || '');
    setShipToStateCode(orgProfile?.stateCode || '');
    setPaymentTerms(orgProfile?.defaultPaymentTerms || '');
    setPayment(orgProfile?.defaultPayment || '');
    setDeliveryTerms(orgProfile?.defaultDeliveryTerms || '');
    setExciseDuty(orgProfile?.defaultExciseDuty || '');
    setTermsAndConditions(orgProfile?.termsAndConditions || '');
    setRequireCoc(true);
    setRequireCounterfeitPrevention(true);
    setRequireRightOfAccess(true);
    setRequireRecordRetention(true);
    setMinShelfLifePercent('');
    setFlowDownNotes('');
    setExportLicenceId('');
    setEndUserName('');
    setEndUserCountry('');
    setEndUseStatement('');
  };

  const handleOpenCreate = () => {
    setEditingPO(null);
    resetForm();
    setShowModal(true);
  };

  // Only DRAFT POs can be edited (enforced server-side too) — this is what fixes a PO
  // that was created with a bad SKU per the GRN "could not resolve" error.
  const handleOpenEdit = (po: PurchaseOrderResponse) => {
    setEditingPO(po);
    setSupplierId(po.supplierId);
    setPurchaseRequisitionId(po.sourcePurchaseRequisitionId || '');
    setDeliveryDate(po.deliveryDate ? new Date(po.deliveryDate).toISOString().slice(0, 16) : '');
    setCurrency(po.currency || 'USD');
    setRemarks(po.remarks || '');
    setItems(po.items.map(i => ({ ...i })));
    setShipToName(po.shipToName || '');
    setShipToAddress(po.shipToAddress || '');
    setShipToState(po.shipToState || '');
    setShipToStateCode(po.shipToStateCode || '');
    setPaymentTerms(po.paymentTerms || '');
    setPayment(po.payment || '');
    setDeliveryTerms(po.deliveryTerms || '');
    setExciseDuty(po.exciseDuty || '');
    setTermsAndConditions(po.termsAndConditions || '');
    setRequireCoc(po.requireCoc ?? true);
    setRequireCounterfeitPrevention(po.requireCounterfeitPrevention ?? true);
    setRequireRightOfAccess(po.requireRightOfAccess ?? true);
    setRequireRecordRetention(po.requireRecordRetention ?? true);
    setMinShelfLifePercent(po.minShelfLifePercent ?? '');
    setFlowDownNotes(po.flowDownNotes || '');
    setExportLicenceId(po.exportLicenceId || '');
    setEndUserName(po.endUserName || '');
    setEndUserCountry(po.endUserCountry || '');
    setEndUseStatement(po.endUseStatement || '');
    setShowModal(true);
  };

  const handleDelete = async (po: PurchaseOrderResponse) => {
    if (!window.confirm(`Delete draft PO ${po.poNumber}? This cannot be undone.`)) return;
    try {
      await procurementApi.delete(`/purchase-orders/${po.id}`);
      toast.success(`${po.poNumber} deleted.`);
      setOrders(orders.filter(o => o.id !== po.id));
    } catch (err) {
      console.error(err);
    }
  };

  const handleAddItem = () => {
    setItems([...items, { skuCode: '', quantity: '', unitPrice: '', uom: 'PCS' }]);
  };

  const handleRemoveItem = (index: number) => {
    setItems(items.filter((_, i) => i !== index));
  };

  const handleItemChange = (index: number, field: keyof POLineItemForm, value: string | number) => {
    const newItems = [...items];
    newItems[index] = { ...newItems[index], [field]: value };
    if (field === 'skuCode') {
      // HSN/tax rate are product-classification facts, not PO-negotiated — snapshot
      // them straight from the Part item master (unitPrice stays manually entered).
      const part = parts.find(p => p.serialNumber === value);
      newItems[index].hsnCode = part?.hsnCode || undefined;
      newItems[index].taxRatePercent = part?.taxRatePercent ?? undefined;
      newItems[index].description = part?.description || undefined;
    }
    setItems(newItems);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!supplierId) {
      toast.error('Please select a supplier');
      return;
    }
    if (!purchaseRequisitionId) {
      toast.error('Every PO must originate from an approved Purchase Requisition (PUR-BR-002).');
      return;
    }

    const payload: PurchaseOrderRequest = {
      supplierId: Number(supplierId),
      purchaseRequisitionId: Number(purchaseRequisitionId),
      deliveryDate: deliveryDate ? new Date(deliveryDate).toISOString() : new Date().toISOString(),
      currency,
      remarks,
      shipToName: shipToName || undefined,
      shipToAddress: shipToAddress || undefined,
      shipToState: shipToState || undefined,
      shipToStateCode: shipToStateCode || undefined,
      paymentTerms: paymentTerms || undefined,
      payment: payment || undefined,
      deliveryTerms: deliveryTerms || undefined,
      exciseDuty: exciseDuty || undefined,
      termsAndConditions: termsAndConditions || undefined,
      requireCoc,
      requireCounterfeitPrevention,
      requireRightOfAccess,
      requireRecordRetention,
      minShelfLifePercent: minShelfLifePercent === '' ? undefined : Number(minShelfLifePercent),
      flowDownNotes: flowDownNotes.trim() || undefined,
      exportLicenceId: exportLicenceId ? Number(exportLicenceId) : undefined,
      endUserName: endUserName.trim() || undefined,
      endUserCountry: endUserCountry.trim().toUpperCase() || undefined,
      endUseStatement: endUseStatement.trim() || undefined,
      items: items.map(item => ({
        ...item,
        quantity: Number(item.quantity),
        unitPrice: Number(item.unitPrice)
      }))
    };

    try {
      if (editingPO) {
        const res = await procurementApi.put<PurchaseOrderResponse>(`/purchase-orders/${editingPO.id}`, payload);
        toast.success(`${res.data.poNumber} updated.`);
        setOrders(orders.map(o => o.id === editingPO.id ? res.data : o));
      } else {
        const res = await procurementApi.post<PurchaseOrderResponse>('/purchase-orders', payload);
        toast.success('Purchase Order created successfully!');
        if (res.data.duplicateWarning) {
          toast(res.data.duplicateWarning, { icon: '⚠️', duration: 6000 });
        }
        setOrders([res.data, ...orders]);
      }
      setShowModal(false);
      setEditingPO(null);
      resetForm();
      fetchData();
    } catch (err) {
      console.error(err);
    }
  };

  const handleToggleExpand = (poId: number) => {
    const next = expandedId === poId ? null : poId;
    setExpandedId(next);
    if (next) {
      procurementApi.get<SupplierAsn[]>(`/purchase-orders/${poId}/asns`)
        .then(res => setAsnsByPo(prev => ({ ...prev, [poId]: res.data || [] })))
        .catch(() => {});
      procurementApi.get<SupplierPoDocument[]>(`/purchase-orders/${poId}/documents`)
        .then(res => setDocsByPo(prev => ({ ...prev, [poId]: res.data || [] })))
        .catch(() => {});
    }
  };

  const handleDownloadSupplierDoc = async (doc: SupplierPoDocument) => {
    try {
      const res = await procurementApi.get(`/purchase-orders/documents/${doc.id}/download`, { responseType: 'blob' });
      const url = window.URL.createObjectURL(res.data);
      const a = document.createElement('a');
      a.href = url;
      a.download = doc.fileName;
      a.click();
      window.URL.revokeObjectURL(url);
    } catch {
      toast.error('Failed to download supplier document.');
    }
  };

  const handleClosePo = async (po: PurchaseOrderResponse) => {
    const closureNotes = window.prompt(
      `Formally close ${po.poNumber} (${po.status})?\nOptional closure remarks (e.g. "All accepted & reconciled" or "Short-closed per buyer"):`,
      ''
    );
    if (closureNotes === null) return;
    try {
      const res = await procurementApi.post<PurchaseOrderResponse>(`/purchase-orders/${po.id}/close`, {
        remarks: closureNotes.trim() || undefined,
      });
      toast.success(`${po.poNumber} formally closed.`);
      setOrders(orders.map(o => o.id === po.id ? res.data : o));
    } catch (err) {
      console.error(err);
    }
  };

  const openCreateLicence = () => {
    setEditingLicence(null);
    setLicenceForm({
      licenceNumber: '',
      licenceType: 'DSP_5',
      regime: 'ITAR',
      authority: 'DDTC',
      eccnOrUsmlCategory: '',
      destinationCountry: '',
      endUserName: '',
      screeningStatus: 'PENDING',
      screeningNotes: '',
      authorizedQty: undefined,
      authorizedValue: undefined,
      currency: 'USD',
      issueDate: '',
      expiryDate: '',
      status: 'ACTIVE',
      notes: '',
    });
    setShowLicenceModal(true);
  };

  const openEditLicence = (lic: ExportLicence) => {
    setEditingLicence(lic);
    setLicenceForm({
      licenceNumber: lic.licenceNumber,
      licenceType: lic.licenceType,
      regime: lic.regime,
      authority: lic.authority || '',
      eccnOrUsmlCategory: lic.eccnOrUsmlCategory || '',
      destinationCountry: lic.destinationCountry || '',
      endUserName: lic.endUserName || '',
      screeningStatus: lic.screeningStatus,
      screeningNotes: lic.screeningNotes || '',
      authorizedQty: lic.authorizedQty ?? undefined,
      authorizedValue: lic.authorizedValue ?? undefined,
      currency: lic.currency || 'USD',
      issueDate: lic.issueDate || '',
      expiryDate: lic.expiryDate,
      status: lic.status,
      notes: lic.notes || '',
    });
    setShowLicenceModal(true);
  };

  const handleSaveLicence = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const payload: ExportLicenceRequest = {
        ...licenceForm,
        licenceNumber: licenceForm.licenceNumber.trim().toUpperCase(),
        destinationCountry: licenceForm.destinationCountry?.trim().toUpperCase() || undefined,
        issueDate: licenceForm.issueDate || undefined,
      };
      if (editingLicence) {
        await procurementApi.put(`/purchase-orders/export-licences/${editingLicence.id}`, payload);
        toast.success('Export licence updated.');
      } else {
        await procurementApi.post('/purchase-orders/export-licences', payload);
        toast.success('Export licence registered.');
      }
      setShowLicenceModal(false);
      fetchData();
    } catch (err) {
      console.error(err);
    }
  };

  const handleScreenLicence = async (lic: ExportLicence, nextStatus: 'CLEAR' | 'HOLD' | 'DENIED') => {
    const notes = window.prompt(
      `Set End-User Screening for ${lic.licenceNumber} (${lic.endUserName || 'N/A'}) to ${nextStatus}.\nOptional screening notes:`,
      lic.screeningNotes || ''
    );
    if (notes === null) return;
    try {
      await procurementApi.post(`/purchase-orders/export-licences/${lic.id}/screen`, {
        screeningStatus: nextStatus,
        screeningNotes: notes.trim(),
      });
      toast.success(`Screening updated to ${nextStatus}.`);
      fetchData();
    } catch (err) {
      console.error(err);
    }
  };

  const handleUpdateStatus = async (id: number, status: string) => {
    try {
      const res = await procurementApi.put(`/purchase-orders/${id}/status`, null, {
        params: { status }
      });
      toast.success(`PO status updated to ${status}!`);
      setOrders(orders.map(o => o.id === id ? res.data : o));
    } catch (err) {
      console.error(err);
    }
  };

  // PUR-BR-001: evaluates the approval matrix; either starts the chain or auto-approves
  const handleSubmitForApproval = async (id: number) => {
    try {
      const res = await procurementApi.post<PurchaseOrderResponse>(`/purchase-orders/${id}/submit`);
      toast.success(
        res.data.status === 'APPROVED'
          ? 'No approval required for this amount — PO approved automatically.'
          : `Submitted — awaiting Level ${res.data.currentApprovalLevel} approval.`
      );
      setOrders(orders.map(o => o.id === id ? res.data : o));
    } catch (err) {
      console.error(err);
    }
  };

  // QA rejected part of a shipment — pre-fill a fresh draft PO for just the rejected
  // quantity so the shortfall it left behind (especially one raised from a WO shortage)
  // can actually be re-ordered instead of silently staying unresolved.
  const handleRaiseReplacementPO = (order: PurchaseOrderResponse, item: POLineItemDTO) => {
    setEditingPO(null);
    setSupplierId(order.supplierId);
    setDeliveryDate('');
    setCurrency(order.currency || 'USD');
    setRemarks(
      `Replacement for ${item.rejectedQuantity} unit(s) of ${item.skuCode} rejected under NCR ${item.ncrNumber} (original PO: ${order.poNumber})` +
      (order.sourceWoNumber ? ` — Work Order: ${order.sourceWoNumber}` : '')
    );
    setItems([{
      skuCode: item.skuCode,
      quantity: item.rejectedQuantity || 0,
      unitPrice: item.unitPrice,
      uom: item.uom,
      replacementForNcrNumber: item.ncrNumber,
    }]);
    setShowModal(true);
  };

  // A replacement PO was already raised for this NCR if any (non-cancelled) order has a
  // line item tagged with it — checked against `orders`, already loaded in state, so this
  // needs no extra API call.
  const findReplacementPO = (ncrNumber: string) =>
    orders.find(o => o.status !== 'CANCELLED' &&
      o.items.some(i => i.replacementForNcrNumber === ncrNumber));

  // PO list search: matches PO no., supplier, status, WO, SKU and item name; every typed
  // word must match. PO numbers / suppliers that START with the text are listed first.
  const visibleOrders = (() => {
    const q = poSearch.trim().toLowerCase();
    if (!q) return orders;
    const partName = new Map(parts.map(p => [p.serialNumber, p.name]));
    const tokens = q.split(/\s+/);
    return orders
      .map(o => {
        const head = `${o.poNumber} ${o.supplierName ?? ''}`.toLowerCase();
        const hay = [
          head, o.status, o.sourceWoNumber, o.exportLicenceNumber, o.remarks,
          ...(o.items ?? []).flatMap(i => [i.skuCode, partName.get(i.skuCode)]),
        ].filter(Boolean).join(' ').toLowerCase();
        if (!tokens.every(t => hay.includes(t))) return null;
        const score = o.poNumber.toLowerCase().startsWith(q) || (o.supplierName ?? '').toLowerCase().startsWith(q) ? 0
          : head.includes(q) ? 1 : 2;
        return { o, score };
      })
      .filter((x): x is { o: PurchaseOrderResponse; score: number } => x !== null)
      .sort((a, b) => a.score - b.score)
      .map(x => x.o);
  })();

  return (
    <div className="space-y-6">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-2xl font-black text-slate-900 tracking-tight">Purchase Orders</h1>
          <p className="text-slate-500 text-sm font-medium mt-1">
            {canManage ? 'Draft and track supplier orders' : 'View supplier orders and record material receipts (read-only)'}
          </p>
        </div>
        <div className="flex gap-3">
          <div className="flex bg-slate-100 p-1 rounded-xl">
            <button onClick={() => setActiveTab('orders')}
              className={`px-3 py-1.5 text-xs font-black rounded-lg transition-all ${activeTab === 'orders' ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-500'}`}>
              Purchase Orders ({orders.length})
            </button>
            {canViewLicences && (
            <button onClick={() => setActiveTab('licences')}
              className={`px-3 py-1.5 text-xs font-black rounded-lg transition-all flex items-center gap-1.5 ${activeTab === 'licences' ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-500'}`}>
              <Globe size={13} /> Export Licences ({exportLicences.length})
            </button>
            )}
          </div>
          <button
            onClick={fetchData}
            className="p-2 text-slate-400 hover:text-slate-600 hover:bg-slate-100 rounded-xl transition-all"
          >
            <RefreshCw size={20} className={loading ? 'animate-spin' : ''} />
          </button>
          {canManage && activeTab === 'orders' && (
            <button
              onClick={handleOpenCreate}
              className="flex items-center gap-2 px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white text-sm font-bold rounded-xl transition-all shadow-lg shadow-blue-600/20"
            >
              <Plus size={18} />
              Draft PO
            </button>
          )}
          {canManage && activeTab === 'licences' && (
            <button
              onClick={openCreateLicence}
              className="flex items-center gap-2 px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-bold rounded-xl transition-all shadow-lg shadow-indigo-600/20"
            >
              <Plus size={18} />
              New Export Licence
            </button>
          )}
        </div>
      </div>

      {activeTab === 'licences' ? (
        <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 font-semibold uppercase text-xs tracking-wider">
                <tr>
                  <th className="px-6 py-4">Licence / TAA</th>
                  <th className="px-6 py-4">Regime &amp; Dest</th>
                  <th className="px-6 py-4">End User Screening</th>
                  <th className="px-6 py-4">Qty Quota</th>
                  <th className="px-6 py-4">Value Quota</th>
                  <th className="px-6 py-4">Expiry</th>
                  <th className="px-6 py-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {exportLicences.map(lic => (
                  <tr key={lic.id} className="hover:bg-slate-50/50">
                    <td className="px-6 py-4">
                      <div className="font-mono font-black text-slate-900">{lic.licenceNumber}</div>
                      <div className="text-[11px] text-slate-500">
                        {lic.licenceType}{lic.authority ? ` · ${lic.authority}` : ''}{lic.eccnOrUsmlCategory ? ` · ${lic.eccnOrUsmlCategory}` : ''}
                      </div>
                    </td>
                    <td className="px-6 py-4">
                      <span className={`px-2 py-0.5 text-[10px] font-black rounded border ${
                        lic.regime === 'ITAR' ? 'bg-red-50 text-red-700 border-red-200' : 'bg-amber-50 text-amber-700 border-amber-200'
                      }`}>
                        {lic.regime}
                      </span>
                      {lic.destinationCountry && (
                        <span className="ml-1.5 text-xs font-mono font-bold text-slate-700">{lic.destinationCountry}</span>
                      )}
                    </td>
                    <td className="px-6 py-4">
                      <div className="text-xs font-bold text-slate-800">{lic.endUserName || '—'}</div>
                      <span className={`inline-block mt-0.5 px-2 py-0.5 text-[10px] font-black rounded-full border ${
                        lic.screeningStatus === 'CLEAR' ? 'bg-emerald-50 text-emerald-700 border-emerald-200' :
                        lic.screeningStatus === 'DENIED' ? 'bg-red-100 text-red-700 border-red-200' :
                        lic.screeningStatus === 'HOLD' ? 'bg-orange-100 text-orange-700 border-orange-200' :
                        'bg-amber-50 text-amber-700 border-amber-200'
                      }`}>
                        {lic.screeningStatus}
                      </span>
                    </td>
                    <td className="px-6 py-4 text-xs font-mono">
                      {lic.authorizedQty != null ? `${lic.usedQty} / ${lic.authorizedQty}` : `${lic.usedQty} / ∞`}
                    </td>
                    <td className="px-6 py-4 text-xs font-mono">
                      {lic.authorizedValue != null
                        ? `${lic.currency} ${Number(lic.usedValue).toLocaleString()} / ${Number(lic.authorizedValue).toLocaleString()}`
                        : `${lic.currency} ${Number(lic.usedValue).toLocaleString()} / ∞`}
                    </td>
                    <td className="px-6 py-4 text-xs">
                      <span className={lic.expired ? 'text-red-600 font-black' : 'text-slate-700 font-medium'}>
                        {lic.expiryDate}{lic.expired ? ' · EXPIRED' : ''}
                      </span>
                    </td>
                    <td className="px-6 py-4 text-right">
                      <div className="flex justify-end gap-1.5">
                        {canScreenEndUsers && (
                          <>
                            <button onClick={() => handleScreenLicence(lic, 'CLEAR')}
                              className="px-2 py-1 text-[10px] font-black bg-emerald-50 text-emerald-700 hover:bg-emerald-100 rounded-lg">
                              Clear
                            </button>
                            <button onClick={() => handleScreenLicence(lic, 'HOLD')}
                              className="px-2 py-1 text-[10px] font-black bg-amber-50 text-amber-700 hover:bg-amber-100 rounded-lg">
                              Hold
                            </button>
                            <button onClick={() => handleScreenLicence(lic, 'DENIED')}
                              className="px-2 py-1 text-[10px] font-black bg-red-50 text-red-700 hover:bg-red-100 rounded-lg">
                              Deny
                            </button>
                          </>
                        )}
                        {canManage && (
                          <button onClick={() => openEditLicence(lic)} title="Edit licence"
                            className="p-1.5 text-slate-400 hover:text-indigo-600 hover:bg-indigo-50 rounded-lg">
                            <Edit3 size={14} />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
                {exportLicences.length === 0 && (
                  <tr>
                    <td colSpan={7} className="px-6 py-12 text-center text-slate-400 text-sm">
                      No Export Licences / TAAs registered yet.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      ) : (
      <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
        <div className="p-4 border-b border-slate-100 flex items-center gap-3">
          <div className="relative flex-1 max-w-md">
            <Search size={16} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={poSearch}
              onChange={e => setPoSearch(e.target.value)}
              placeholder="Search PO no., supplier, item / SKU, status, WO..."
              className="w-full pl-9 pr-9 py-2 text-sm bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500"
            />
            {poSearch && (
              <button type="button" onClick={() => setPoSearch('')} title="Clear search"
                className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600">
                <X size={14} />
              </button>
            )}
          </div>
          {poSearch && (
            <span className="text-xs font-bold text-slate-400">
              {visibleOrders.length} of {orders.length}
            </span>
          )}
        </div>
        <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 font-semibold uppercase text-xs tracking-wider">
            <tr>
              <th className="px-6 py-4">PO Number</th>
              <th className="px-6 py-4">Supplier</th>
              <th className="px-6 py-4">Status</th>
              <th className="px-6 py-4">Delivery</th>
              <th className="px-6 py-4 text-right">Total Amount</th>
              <th className="px-6 py-4 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {visibleOrders.map(order => {
              const hasQaOutcome = order.items?.some(i => (i.acceptedQuantity ?? 0) > 0 || (i.rejectedQuantity ?? 0) > 0);
              const isExpanded = expandedId === order.id;
              return (
              <React.Fragment key={order.id}>
              <tr className="hover:bg-slate-50/50 transition-colors">
                <td className="px-6 py-4">
                  <div className="flex items-center gap-2">
                    <button
                      onClick={() => handleToggleExpand(order.id)}
                      title="View line items"
                      className="p-0.5 text-slate-400 hover:text-slate-700"
                    >
                      {isExpanded ? <ChevronDown size={16} /> : <ChevronRight size={16} />}
                    </button>
                    <button
                      onClick={() => setSelectedPOForReceipt(order)}
                      title="View / print / download this Purchase Order"
                      className="font-bold text-slate-900 font-mono hover:text-blue-600 hover:underline transition-colors"
                    >
                      {order.poNumber}
                    </button>
                    {hasQaOutcome && (
                      <span className="px-1.5 py-0.5 text-[9px] font-black tracking-wider uppercase rounded bg-slate-100 text-slate-500 border border-slate-200">
                        QA
                      </span>
                    )}
                    {order.sourceWoNumber ? (
                      <span title={order.remarks || undefined} className="px-1.5 py-0.5 text-[9px] font-black tracking-wider uppercase rounded bg-violet-100 text-violet-700 border border-violet-200">
                        Shortage: {order.sourceWoNumber}
                      </span>
                    ) : order.remarks?.startsWith('AUTO-RAISED') && (
                      <span title={order.remarks} className="px-1.5 py-0.5 text-[9px] font-black tracking-wider uppercase rounded bg-violet-100 text-violet-700 border border-violet-200">
                        AUTO
                      </span>
                    )}
                    {order.exportControlSummary && (
                      <span title={order.exportControlSummary} className="px-1.5 py-0.5 text-[9px] font-black tracking-wider uppercase rounded bg-red-50 text-red-700 border border-red-200 flex items-center gap-0.5">
                        <Lock size={9} /> Controlled
                      </span>
                    )}
                    {order.exportLicenceNumber && (
                      <span className="px-1.5 py-0.5 text-[9px] font-mono font-bold rounded bg-indigo-50 text-indigo-700 border border-indigo-200">
                        {order.exportLicenceNumber}
                      </span>
                    )}
                  </div>
                </td>
                <td className="px-6 py-4 font-medium text-slate-700">
                  {order.supplierName}
                </td>
                <td className="px-6 py-4">
                  <span className={`px-2.5 py-1 text-[11px] font-black tracking-wider uppercase rounded-full ${
                    order.status === 'SENT_TO_VENDOR' ? 'bg-indigo-100 text-indigo-700' :
                    order.status === 'RECEIVED' || order.status === 'APPROVED' ? 'bg-emerald-100 text-emerald-700' :
                    order.status === 'CANCELLED' || order.status === 'REJECTED' ? 'bg-red-100 text-red-700' :
                    order.status === 'PENDING_APPROVAL' ? 'bg-amber-100 text-amber-700 animate-pulse' :
                    order.status === 'CLOSED' ? 'bg-slate-200 text-slate-600' :
                    'bg-amber-100 text-amber-700'
                  }`}>
                    {order.status || 'DRAFT'}
                    {order.status === 'PENDING_APPROVAL' && order.currentApprovalLevel != null && ` · L${order.currentApprovalLevel}`}
                  </span>
                </td>
                <td className="px-6 py-4 text-slate-600">
                  {order.deliveryDate ? new Date(order.deliveryDate).toLocaleDateString() : '-'}
                  {order.deliveryDate && ['APPROVED', 'SENT_TO_VENDOR', 'PARTIALLY_RECEIVED'].includes(order.status) && 
                     new Date(order.deliveryDate).getTime() < Date.now() && (
                      <span className="ml-2 px-2 py-0.5 text-[10px] font-black uppercase rounded bg-rose-700 border border-rose-200">
                        OVERDUE
                      </span>  
                     )}
                </td>
                <td className="px-6 py-4 text-right font-bold text-slate-900">
                  {order.currency} {order.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 })}
                </td>
                <td className="px-6 py-4 text-right">
                  {order.status === 'DRAFT' && canManage && (
                    <div className="flex gap-2 justify-end">
                      <button
                        onClick={() => handleOpenEdit(order)}
                        title="Edit PO"
                        className="p-1.5 text-slate-400 hover:text-blue-600 hover:bg-blue-50 rounded-xl transition-all"
                      >
                        <Edit3 size={16} />
                      </button>
                      <button
                        onClick={() => handleDelete(order)}
                        title="Delete PO"
                        className="p-1.5 text-slate-400 hover:text-red-600 hover:bg-red-50 rounded-xl transition-all"
                      >
                        <Trash2 size={16} />
                      </button>
                      <button
                        onClick={() => handleSubmitForApproval(order.id)}
                        className="px-3 py-1.5 bg-violet-600 hover:bg-violet-700 text-white text-xs font-bold rounded-xl transition-all shadow-sm"
                      >
                        Submit for Approval
                      </button>
                    </div>
                  )}
                  {order.status === 'PENDING_APPROVAL' &&
                    (order.pendingApproverRole ? hasAnyRole(user?.roles, [order.pendingApproverRole]) : canApprove) && (
                    <button
                      onClick={() => setSelectedPOForApproval(order)}
                      className="px-3 py-1.5 bg-amber-500 hover:bg-amber-600 text-white text-xs font-bold rounded-xl transition-all shadow-sm"
                    >
                      Review · Level {order.currentApprovalLevel}
                    </button>
                  )}
                  {order.status === 'APPROVED' && canManage && (
                    <button
                      onClick={() => handleUpdateStatus(order.id, 'SENT_TO_VENDOR')}
                      className="px-3 py-1.5 bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold rounded-xl transition-all shadow-sm"
                    >
                      Send to Vendor
                    </button>
                  )}
                  {order.status === 'SENT_TO_VENDOR' && canManage && (
                    <div className="flex gap-2 justify-end">
                      {/* No manual "Receive": RECEIVED / PARTIALLY_RECEIVED is set automatically
                          when a GRN is formed from the gate Material Receipt — that is what
                          updates received qty, on-time delivery and the supplier scorecard. */}
                      <button
                        onClick={() => handleUpdateStatus(order.id, 'CANCELLED')}
                        className="px-3 py-1.5 bg-red-50 hover:bg-red-100 text-red-600 text-xs font-bold rounded-xl transition-all"
                      >
                        Cancel
                      </button>
                    </div>
                  )}
                  {(order.status === 'SENT_TO_VENDOR' || order.status === 'PARTIALLY_RECEIVED')
                    && pendingGateReceipts[order.poNumber] && (
                    <Link to="/material-receipts"
                      className="inline-block mt-2 px-3 py-1.5 bg-amber-50 text-amber-700 border border-amber-200 text-xs font-bold rounded-xl">
                      At gate ({pendingGateReceipts[order.poNumber]}) — Form GRN →
                    </Link>
                  )}
                  {(order.status === 'SENT_TO_VENDOR' || order.status === 'PARTIALLY_RECEIVED')
                    && !pendingGateReceipts[order.poNumber] && canReceiveMaterial && (
                    <button
                      onClick={() => setSelectedPOForGRN(order)}
                      className="px-3 py-1.5 bg-cyan-600 hover:bg-cyan-700 text-white text-xs font-bold rounded-xl transition-all shadow-sm"
                    >
                      Record Material Receipt →
                    </button>
                  )}
                  {(order.status === 'RECEIVED' || order.status === 'PARTIALLY_RECEIVED') && canManage && (
                    <button
                      onClick={() => handleClosePo(order)}
                      className="ml-2 px-3 py-1.5 bg-slate-800 hover:bg-black text-white text-xs font-bold rounded-xl transition-all"
                    >
                      Close PO
                    </button>
                  )}
                </td>
              </tr>
              {isExpanded && (
                <tr className="bg-slate-50/70">
                  <td colSpan={6} className="px-6 py-4">
                    <table className="w-full text-xs">
                      <thead className="text-slate-400 uppercase tracking-wider">
                        <tr>
                          <th className="text-left pb-2">SKU</th>
                          <th className="text-right pb-2">Ordered</th>
                          <th className="text-right pb-2">Received</th>
                          <th className="text-right pb-2">Unit Price</th>
                          <th className="text-left pb-2 pl-4">QA Outcome</th>
                          <th className="text-right pb-2">Action</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100">
                        {order.items.map((item, idx) => {
                          const accepted = item.acceptedQuantity ?? 0;
                          const rejected = item.rejectedQuantity ?? 0;
                          return (
                            <tr key={idx}>
                              <td className="py-2 font-mono font-bold text-slate-700">{item.skuCode}</td>
                              <td className="py-2 text-right text-slate-600">{item.quantity} {item.uom}</td>
                              <td className={`py-2 text-right font-bold ${(item.receivedQuantity ?? 0) > item.quantity ? 'text-amber-600' : 'text-slate-600'}`}>
                                {item.receivedQuantity ?? 0}
                                {(item.receivedQuantity ?? 0) > item.quantity && ' ⚠'}
                              </td>
                              <td className="py-2 text-right text-slate-600">{order.currency} {item.unitPrice?.toFixed(2)}</td>
                              <td className="py-2 pl-4">
                                <div className="flex flex-wrap gap-1.5">
                                  {accepted > 0 && (
                                    <span className="px-1.5 py-0.5 font-black rounded bg-emerald-100 text-emerald-700">
                                      ✓ {accepted} accepted
                                    </span>
                                  )}
                                  {rejected > 0 && (
                                    <span className="px-1.5 py-0.5 font-black rounded bg-red-100 text-red-700">
                                      ✕ {rejected} rejected{item.ncrNumber ? ` · ${item.ncrNumber}` : ''}
                                    </span>
                                  )}
                                  {accepted === 0 && rejected === 0 && (
                                    <span className="text-slate-400">Not yet inspected</span>
                                  )}
                                </div>
                              </td>
                              <td className="py-2 text-right">
                                {rejected > 0 && (() => {
                                  const replacementPO = item.ncrNumber ? findReplacementPO(item.ncrNumber) : undefined;
                                  return replacementPO ? (
                                    <span className="px-2 py-1 text-[11px] font-bold text-violet-700 bg-violet-50 border border-violet-200 rounded-lg whitespace-nowrap">
                                      ↻ Replacement raised: {replacementPO.poNumber} ({replacementPO.status})
                                    </span>
                                  ) : canManage ? (
                                    <button
                                      onClick={() => handleRaiseReplacementPO(order, item)}
                                      className="px-2 py-1 bg-red-600 hover:bg-red-700 text-white font-bold rounded-lg transition-all"
                                    >
                                      Raise Replacement PO →
                                    </button>
                                  ) : null;
                                })()}
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                    {order.sourceWoNumber && order.items?.some(i => (i.rejectedQuantity ?? 0) > 0) && (
                      <div className="mt-3 flex items-center gap-2 px-3 py-2 bg-amber-50 border border-amber-200 rounded-xl text-amber-800 text-xs font-bold">
                        <AlertTriangle size={14} className="shrink-0" />
                        Work Order {order.sourceWoNumber} is still short — some of this PO's quantity was rejected in QA and hasn't been replaced yet.
                      </div>
                    )}
                    <div className="mt-3 p-3 bg-white border border-slate-200 rounded-xl text-xs space-y-1.5">
                      <div className="font-black text-slate-600 uppercase tracking-wider text-[10px] flex items-center gap-1.5">
                        <ShieldCheck size={12} className="text-indigo-600" /> AS9100 §8.4 Flow-Down &amp; Trade Compliance
                      </div>
                      <div className="flex flex-wrap gap-1.5">
                        {order.requireCoc && <span className="px-2 py-0.5 rounded bg-indigo-50 text-indigo-700 font-bold">CoC / MTR</span>}
                        {order.requireCounterfeitPrevention && <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-700 font-bold">AS5553 Counterfeit Prevention</span>}
                        {order.requireRightOfAccess && <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-700 font-bold">Right of Access</span>}
                        {order.requireRecordRetention && <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-700 font-bold">10-Yr Record Retention</span>}
                        {order.minShelfLifePercent != null && <span className="px-2 py-0.5 rounded bg-amber-50 text-amber-700 font-bold">Min Shelf Life ≥{order.minShelfLifePercent}%</span>}
                        {order.exportLicenceNumber && <span className="px-2 py-0.5 rounded bg-red-50 text-red-700 font-mono font-bold">Licence: {order.exportLicenceNumber}</span>}
                      </div>
                      {order.endUserName && (
                        <div className="text-slate-600">End User: <b>{order.endUserName}</b>{order.endUserCountry ? ` (${order.endUserCountry})` : ''}</div>
                      )}
                      {order.exportControlSummary && (
                        <div className="text-red-700 font-semibold">Controlled Items: {order.exportControlSummary}</div>
                      )}
                      {order.flowDownNotes && <div className="text-slate-500">Notes: {order.flowDownNotes}</div>}
                      {order.acknowledgedAt && (
                        <div className="text-emerald-700 font-semibold flex items-center gap-1 pt-1 border-t border-slate-100">
                          <CheckCircle2 size={12} /> Acknowledged by <b>{order.acknowledgedBy}</b> on {new Date(order.acknowledgedAt).toLocaleString()}
                          {order.promisedDeliveryDate ? ` · Promised Delivery: ${order.promisedDeliveryDate}` : ''}
                          {order.acknowledgementNotes ? ` — "${order.acknowledgementNotes}"` : ''}
                        </div>
                      )}
                      {order.closedAt && (
                        <div className="text-slate-500 pt-1 border-t border-slate-100">
                          Closed by <b>{order.closedBy}</b> on {new Date(order.closedAt).toLocaleString()}
                          {order.closureRemarks ? ` — "${order.closureRemarks}"` : ''}
                        </div>
                      )}
                    </div>
                    {((asnsByPo[order.id]?.length || 0) > 0 || (docsByPo[order.id]?.length || 0) > 0) && (
                      <div className="mt-3 grid grid-cols-1 md:grid-cols-2 gap-3">
                        <div className="p-3 bg-white border border-slate-200 rounded-xl text-xs space-y-2">
                          <div className="font-black text-slate-600 uppercase tracking-wider text-[10px] flex items-center gap-1.5">
                            <Truck size={12} className="text-cyan-600" /> Supplier ASNs ({asnsByPo[order.id]?.length || 0})
                          </div>
                          {(asnsByPo[order.id] || []).length === 0 ? (
                            <p className="text-slate-400">No ASNs submitted yet.</p>
                          ) : (asnsByPo[order.id] || []).map(asn => (
                            <div key={asn.id} className="p-2 bg-slate-50 rounded-lg border border-slate-100 space-y-1">
                              <div className="flex justify-between font-bold">
                                <span className="font-mono">{asn.asnNumber}</span>
                                <span className="px-1.5 py-0.5 text-[9px] rounded bg-cyan-50 text-cyan-700 border border-cyan-200">{asn.status}</span>
                              </div>
                              <div className="text-[11px] text-slate-500">
                                {asn.carrier || 'Carrier N/A'}{asn.trackingNumber ? ` · ${asn.trackingNumber}` : ''}{asn.packingSlipNumber ? ` · Slip ${asn.packingSlipNumber}` : ''}
                              </div>
                              {asn.lines?.map((l, idx) => (
                                <div key={idx} className="text-[10px] font-mono text-slate-600">
                                  {l.skuCode} ×{l.shippedQuantity}{l.batchNumber ? ` · Batch ${l.batchNumber}` : ''}{l.heatLotNumber ? ` · Heat ${l.heatLotNumber}` : ''}{l.expiryDate ? ` · Exp ${l.expiryDate}` : ''}
                                </div>
                              ))}
                            </div>
                          ))}
                        </div>
                        <div className="p-3 bg-white border border-slate-200 rounded-xl text-xs space-y-2">
                          <div className="font-black text-slate-600 uppercase tracking-wider text-[10px] flex items-center gap-1.5">
                            <FileText size={12} className="text-indigo-600" /> Supplier Docs (CoC / 8130-3 / FAIR) ({docsByPo[order.id]?.length || 0})
                          </div>
                          {(docsByPo[order.id] || []).length === 0 ? (
                            <p className="text-slate-400">No supplier documents uploaded yet.</p>
                          ) : (docsByPo[order.id] || []).map(doc => (
                            <div key={doc.id} className="flex items-center justify-between p-2 bg-slate-50 rounded-lg border border-slate-100">
                              <div className="min-w-0">
                                <div className="font-bold truncate">{doc.docNumber} · {doc.title}</div>
                                <div className="text-[10px] text-slate-500 font-mono">{doc.docType} · SHA256 {doc.sha256Checksum.slice(0, 10)}...</div>
                              </div>
                              <button type="button" onClick={() => handleDownloadSupplierDoc(doc)}
                                className="p-1.5 text-indigo-600 hover:bg-indigo-50 rounded-lg shrink-0" title="Download">
                                <Download size={14} />
                              </button>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}
                  </td>
                </tr>
              )}
              </React.Fragment>
              );
            })}
            {visibleOrders.length === 0 && !loading && (
              <tr>
                <td colSpan={6} className="px-6 py-12 text-center text-slate-500">
                  <ShoppingCart className="w-12 h-12 mx-auto text-slate-300 mb-3" />
                  <p className="font-medium">No purchase orders found</p>
                  <p className="text-sm mt-1">
                    {orders.length > 0 ? `Nothing matches "${poSearch}".` : 'Draft a new PO to get started.'}
                  </p>
                </td>
              </tr>
            )}
          </tbody>
        </table>
        </div>
      </div>
      )}

      {/* Modal */}
      {showModal && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl w-full max-w-2xl overflow-hidden shadow-2xl animate-in fade-in zoom-in-95 duration-200 flex flex-col max-h-[90vh]">
            <div className="p-6 border-b border-slate-100 shrink-0">
              <h2 className="text-xl font-bold text-slate-900">
                {editingPO ? `Edit Purchase Order: ${editingPO.poNumber}` : 'Draft Purchase Order'}
              </h2>
            </div>
            
            <div className="p-6 overflow-y-auto flex-1">
              <form id="po-form" onSubmit={handleSubmit} className="space-y-6">
                                <div className="grid grid-cols-2 gap-4">
                  <div>
                    <label className="block text-sm font-semibold text-slate-700 mb-1.5">Purchase Requisition</label>
                    <SearchableSelect<number>
                      required
                      value={purchaseRequisitionId}
                      onChange={v => setPurchaseRequisitionId(v)}
                      placeholder="Select an approved PR..."
                      emptyText="No approved PR matches"
                      options={[
                        ...availablePrs.map(pr => ({
                          value: pr.id,
                          label: `${pr.prNumber} — ${pr.partName} (qty ${pr.quantityNeeded})`,
                          keywords: pr.skuCode ?? '',
                        })),
                        ...(editingPO?.sourcePurchaseRequisitionId && !availablePrs.some(pr => pr.id === editingPO.sourcePurchaseRequisitionId)
                          ? [{ value: editingPO.sourcePurchaseRequisitionId, label: 'Current PR (already linked)' }]
                          : []),
                      ]}
                    />
                    <p className="text-[10px] text-slate-400 mt-1">PUR-BR-002: every PO must trace back to an approved PR.</p>
                  </div>
                  <div>
                    <label className="block text-sm font-semibold text-slate-700 mb-1.5">Supplier</label>
                    {/* Deactivated suppliers can't take new orders — keep only the one already on a PO being edited */}
                    {/* Suspended suppliers stay listed but disabled, so users see why they can't be picked */}
                    <SearchableSelect<number>
                      required
                      value={supplierId}
                      onChange={v => setSupplierId(v)}
                      placeholder="Select a supplier..."
                      emptyText="No supplier matches"
                      options={suppliers.filter(s => s.active || s.id === supplierId).map(s => ({
                        value: s.id,
                        label: `${s.name} (${s.vendorCode})${!s.active ? ' (deactivated)' : ''}${s.aslSuspended ? ' (suspended – quality risk)' : ''}`,
                        disabled: s.aslSuspended && s.id !== supplierId,
                      }))}
                    />
                  </div>
                </div>
                <div>
                  <label className="block text-sm font-semibold text-slate-700 mb-1.5">Expected Delivery</label>
                  <input required type="datetime-local" value={deliveryDate} onChange={e => setDeliveryDate(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                </div>

                <div>
                  <label className="block text-sm font-semibold text-slate-700 mb-1.5">Remarks / Notes</label>
                  <input type="text" value={remarks} onChange={e => setRemarks(e.target.value)}
                    className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all"
                    placeholder="Urgent delivery instructions..." />
                </div>

                {/* Shipment & Document Terms — pre-filled from Org Settings, editable per PO */}
                <div className="border-t border-slate-100 pt-6 space-y-4">
                  <h3 className="text-sm font-bold text-slate-900">Shipment & Document Terms</h3>
                  <div className="grid grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Ship To Name</label>
                      <input type="text" value={shipToName} onChange={e => setShipToName(e.target.value)}
                        className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Ship To Address</label>
                      <input type="text" value={shipToAddress} onChange={e => setShipToAddress(e.target.value)}
                        className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Ship To State</label>
                      <input type="text" value={shipToState} onChange={e => setShipToState(e.target.value)}
                        className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Ship To State Code</label>
                      <input type="text" value={shipToStateCode} onChange={e => setShipToStateCode(e.target.value)}
                        className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                    </div>
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Payment Terms</label>
                    <textarea rows={2} value={paymentTerms} onChange={e => setPaymentTerms(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Payment</label>
                    <input type="text" value={payment} onChange={e => setPayment(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all"
                      placeholder="e.g. 30% Advance alongwith order & balance against Proforma Invoice" />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Delivery Terms</label>
                    <textarea rows={2} value={deliveryTerms} onChange={e => setDeliveryTerms(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Excise Duty</label>
                    <input type="text" value={exciseDuty} onChange={e => setExciseDuty(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all" />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-500 uppercase mb-1.5">Special Terms and Conditions</label>
                    <textarea rows={6} value={termsAndConditions} onChange={e => setTermsAndConditions(e.target.value)}
                      className="w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all font-mono text-xs"
                      placeholder="One clause per line — numbered automatically on the printed PO." />
                  </div>
                </div>

                {/* Step 5B: AS9100 §8.4 Quality Flow-Downs & Export Control */}
                <div className="border-t border-slate-100 pt-6 space-y-4">
                  <h3 className="text-sm font-bold text-slate-900 flex items-center gap-2">
                    <ShieldCheck size={16} className="text-indigo-600" /> AS9100 §8.4 Flow-Down Clauses &amp; Trade Compliance
                  </h3>
                  {items.some(i => {
                    const p = parts.find(pt => pt.serialNumber === i.skuCode);
                    return p?.exportControlled || (p?.exportControlRegime && p.exportControlRegime !== 'NONE');
                  }) && (
                    <div className="p-3 bg-red-50 border border-red-200 rounded-xl text-xs text-red-800 font-semibold">
                      Export-controlled (ITAR/EAR) items are included on this PO. Cross-border suppliers require an active Export Licence / TAA below.
                    </div>
                  )}
                  <div className="grid grid-cols-2 gap-3 p-3.5 bg-slate-50 rounded-xl border border-slate-200">
                    <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer">
                      <input type="checkbox" checked={requireCoc} onChange={e => setRequireCoc(e.target.checked)} />
                      Mandatory CoC / Material Test Report
                    </label>
                    <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer">
                      <input type="checkbox" checked={requireCounterfeitPrevention} onChange={e => setRequireCounterfeitPrevention(e.target.checked)} />
                      AS5553 Counterfeit Part Prevention
                    </label>
                    <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer">
                      <input type="checkbox" checked={requireRightOfAccess} onChange={e => setRequireRightOfAccess(e.target.checked)} />
                      Right of Access (Customer &amp; Authority)
                    </label>
                    <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer">
                      <input type="checkbox" checked={requireRecordRetention} onChange={e => setRequireRecordRetention(e.target.checked)} />
                      10-Year Quality Record Retention
                    </label>
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1">Min Shelf Life at Receipt (%)</label>
                      <input type="number" min={0} max={100} placeholder="e.g. 80" value={minShelfLifePercent}
                        onChange={e => setMinShelfLifePercent(e.target.value === '' ? '' : Number(e.target.value))}
                        className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1">Export Licence / TAA</label>
                      <select value={exportLicenceId} onChange={e => setExportLicenceId(e.target.value ? Number(e.target.value) : '')}
                        className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                        <option value="">None (Domestic / Unrestricted)</option>
                        {exportLicences.filter(l => l.status === 'ACTIVE').map(l => (
                          <option key={l.id} value={l.id}>
                            {l.licenceNumber} ({l.regime}{l.destinationCountry ? ` → ${l.destinationCountry}` : ''}, {l.screeningStatus}, exp {l.expiryDate})
                          </option>
                        ))}
                      </select>
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1">End User Name</label>
                      <input type="text" value={endUserName} onChange={e => setEndUserName(e.target.value)} placeholder="End-user organization"
                        className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                    </div>
                    <div>
                      <label className="block text-xs font-bold text-slate-500 uppercase mb-1">End-User Country (ISO)</label>
                      <input type="text" value={endUserCountry} onChange={e => setEndUserCountry(e.target.value.toUpperCase())} placeholder="e.g. IN, US, GB"
                        className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono uppercase" />
                    </div>
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-slate-500 uppercase mb-1">Additional Flow-Down Instructions</label>
                    <input type="text" value={flowDownNotes} onChange={e => setFlowDownNotes(e.target.value)}
                      placeholder="e.g. DPAS DO-A1 rating, NADCAP NDT cert mandatory..."
                      className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                  </div>
                </div>

                {/* Line Items */}
                <div className="border-t border-slate-100 pt-6">
                  <div className="flex justify-between items-center mb-4">
                    <h3 className="text-sm font-bold text-slate-900">Line Items</h3>
                    <button type="button" onClick={handleAddItem}
                      className="text-sm font-bold text-blue-600 hover:text-blue-700 flex items-center gap-1">
                      <Plus size={16} /> Add Item
                    </button>
                  </div>

                  <div className="space-y-3">
                    {items.map((item, idx) => {
                      const knownPart = parts.find(p => p.serialNumber === item.skuCode);
                      const unresolvedSku = item.skuCode && !knownPart;
                      return (
                      <div key={idx} className="flex gap-3 items-start p-3 bg-slate-50 rounded-xl border border-slate-200">
                        <div className="flex-1">
                          {/* Keep a prefilled/legacy SKU visible even if it's not a known part, so it's obvious it needs fixing */}
                          <SearchableSelect<string>
                            required
                            value={item.skuCode}
                            onChange={v => handleItemChange(idx, 'skuCode', v)}
                            placeholder="Select an item..."
                            emptyText="No item matches"
                            inputClassName={`w-full px-3 py-2 text-sm bg-white border rounded-lg text-left ${unresolvedSku ? 'border-red-300' : 'border-slate-200'}`}
                            options={[
                              ...parts.filter(p => isPurchasable(p) || p.serialNumber === item.skuCode).map(p => ({
                                value: p.serialNumber,
                                label: `${p.name} (${p.serialNumber})`,
                              })),
                              ...(unresolvedSku ? [{ value: item.skuCode, label: `⚠ Unknown SKU: ${item.skuCode}` }] : []),
                            ]}
                          />
                          {unresolvedSku && (
                            <p className="text-[10px] text-red-500 font-bold mt-1">
                              This SKU doesn't match any item in Inventory — GRN receipt will fail. Pick a real item.
                            </p>
                          )}
                          {knownPart && (
                            <p className="text-[10px] text-slate-400 mt-1 font-medium">
                              HSN: {item.hsnCode || '—'} · Tax: {item.taxRatePercent != null ? `${item.taxRatePercent}%` : '—'}
                            </p>
                          )}
                          <input type="text" placeholder="Description (auto-filled from item, editable)"
                            value={item.description || ''}
                            onChange={e => handleItemChange(idx, 'description', e.target.value)}
                            className="w-full mt-1.5 px-3 py-1.5 text-xs bg-white border border-slate-200 rounded-lg focus:outline-none focus:border-blue-500" />
                        </div>
                        <div className="w-24">
                          <input required type="number" min="1" placeholder="Qty" value={numVal(item.quantity)}
                            onChange={e => handleItemChange(idx, 'quantity', parseNum(e.target.value))}
                            className="w-full px-3 py-2 text-sm bg-white border border-slate-200 rounded-lg focus:outline-none focus:border-blue-500" />
                        </div>
                        <div className="w-32">
                          <input required type="number" min="0" step="0.01" placeholder="Unit Price" value={numVal(item.unitPrice)}
                            onChange={e => handleItemChange(idx, 'unitPrice', parseNum(e.target.value))}
                            className="w-full px-3 py-2 text-sm bg-white border border-slate-200 rounded-lg focus:outline-none focus:border-blue-500" />
                        </div>
                        <div className="w-24">
                          <select value={item.uom} onChange={e => handleItemChange(idx, 'uom', e.target.value)}
                            className="w-full px-3 py-2 text-sm bg-white border border-slate-200 rounded-lg focus:outline-none focus:border-blue-500">
                            <option value="PCS">PCS</option>
                            <option value="KG">KG</option>
                            <option value="L">L</option>
                          </select>
                        </div>
                        <button type="button" onClick={() => handleRemoveItem(idx)} disabled={items.length === 1}
                          className="p-2 text-slate-400 hover:text-red-600 disabled:opacity-50">
                          <Trash2 size={18} />
                        </button>
                      </div>
                      );
                    })}
                  </div>
                </div>
              </form>
            </div>

            <div className="p-6 border-t border-slate-100 shrink-0 bg-slate-50 flex justify-between items-center">
              <div className="text-sm text-slate-500 font-medium">
                Total: <span className="text-slate-900 font-bold text-lg">${items.reduce((acc, item) => acc + (Number(item.quantity || 0) * Number(item.unitPrice || 0)), 0).toLocaleString(undefined, { minimumFractionDigits: 2 })}</span>
              </div>
              <div className="flex gap-3">
                <button type="button" onClick={() => { setShowModal(false); setEditingPO(null); }}
                  className="px-4 py-2 bg-white border border-slate-200 hover:bg-slate-100 text-slate-700 font-bold rounded-xl transition-all">
                  Cancel
                </button>
                <button type="submit" form="po-form"
                  className="px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white font-bold rounded-xl transition-all shadow-lg shadow-blue-600/20">
                  {editingPO ? 'Save Changes' : 'Submit PO'}
                </button>
              </div>
            </div>

          </div>
        </div>
      )}

      {selectedPOForGRN && (
        <MaterialReceiptFromPOModal
          po={selectedPOForGRN}
          onClose={() => setSelectedPOForGRN(null)}
          onSuccess={() => {
            setSelectedPOForGRN(null);
            fetchData();
          }}
        />
      )}

      {selectedPOForApproval && (
        <POApprovalModal
          po={selectedPOForApproval}
          onClose={() => setSelectedPOForApproval(null)}
          onSuccess={() => {
            setSelectedPOForApproval(null);
            fetchData();
          }}
        />
      )}

      {selectedPOForReceipt && (
        <ReceiptModal
          isOpen={!!selectedPOForReceipt}
          onClose={() => setSelectedPOForReceipt(null)}
          title="Purchase Order"
          documentNumber={selectedPOForReceipt.poNumber}
          plain
        >
          <POReceiptDocument
            po={selectedPOForReceipt}
            supplier={suppliers.find(s => s.id === selectedPOForReceipt.supplierId)}
            org={orgProfile}
            parts={parts}
          />
        </ReceiptModal>
      )}

      {/* Export Licence / TAA Modal (Step 5B) */}
      {showLicenceModal && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl w-full max-w-xl shadow-2xl flex flex-col max-h-[90vh]">
            <div className="p-6 border-b border-slate-100">
              <h2 className="text-lg font-black text-slate-900">
                {editingLicence ? `Edit Licence ${editingLicence.licenceNumber}` : 'Register Export Licence / TAA'}
              </h2>
            </div>
            <form onSubmit={handleSaveLicence} className="p-6 space-y-4 overflow-y-auto">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Licence Number *</label>
                  <input required value={licenceForm.licenceNumber} placeholder="DSP-5-2026-001"
                    onChange={e => setLicenceForm({ ...licenceForm, licenceNumber: e.target.value.toUpperCase() })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono uppercase" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Type *</label>
                  <select value={licenceForm.licenceType} onChange={e => setLicenceForm({ ...licenceForm, licenceType: e.target.value as any })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                    <option value="DSP_5">DSP-5 (Permanent Export)</option>
                    <option value="DSP_73">DSP-73 (Temporary Export)</option>
                    <option value="TAA">TAA (Tech Assistance Agreement)</option>
                    <option value="BIS_EAR">BIS EAR Licence</option>
                    <option value="EXEMPTION">Licence Exemption</option>
                  </select>
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Regime *</label>
                  <select value={licenceForm.regime} onChange={e => setLicenceForm({ ...licenceForm, regime: e.target.value as any })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                    <option value="ITAR">ITAR</option>
                    <option value="EAR">EAR</option>
                  </select>
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Destination Country (ISO)</label>
                  <input value={licenceForm.destinationCountry || ''} placeholder="e.g. IN, GB"
                    onChange={e => setLicenceForm({ ...licenceForm, destinationCountry: e.target.value.toUpperCase() })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono uppercase" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Authority</label>
                  <input value={licenceForm.authority || ''} placeholder="DDTC / BIS / DGFT"
                    onChange={e => setLicenceForm({ ...licenceForm, authority: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">USML / ECCN Category</label>
                  <input value={licenceForm.eccnOrUsmlCategory || ''} placeholder="USML Cat VIII(h)"
                    onChange={e => setLicenceForm({ ...licenceForm, eccnOrUsmlCategory: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">End User Name</label>
                  <input value={licenceForm.endUserName || ''} placeholder="Customer / Partner"
                    onChange={e => setLicenceForm({ ...licenceForm, endUserName: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Screening Status</label>
                  <select value={licenceForm.screeningStatus || 'PENDING'} onChange={e => setLicenceForm({ ...licenceForm, screeningStatus: e.target.value as any })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                    <option value="PENDING">PENDING</option>
                    <option value="CLEAR">CLEAR</option>
                    <option value="HOLD">HOLD</option>
                    <option value="DENIED">DENIED</option>
                  </select>
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Authorized Qty Cap</label>
                  <input type="number" min={1} placeholder="Unlimited if empty" value={licenceForm.authorizedQty ?? ''}
                    onChange={e => setLicenceForm({ ...licenceForm, authorizedQty: e.target.value ? Number(e.target.value) : undefined })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Authorized Value Cap</label>
                  <input type="number" min={1} step="0.01" placeholder="Unlimited if empty" value={licenceForm.authorizedValue ?? ''}
                    onChange={e => setLicenceForm({ ...licenceForm, authorizedValue: e.target.value ? Number(e.target.value) : undefined })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Issue Date</label>
                  <input type="date" value={licenceForm.issueDate || ''}
                    onChange={e => setLicenceForm({ ...licenceForm, issueDate: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
                <div>
                  <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Expiry Date *</label>
                  <input required type="date" value={licenceForm.expiryDate}
                    onChange={e => setLicenceForm({ ...licenceForm, expiryDate: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
              </div>
              <div className="flex justify-end gap-2 pt-3 border-t border-slate-100">
                <button type="button" onClick={() => setShowLicenceModal(false)}
                  className="px-4 py-2 text-slate-600 font-bold text-sm">Cancel</button>
                <button type="submit"
                  className="px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white font-bold text-sm rounded-xl">
                  {editingLicence ? 'Save Changes' : 'Create Licence'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default ProcurementOrders;
