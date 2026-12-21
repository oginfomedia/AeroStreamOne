import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { FileText, Trophy, Clock, LogOut, Send, Truck, ShieldAlert, X, CheckCircle2, Upload, Download, Receipt } from 'lucide-react';
import toast from 'react-hot-toast';
import procurementApi from '../../api/procurementAxios';
import {
  Rfq, Quotation, PurchaseOrderResponse, SupplierScar, scarStatusStyle, scarStatusLabel,
  SupplierAsn, SupplierAsnLine, SupplierPoDocument, VendorInvoiceResponse,
} from '../../types/procurement';
import { useAuth } from '../../context/AuthContext';
import { apiErrorMessage } from '../../utils/apiError';

const quoteStatusStyle: Record<string, string> = {
  SELECTED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  REJECTED: 'bg-red-50 text-red-500 border-red-200',
  SUBMITTED: 'bg-amber-50 text-amber-700 border-amber-200',
};

const quoteStatusLabel: Record<string, string> = {
  SELECTED: 'Won',
  REJECTED: 'Not Selected',
  SUBMITTED: 'Awaiting Decision',
};

const poStatusStyle: Record<string, string> = {
  DRAFT: 'bg-slate-100 text-slate-600 border-slate-200',
  PENDING_APPROVAL: 'bg-amber-50 text-amber-700 border-amber-200',
  APPROVED: 'bg-blue-50 text-blue-700 border-blue-200',
  REJECTED: 'bg-red-50 text-red-600 border-red-200',
  SENT_TO_VENDOR: 'bg-indigo-50 text-indigo-700 border-indigo-200',
  PARTIALLY_RECEIVED: 'bg-amber-50 text-amber-700 border-amber-200',
  RECEIVED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  CLOSED: 'bg-slate-100 text-slate-500 border-slate-200',
  CANCELLED: 'bg-red-50 text-red-500 border-red-200',
};

const poStatusLabel: Record<string, string> = {
  DRAFT: 'Being Prepared',
  PENDING_APPROVAL: 'Pending Approval',
  APPROVED: 'Approved',
  REJECTED: 'Rejected Internally',
  SENT_TO_VENDOR: 'Sent to You',
  PARTIALLY_RECEIVED: 'Partially Received',
  RECEIVED: 'Received',
  CLOSED: 'Closed',
  CANCELLED: 'Cancelled',
};

const SupplierDashboard: React.FC = () => {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [rfqs, setRfqs] = useState<Rfq[]>([]);
  const [quotations, setQuotations] = useState<Quotation[]>([]);
  const [purchaseOrders, setPurchaseOrders] = useState<PurchaseOrderResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [scars, setScars] = useState<SupplierScar[]>([]);
  const [respondingScar, setRespondingScar] = useState<SupplierScar | null>(null);
  const [scarForm, setScarForm] = useState({ rootCause: '', correctiveAction: '', preventiveAction: '' });
  const [scarSubmitting, setScarSubmitting] = useState(false);

  // Step 5C: Full Supplier Portal (PO Ack, ASNs, Quality Docs, Portal Invoices)
  const [asns, setAsns] = useState<SupplierAsn[]>([]);
  const [docs, setDocs] = useState<SupplierPoDocument[]>([]);
  const [invoices, setInvoices] = useState<VendorInvoiceResponse[]>([]);

  const [ackPo, setAckPo] = useState<PurchaseOrderResponse | null>(null);
  const [ackPromisedDate, setAckPromisedDate] = useState('');
  const [ackNotes, setAckNotes] = useState('');
  const [ackBusy, setAckBusy] = useState(false);

  const [asnPo, setAsnPo] = useState<PurchaseOrderResponse | null>(null);
  const [asnForm, setAsnForm] = useState({ shipDate: '', expectedArrivalDate: '', carrier: '', trackingNumber: '', packingSlipNumber: '', notes: '' });
  const [asnLines, setAsnLines] = useState<SupplierAsnLine[]>([]);
  const [asnBusy, setAsnBusy] = useState(false);

  const [docPo, setDocPo] = useState<PurchaseOrderResponse | null>(null);
  const [docType, setDocType] = useState<SupplierPoDocument['docType']>('COC');
  const [docTitle, setDocTitle] = useState('');
  const [docAsnId, setDocAsnId] = useState<number | ''>('');
  const [docFile, setDocFile] = useState<File | null>(null);
  const [docBusy, setDocBusy] = useState(false);

  const [invPo, setInvPo] = useState<PurchaseOrderResponse | null>(null);
  const [invRef, setInvRef] = useState('');
  const [invRemarks, setInvRemarks] = useState('');
  const [invLines, setInvLines] = useState<{ skuCode: string; invoicedQuantity: number | ''; invoicedUnitPrice: number | '' }[]>([]);
  const [invBusy, setInvBusy] = useState(false);

  // Fetched on its own so a SCAR-endpoint problem never blanks the rest of the portal.
  const fetchScars = () => {
    procurementApi.get<SupplierScar[]>('/supplier-portal/scars')
      .then(res => setScars(res.data)).catch(() => {});
  };

  const fetchPortalExtras = () => {
    procurementApi.get<SupplierAsn[]>('/supplier-portal/asns').then(res => setAsns(res.data || [])).catch(() => {});
    procurementApi.get<SupplierPoDocument[]>('/supplier-portal/documents').then(res => setDocs(res.data || [])).catch(() => {});
    procurementApi.get<VendorInvoiceResponse[]>('/supplier-portal/invoices').then(res => setInvoices(res.data || [])).catch(() => {});
  };

  useEffect(() => {
    Promise.all([
      procurementApi.get<Rfq[]>('/supplier-portal/rfqs'),
      procurementApi.get<Quotation[]>('/supplier-portal/quotations'),
      procurementApi.get<PurchaseOrderResponse[]>('/supplier-portal/purchase-orders'),
    ]).then(([rfqRes, quoteRes, poRes]) => {
      setRfqs(rfqRes.data);
      setQuotations(quoteRes.data);
      setPurchaseOrders(poRes.data);
    }).catch(() => {}).finally(() => setLoading(false));
    fetchScars();
    fetchPortalExtras();
  }, []);

  const openAckModal = (po: PurchaseOrderResponse) => {
    setAckPo(po);
    setAckPromisedDate(po.deliveryDate ? po.deliveryDate.slice(0, 10) : '');
    setAckNotes('');
  };

  const submitAcknowledge = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ackPo) return;
    setAckBusy(true);
    try {
      const res = await procurementApi.post<PurchaseOrderResponse>(`/supplier-portal/purchase-orders/${ackPo.id}/acknowledge`, {
        promisedDeliveryDate: ackPromisedDate || undefined,
        notes: ackNotes.trim() || undefined,
      });
      toast.success(`${ackPo.poNumber} acknowledged.`);
      setPurchaseOrders(prev => prev.map(p => p.id === ackPo.id ? res.data : p));
      setAckPo(null);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to acknowledge PO.'));
    } finally {
      setAckBusy(false);
    }
  };

  const openAsnModal = (po: PurchaseOrderResponse) => {
    setAsnPo(po);
    setAsnForm({ shipDate: new Date().toISOString().slice(0, 10), expectedArrivalDate: '', carrier: '', trackingNumber: '', packingSlipNumber: '', notes: '' });
    setAsnLines(po.items.map(i => ({
      skuCode: i.skuCode,
      shippedQuantity: Math.max(1, i.quantity - (i.receivedQuantity || 0)),
      batchNumber: '',
      serialNumbers: '',
      heatLotNumber: '',
      expiryDate: '',
    })));
  };

  const submitAsn = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!asnPo) return;
    setAsnBusy(true);
    try {
      await procurementApi.post(`/supplier-portal/purchase-orders/${asnPo.id}/asn`, {
        shipDate: asnForm.shipDate || undefined,
        expectedArrivalDate: asnForm.expectedArrivalDate || undefined,
        carrier: asnForm.carrier.trim() || undefined,
        trackingNumber: asnForm.trackingNumber.trim() || undefined,
        packingSlipNumber: asnForm.packingSlipNumber.trim() || undefined,
        notes: asnForm.notes.trim() || undefined,
        lines: asnLines.filter(l => Number(l.shippedQuantity) > 0).map(l => ({
          skuCode: l.skuCode,
          shippedQuantity: Number(l.shippedQuantity),
          batchNumber: l.batchNumber?.trim() || undefined,
          serialNumbers: l.serialNumbers?.trim() || undefined,
          heatLotNumber: l.heatLotNumber?.trim() || undefined,
          expiryDate: l.expiryDate || undefined,
        })),
      });
      toast.success(`Advance Shipping Notice submitted for ${asnPo.poNumber}.`);
      setAsnPo(null);
      fetchPortalExtras();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to submit ASN.'));
    } finally {
      setAsnBusy(false);
    }
  };

  const openDocModal = (po: PurchaseOrderResponse) => {
    setDocPo(po);
    setDocType('COC');
    setDocTitle('');
    setDocAsnId('');
    setDocFile(null);
  };

  const submitDocUpload = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!docPo || !docFile) return;
    const fd = new FormData();
    fd.append('docType', docType);
    if (docTitle.trim()) fd.append('title', docTitle.trim());
    if (docAsnId) fd.append('asnId', String(docAsnId));
    fd.append('file', docFile);
    setDocBusy(true);
    try {
      await procurementApi.post(`/supplier-portal/purchase-orders/${docPo.id}/documents`, fd, {
        headers: { 'Content-Type': 'multipart/form-data' },
      });
      toast.success('Document uploaded successfully.');
      setDocPo(null);
      fetchPortalExtras();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to upload document.'));
    } finally {
      setDocBusy(false);
    }
  };

  const downloadDoc = async (doc: SupplierPoDocument) => {
    try {
      const res = await procurementApi.get(`/supplier-portal/documents/${doc.id}/download`, { responseType: 'blob' });
      const url = window.URL.createObjectURL(res.data);
      const a = document.createElement('a');
      a.href = url;
      a.download = doc.fileName;
      a.click();
      window.URL.revokeObjectURL(url);
    } catch {
      toast.error('Failed to download document.');
    }
  };

  const openInvoiceModal = (po: PurchaseOrderResponse) => {
    setInvPo(po);
    setInvRef('');
    setInvRemarks('');
    setInvLines(po.items.map(i => ({
      skuCode: i.skuCode,
      invoicedQuantity: i.acceptedQuantity && i.acceptedQuantity > 0 ? i.acceptedQuantity : i.quantity,
      invoicedUnitPrice: i.unitPrice,
    })));
  };

  const submitInvoice = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!invPo) return;
    const validLines = invLines.filter(l => Number(l.invoicedQuantity) > 0);
    if (validLines.length === 0) {
      toast.error('Enter at least one line quantity.');
      return;
    }
    setInvBusy(true);
    try {
      const res = await procurementApi.post<VendorInvoiceResponse>('/supplier-portal/invoices', {
        purchaseOrderId: invPo.id,
        supplierInvoiceRef: invRef.trim() || undefined,
        currency: invPo.currency,
        remarks: invRemarks.trim() || undefined,
        items: validLines.map(l => ({
          skuCode: l.skuCode,
          invoicedQuantity: Number(l.invoicedQuantity),
          invoicedUnitPrice: Number(l.invoicedUnitPrice || 0),
        })),
      });
      toast.success(`Invoice ${res.data.invoiceNumber} submitted (${res.data.status}).`);
      setInvPo(null);
      fetchPortalExtras();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to submit invoice.'));
    } finally {
      setInvBusy(false);
    }
  };

  const openRespond = (scar: SupplierScar) => {
    setRespondingScar(scar);
    setScarForm({
      rootCause: scar.rootCause || '',
      correctiveAction: scar.correctiveAction || '',
      preventiveAction: scar.preventiveAction || '',
    });
  };

  const submitScarResponse = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!respondingScar) return;
    if (!scarForm.rootCause.trim() || !scarForm.correctiveAction.trim()) {
      toast.error('Root cause and corrective action are required.');
      return;
    }
    setScarSubmitting(true);
    try {
      await procurementApi.post(`/supplier-portal/scars/${respondingScar.id}/respond`, {
        rootCause: scarForm.rootCause.trim(),
        correctiveAction: scarForm.correctiveAction.trim(),
        preventiveAction: scarForm.preventiveAction.trim() || null,
      });
      toast.success(`Response submitted for ${respondingScar.scarNumber}`);
      setRespondingScar(null);
      fetchScars();
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'Failed to submit response');
    } finally {
      setScarSubmitting(false);
    }
  };

  const actionableScars = scars.filter(s => s.status === 'OPEN' || s.status === 'REJECTED');

  const quotedRfqIds = new Set(quotations.map(q => q.rfqId));
  const awaitingQuote = rfqs.filter(r => !quotedRfqIds.has(r.id));
  const wonCount = quotations.filter(q => q.status === 'SELECTED').length;

  const handleLogout = async () => {
    await logout();
    navigate('/supplier/login');
  };

  return (
    <div className="min-h-screen bg-slate-50">
      <div className="bg-slate-900 px-8 py-5 flex items-center justify-between">
        <div>
          <p className="text-[10px] font-black text-slate-500 uppercase tracking-widest">Supplier Portal</p>
          <h1 className="text-lg font-black text-white">{user?.username || 'Supplier'}</h1>
        </div>
        <button onClick={handleLogout}
          className="flex items-center gap-2 px-4 py-2 text-slate-400 hover:text-white hover:bg-slate-800 rounded-xl text-xs font-bold transition">
          <LogOut size={14} /> Logout
        </button>
      </div>

      <div className="p-8 space-y-8">
        {loading ? (
          <p className="text-sm text-slate-400">Loading...</p>
        ) : (
          <>
            <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
              <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                <div className="flex items-center gap-2 text-slate-400 mb-1"><Send size={14} /><span className="text-[10px] font-black uppercase tracking-widest">Open RFQs</span></div>
                <p className="text-2xl font-black text-slate-900">{rfqs.length}</p>
              </div>
              <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                <div className="flex items-center gap-2 text-amber-500 mb-1"><Clock size={14} /><span className="text-[10px] font-black uppercase tracking-widest">Awaiting Your Quote</span></div>
                <p className="text-2xl font-black text-slate-900">{awaitingQuote.length}</p>
              </div>
              <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                <div className="flex items-center gap-2 text-slate-400 mb-1"><FileText size={14} /><span className="text-[10px] font-black uppercase tracking-widest">Quotes Submitted</span></div>
                <p className="text-2xl font-black text-slate-900">{quotations.length}</p>
              </div>
              <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                <div className="flex items-center gap-2 text-emerald-500 mb-1"><Trophy size={14} /><span className="text-[10px] font-black uppercase tracking-widest">Won</span></div>
                <p className="text-2xl font-black text-slate-900">{wonCount}</p>
              </div>
            </div>

            {scars.length > 0 && (
              <div>
                <h2 className="text-sm font-black text-slate-900 uppercase tracking-wide mb-3 flex items-center gap-2">
                  <ShieldAlert size={16} className="text-red-500" /> Supplier Corrective Action Requests (SCAR)
                  {actionableScars.length > 0 && (
                    <span className="text-[10px] font-black px-2 py-0.5 rounded-full bg-red-600 text-white">
                      {actionableScars.length} action required
                    </span>
                  )}
                </h2>
                <div className="space-y-3">
                  {scars.map(scar => (
                    <div key={scar.id} className={`bg-white p-4 rounded-2xl border shadow-sm ${
                      scar.status === 'OPEN' || scar.status === 'REJECTED' ? 'border-red-200' : 'border-slate-100'
                    }`}>
                      <div className="flex items-start justify-between gap-4">
                        <div className="min-w-0">
                          <p className="font-bold text-slate-800 flex items-center gap-2 flex-wrap">
                            <span className="font-mono">{scar.scarNumber}</span>
                            <span className={`text-[10px] font-black px-2.5 py-0.5 rounded-full border ${scarStatusStyle[scar.status]}`}>
                              {scarStatusLabel[scar.status]}
                            </span>
                            {scar.overdue && (
                              <span className="text-[10px] font-black px-2 py-0.5 rounded-full bg-red-600 text-white">Overdue</span>
                            )}
                          </p>
                          <p className="text-xs text-slate-500 mt-1">
                            PO <b>{scar.poNumber}</b> · {scar.skuCode}{scar.batchNumber ? ` · Batch ${scar.batchNumber}` : ''} · NCR {scar.ncrNumber} · <b>{scar.rejectedQuantity}</b> rejected
                          </p>
                          {scar.issueSummary && <p className="text-xs text-slate-600 mt-1">{scar.issueSummary}</p>}
                          {scar.status === 'REJECTED' && scar.verificationRemarks && (
                            <p className="text-xs text-orange-700 mt-1"><b>QA feedback:</b> {scar.verificationRemarks}</p>
                          )}
                          {scar.status === 'CLOSED' && scar.verificationRemarks && (
                            <p className="text-xs text-emerald-700 mt-1"><b>Closed:</b> {scar.verificationRemarks}</p>
                          )}
                        </div>
                        <div className="text-right shrink-0">
                          <p className="text-[10px] text-slate-400 font-bold uppercase">Response due</p>
                          <p className={`text-xs font-bold ${scar.overdue ? 'text-red-600' : 'text-slate-700'}`}>
                            {scar.dueDate ? new Date(scar.dueDate).toLocaleDateString() : '—'}
                          </p>
                          {(scar.status === 'OPEN' || scar.status === 'REJECTED') && (
                            <button onClick={() => openRespond(scar)}
                              className="mt-2 px-3 py-1.5 bg-red-600 hover:bg-red-700 text-white text-[11px] font-black rounded-lg">
                              Submit Root Cause &amp; CAPA
                            </button>
                          )}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}

            <div>
              <h2 className="text-sm font-black text-slate-900 uppercase tracking-wide mb-3">Open Requests for Quotation</h2>
              <div className="space-y-3">
                {rfqs.map(r => (
                  <Link key={r.id} to={`/supplier/rfqs/${r.id}`}
                    className="flex items-center justify-between bg-white p-4 rounded-2xl border border-slate-100 shadow-sm hover:shadow-md transition">
                    <div>
                      <p className="font-bold text-slate-800">{r.rfqNumber} — {r.partName}</p>
                      <p className="text-xs text-slate-500">Qty {r.quantity} · Quote by {new Date(r.dueDate).toLocaleString()}</p>
                    </div>
                    {quotedRfqIds.has(r.id) ? (
                      <span className="text-[10px] font-black px-2.5 py-1 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200">Quoted</span>
                    ) : (
                      <span className="text-[10px] font-black px-2.5 py-1 rounded-full bg-amber-50 text-amber-700 border border-amber-200">Action Needed</span>
                    )}
                  </Link>
                ))}
                {rfqs.length === 0 && <p className="text-sm text-slate-400">No open RFQs right now.</p>}
              </div>
            </div>

            <div>
              <h2 className="text-sm font-black text-slate-900 uppercase tracking-wide mb-3">Quotation History</h2>
              <div className="bg-white rounded-3xl border border-slate-100 shadow-sm overflow-hidden">
                <div className="overflow-x-auto">
                <table className="w-full text-sm">
                  <thead className="bg-slate-50 text-[10px] font-black uppercase text-slate-400 tracking-widest">
                    <tr>
                      <th className="text-left px-6 py-3">RFQ</th>
                      <th className="text-left px-6 py-3">Part</th>
                      <th className="text-left px-6 py-3">Your Price</th>
                      <th className="text-left px-6 py-3">Lead Time</th>
                      <th className="text-left px-6 py-3">Submitted</th>
                      <th className="text-left px-6 py-3">Outcome</th>
                    </tr>
                  </thead>
                  <tbody>
                    {quotations.map(q => (
                      <tr key={q.id} className="border-t border-slate-100">
                        <td className="px-6 py-3 font-bold text-slate-800">{q.rfqNumber}</td>
                        <td className="px-6 py-3">{q.partName}</td>
                        <td className="px-6 py-3">₹{q.unitPrice} <span className="text-slate-400">(₹{q.totalPrice} total)</span></td>
                        <td className="px-6 py-3">{q.leadTimeDays} days</td>
                        <td className="px-6 py-3 text-xs text-slate-500">{new Date(q.submittedAt).toLocaleString()}</td>
                        <td className="px-6 py-3">
                          <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${quoteStatusStyle[q.status]}`}>
                            {quoteStatusLabel[q.status]}
                          </span>
                        </td>
                      </tr>
                    ))}
                    {quotations.length === 0 && (
                      <tr><td colSpan={6} className="px-6 py-8 text-center text-slate-300 text-xs font-bold uppercase">No quotations submitted yet</td></tr>
                    )}
                  </tbody>
                </table>
                </div>
              </div>
            </div>

            <div>
              <h2 className="text-sm font-black text-slate-900 uppercase tracking-wide mb-3 flex items-center gap-2">
                <Truck size={16} className="text-slate-400" /> Your Purchase Orders
              </h2>
              <div className="bg-white rounded-3xl border border-slate-100 shadow-sm overflow-hidden">
                <div className="overflow-x-auto">
                <table className="w-full text-sm">
                  <thead className="bg-slate-50 text-[10px] font-black uppercase text-slate-400 tracking-widest">
                    <tr>
                      <th className="text-left px-6 py-3">PO Number</th>
                      <th className="text-left px-6 py-3">Order Date</th>
                      <th className="text-left px-6 py-3">Delivery Date</th>
                      <th className="text-left px-6 py-3">Amount</th>
                      <th className="text-left px-6 py-3">Flow-Downs / Compliance</th>
                      <th className="text-left px-6 py-3">Status</th>
                      <th className="text-right px-6 py-3">Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {purchaseOrders.map(po => (
                      <tr key={po.id} className="border-t border-slate-100">
                        <td className="px-6 py-3">
                          <div className="font-bold text-slate-800">{po.poNumber}</div>
                          {po.acknowledgedAt && (
                            <div className="text-[10px] text-emerald-700 font-bold flex items-center gap-1 mt-0.5">
                              <CheckCircle2 size={10} /> Ack {po.promisedDeliveryDate ? `· ETA ${po.promisedDeliveryDate}` : ''}
                            </div>
                          )}
                        </td>
                        <td className="px-6 py-3 text-xs text-slate-500">{new Date(po.orderDate).toLocaleDateString()}</td>
                        <td className="px-6 py-3 text-xs text-slate-500">{po.deliveryDate ? new Date(po.deliveryDate).toLocaleDateString() : '—'}</td>
                        <td className="px-6 py-3">{po.currency} {po.totalAmount}</td>
                        <td className="px-6 py-3">
                          <div className="flex flex-wrap gap-1">
                            {po.requireCoc && <span className="text-[9px] font-black px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 border border-indigo-200">CoC/MTR</span>}
                            {po.requireCounterfeitPrevention && <span className="text-[9px] font-black px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 border border-slate-200">AS5553</span>}
                            {po.minShelfLifePercent != null && <span className="text-[9px] font-black px-1.5 py-0.5 rounded bg-amber-50 text-amber-700 border border-amber-200">≥{po.minShelfLifePercent}% Life</span>}
                            {po.exportLicenceNumber && <span className="text-[9px] font-black px-1.5 py-0.5 rounded bg-red-50 text-red-700 border border-red-200 font-mono">{po.exportLicenceNumber}</span>}
                          </div>
                        </td>
                        <td className="px-6 py-3">
                          <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${poStatusStyle[po.status]}`}>
                            {poStatusLabel[po.status] || po.status}
                          </span>
                        </td>
                        <td className="px-6 py-3 text-right">
                          <div className="flex justify-end flex-wrap gap-1.5">
                            {!po.acknowledgedAt && po.status !== 'CANCELLED' && (
                              <button onClick={() => openAckModal(po)}
                                className="px-2.5 py-1 bg-indigo-600 hover:bg-indigo-700 text-white text-[10px] font-black rounded-lg">
                                Acknowledge PO
                              </button>
                            )}
                            {(po.status === 'SENT_TO_VENDOR' || po.status === 'PARTIALLY_RECEIVED') && (
                              <button onClick={() => openAsnModal(po)}
                                className="px-2.5 py-1 bg-cyan-600 hover:bg-cyan-700 text-white text-[10px] font-black rounded-lg">
                                Send ASN
                              </button>
                            )}
                            {po.status !== 'CANCELLED' && (
                              <>
                                <button onClick={() => openDocModal(po)}
                                  className="px-2.5 py-1 bg-slate-100 hover:bg-slate-200 text-slate-800 text-[10px] font-black rounded-lg flex items-center gap-1">
                                  <Upload size={11} /> CoC / 8130-3
                                </button>
                                <button onClick={() => openInvoiceModal(po)}
                                  className="px-2.5 py-1 bg-emerald-600 hover:bg-emerald-700 text-white text-[10px] font-black rounded-lg flex items-center gap-1">
                                  <Receipt size={11} /> Invoice
                                </button>
                              </>
                            )}
                          </div>
                        </td>
                      </tr>
                    ))}
                    {purchaseOrders.length === 0 && (
                      <tr><td colSpan={7} className="px-6 py-8 text-center text-slate-300 text-xs font-bold uppercase">No purchase orders yet</td></tr>
                    )}
                  </tbody>
                </table>
                </div>
              </div>
            </div>

            {/* Step 5C: ASNs, Quality Docs & Submitted Invoices */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div>
                <h2 className="text-sm font-black text-slate-900 uppercase tracking-wide mb-3 flex items-center gap-2">
                  <Truck size={16} className="text-cyan-600" /> Your Advance Shipping Notices (ASN)
                </h2>
                <div className="bg-white rounded-3xl border border-slate-100 shadow-sm overflow-hidden p-4 space-y-2.5">
                  {asns.length === 0 ? (
                    <p className="text-xs text-slate-400 py-4 text-center">No ASNs submitted yet.</p>
                  ) : asns.map(a => (
                    <div key={a.id} className="p-3 bg-slate-50 rounded-2xl border border-slate-100 text-xs space-y-1">
                      <div className="flex justify-between font-bold">
                        <span className="font-mono text-slate-900">{a.asnNumber} · PO {a.poNumber}</span>
                        <span className="px-2 py-0.5 text-[10px] rounded-full bg-cyan-50 text-cyan-700 border border-cyan-200">{a.status}</span>
                      </div>
                      <div className="text-slate-500">
                        {a.carrier || 'Carrier N/A'}{a.trackingNumber ? ` · ${a.trackingNumber}` : ''}{a.expectedArrivalDate ? ` · ETA ${a.expectedArrivalDate}` : ''}
                      </div>
                      {a.lines.map((l, i) => (
                        <div key={i} className="text-[11px] font-mono text-slate-700">
                          {l.skuCode} ×{l.shippedQuantity}{l.batchNumber ? ` · Batch ${l.batchNumber}` : ''}{l.heatLotNumber ? ` · Heat ${l.heatLotNumber}` : ''}{l.expiryDate ? ` · Exp ${l.expiryDate}` : ''}
                        </div>
                      ))}
                    </div>
                  ))}
                </div>
              </div>

              <div>
                <h2 className="text-sm font-black text-slate-900 uppercase tracking-wide mb-3 flex items-center gap-2">
                  <FileText size={16} className="text-indigo-600" /> Uploaded Quality Docs &amp; Portal Invoices
                </h2>
                <div className="bg-white rounded-3xl border border-slate-100 shadow-sm overflow-hidden p-4 space-y-3">
                  {docs.map(d => (
                    <div key={d.id} className="flex items-center justify-between p-2.5 bg-slate-50 rounded-2xl border border-slate-100 text-xs">
                      <div className="min-w-0">
                        <div className="font-bold text-slate-800 truncate">{d.docNumber} · {d.title}</div>
                        <div className="text-[10px] text-slate-500 font-mono">{d.poNumber} · {d.docType} · SHA256 {d.sha256Checksum.slice(0, 10)}...</div>
                      </div>
                      <button onClick={() => downloadDoc(d)} className="p-1.5 text-indigo-600 hover:bg-indigo-50 rounded-lg">
                        <Download size={14} />
                      </button>
                    </div>
                  ))}
                  {invoices.map(inv => (
                    <div key={inv.id} className="flex items-center justify-between p-2.5 bg-emerald-50/40 rounded-2xl border border-emerald-100 text-xs">
                      <div>
                        <div className="font-bold text-slate-800 font-mono">{inv.invoiceNumber} · {inv.poNumber}</div>
                        <div className="text-[10px] text-slate-500">{inv.supplierInvoiceRef || 'Direct portal'} · {inv.currency} {inv.totalAmount}</div>
                      </div>
                      <span className={`px-2 py-0.5 text-[10px] font-black rounded-full border ${
                        inv.status === 'VARIANCE_HOLD' ? 'bg-amber-50 text-amber-700 border-amber-200' :
                        inv.status === 'PAID' || inv.status === 'APPROVED' || inv.status === 'MATCHED' ? 'bg-emerald-50 text-emerald-700 border-emerald-200' :
                        'bg-slate-100 text-slate-600 border-slate-200'
                      }`}>
                        {inv.status}
                      </span>
                    </div>
                  ))}
                  {docs.length === 0 && invoices.length === 0 && (
                    <p className="text-xs text-slate-400 py-4 text-center">No uploaded quality docs or invoices yet.</p>
                  )}
                </div>
              </div>
            </div>
          </>
        )}
      </div>

      {ackPo && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <form onSubmit={submitAcknowledge} className="bg-white rounded-2xl w-full max-w-md shadow-2xl p-6 space-y-4">
            <h2 className="text-lg font-black text-slate-900">Acknowledge {ackPo.poNumber}</h2>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Promised Delivery Date</label>
              <input type="date" value={ackPromisedDate} onChange={e => setAckPromisedDate(e.target.value)}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Confirmation / Flow-Down Notes</label>
              <textarea rows={3} value={ackNotes} onChange={e => setAckNotes(e.target.value)} placeholder="Order accepted with all AS9100 §8.4 flow-down terms."
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setAckPo(null)} className="px-4 py-2 text-sm font-bold text-slate-500">Cancel</button>
              <button type="submit" disabled={ackBusy} className="px-4 py-2 bg-indigo-600 text-white text-sm font-black rounded-xl disabled:opacity-50">
                {ackBusy ? 'Saving...' : 'Confirm Acknowledgement'}
              </button>
            </div>
          </form>
        </div>
      )}

      {asnPo && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <form onSubmit={submitAsn} className="bg-white rounded-2xl w-full max-w-2xl shadow-2xl flex flex-col max-h-[90vh]">
            <div className="p-5 border-b border-slate-100 flex justify-between items-center">
              <h2 className="text-lg font-black text-slate-900">Advance Shipping Notice — {asnPo.poNumber}</h2>
              <button type="button" onClick={() => setAsnPo(null)} className="text-slate-400 hover:text-slate-700"><X size={18} /></button>
            </div>
            <div className="p-5 space-y-4 overflow-y-auto">
              <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 text-xs">
                <div>
                  <label className="font-bold text-slate-500 uppercase block mb-1">Ship Date</label>
                  <input type="date" value={asnForm.shipDate} onChange={e => setAsnForm({ ...asnForm, shipDate: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl" />
                </div>
                <div>
                  <label className="font-bold text-slate-500 uppercase block mb-1">Expected Arrival</label>
                  <input type="date" value={asnForm.expectedArrivalDate} onChange={e => setAsnForm({ ...asnForm, expectedArrivalDate: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl" />
                </div>
                <div>
                  <label className="font-bold text-slate-500 uppercase block mb-1">Carrier</label>
                  <input value={asnForm.carrier} placeholder="FedEx / Blue Dart" onChange={e => setAsnForm({ ...asnForm, carrier: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl" />
                </div>
                <div>
                  <label className="font-bold text-slate-500 uppercase block mb-1">Tracking #</label>
                  <input value={asnForm.trackingNumber} placeholder="TRK-..." onChange={e => setAsnForm({ ...asnForm, trackingNumber: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl font-mono" />
                </div>
                <div className="col-span-2">
                  <label className="font-bold text-slate-500 uppercase block mb-1">Packing Slip / Challan #</label>
                  <input value={asnForm.packingSlipNumber} placeholder="PS-..." onChange={e => setAsnForm({ ...asnForm, packingSlipNumber: e.target.value })}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl font-mono" />
                </div>
              </div>
              <div className="space-y-2.5">
                <p className="text-xs font-black text-slate-500 uppercase">Shipment Line Lots &amp; Traceability</p>
                {asnLines.map((line, i) => (
                  <div key={i} className="p-3 bg-slate-50 rounded-xl border border-slate-200 grid grid-cols-2 sm:grid-cols-5 gap-2 text-xs">
                    <div>
                      <span className="text-[10px] font-bold text-slate-400">SKU</span>
                      <div className="font-mono font-bold text-slate-800">{line.skuCode}</div>
                    </div>
                    <div>
                      <label className="text-[10px] font-bold text-slate-400">Qty</label>
                      <input type="number" min={1} value={line.shippedQuantity}
                        onChange={e => {
                          const next = [...asnLines]; next[i].shippedQuantity = Number(e.target.value) || 0; setAsnLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg" />
                    </div>
                    <div>
                      <label className="text-[10px] font-bold text-slate-400">Vendor Batch</label>
                      <input value={line.batchNumber || ''} placeholder="LOT-..."
                        onChange={e => {
                          const next = [...asnLines]; next[i].batchNumber = e.target.value; setAsnLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg font-mono" />
                    </div>
                    <div>
                      <label className="text-[10px] font-bold text-slate-400">Heat / Melt Lot</label>
                      <input value={line.heatLotNumber || ''} placeholder="HEAT-..."
                        onChange={e => {
                          const next = [...asnLines]; next[i].heatLotNumber = e.target.value; setAsnLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg font-mono" />
                    </div>
                    <div>
                      <label className="text-[10px] font-bold text-slate-400">Expiry Date</label>
                      <input type="date" value={line.expiryDate || ''}
                        onChange={e => {
                          const next = [...asnLines]; next[i].expiryDate = e.target.value; setAsnLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg" />
                    </div>
                    <div className="col-span-2 sm:col-span-5">
                      <input value={line.serialNumbers || ''} placeholder="Serial numbers (comma-separated, if serial-tracked)"
                        onChange={e => {
                          const next = [...asnLines]; next[i].serialNumbers = e.target.value; setAsnLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg font-mono" />
                    </div>
                  </div>
                ))}
              </div>
            </div>
            <div className="p-5 border-t border-slate-100 flex justify-end gap-2">
              <button type="button" onClick={() => setAsnPo(null)} className="px-4 py-2 text-sm font-bold text-slate-500">Cancel</button>
              <button type="submit" disabled={asnBusy} className="px-4 py-2 bg-cyan-600 text-white text-sm font-black rounded-xl disabled:opacity-50">
                {asnBusy ? 'Submitting...' : 'Submit ASN'}
              </button>
            </div>
          </form>
        </div>
      )}

      {docPo && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <form onSubmit={submitDocUpload} className="bg-white rounded-2xl w-full max-w-md shadow-2xl p-6 space-y-4">
            <h2 className="text-lg font-black text-slate-900">Upload Document — {docPo.poNumber}</h2>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Document Type *</label>
              <select value={docType} onChange={e => setDocType(e.target.value as any)}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                <option value="COC">Certificate of Conformance (CoC)</option>
                <option value="FORM_8130_3">FAA 8130-3 / EASA Form 1</option>
                <option value="TEST_REPORT">Lab / Destructive Test Report</option>
                <option value="MTR">Material Test Report (MTR / Mill Cert)</option>
                <option value="FAIR">First Article Inspection Report (FAIR)</option>
                <option value="OTHER">Other Quality Record</option>
              </select>
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Title</label>
              <input value={docTitle} onChange={e => setDocTitle(e.target.value)} placeholder="e.g. Lot #123 CoC & Chemical Cert"
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            {asns.filter(a => a.purchaseOrderId === docPo.id).length > 0 && (
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Link to ASN (optional)</label>
                <select value={docAsnId} onChange={e => setDocAsnId(e.target.value ? Number(e.target.value) : '')}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="">None</option>
                  {asns.filter(a => a.purchaseOrderId === docPo.id).map(a => (
                    <option key={a.id} value={a.id}>{a.asnNumber}</option>
                  ))}
                </select>
              </div>
            )}
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">File (max 25 MB) *</label>
              <input required type="file" onChange={e => setDocFile(e.target.files?.[0] || null)} className="w-full text-xs text-slate-600" />
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setDocPo(null)} className="px-4 py-2 text-sm font-bold text-slate-500">Cancel</button>
              <button type="submit" disabled={docBusy || !docFile} className="px-4 py-2 bg-indigo-600 text-white text-sm font-black rounded-xl disabled:opacity-50">
                {docBusy ? 'Uploading...' : 'Upload'}
              </button>
            </div>
          </form>
        </div>
      )}

      {invPo && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <form onSubmit={submitInvoice} className="bg-white rounded-2xl w-full max-w-lg shadow-2xl flex flex-col max-h-[90vh]">
            <div className="p-5 border-b border-slate-100 flex justify-between items-center">
              <h2 className="text-lg font-black text-slate-900">Submit Invoice — {invPo.poNumber}</h2>
              <button type="button" onClick={() => setInvPo(null)} className="text-slate-400 hover:text-slate-700"><X size={18} /></button>
            </div>
            <div className="p-5 space-y-3 overflow-y-auto text-xs">
              <div>
                <label className="font-bold text-slate-500 uppercase block mb-1">Your Invoice Number / Ref *</label>
                <input required value={invRef} onChange={e => setInvRef(e.target.value)} placeholder="SUP-INV-2026-..."
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl font-mono" />
              </div>
              <div className="space-y-2">
                <p className="font-black text-slate-500 uppercase">Invoice Line Quantities (matched vs QA-accepted)</p>
                {invLines.map((l, idx) => (
                  <div key={idx} className="grid grid-cols-3 gap-2 p-2.5 bg-slate-50 rounded-xl border border-slate-200 items-center">
                    <div className="font-mono font-bold text-slate-800">{l.skuCode}</div>
                    <div>
                      <label className="text-[10px] text-slate-400">Qty</label>
                      <input type="number" min={0} value={l.invoicedQuantity}
                        onChange={e => {
                          const next = [...invLines]; next[idx].invoicedQuantity = e.target.value === '' ? '' : Number(e.target.value); setInvLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg" />
                    </div>
                    <div>
                      <label className="text-[10px] text-slate-400">Unit Price</label>
                      <input type="number" min={0} step="0.01" value={l.invoicedUnitPrice}
                        onChange={e => {
                          const next = [...invLines]; next[idx].invoicedUnitPrice = e.target.value === '' ? '' : Number(e.target.value); setInvLines(next);
                        }}
                        className="w-full px-2 py-1 bg-white border border-slate-200 rounded-lg" />
                    </div>
                  </div>
                ))}
              </div>
              <div>
                <label className="font-bold text-slate-500 uppercase block mb-1">Remarks</label>
                <input value={invRemarks} onChange={e => setInvRemarks(e.target.value)} placeholder="Optional invoice notes"
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl" />
              </div>
            </div>
            <div className="p-5 border-t border-slate-100 flex justify-end gap-2">
              <button type="button" onClick={() => setInvPo(null)} className="px-4 py-2 text-sm font-bold text-slate-500">Cancel</button>
              <button type="submit" disabled={invBusy} className="px-4 py-2 bg-emerald-600 text-white text-sm font-black rounded-xl disabled:opacity-50">
                {invBusy ? 'Matching...' : 'Submit for 3-Way Match'}
              </button>
            </div>
          </form>
        </div>
      )}

      {respondingScar && (
        <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
          <form onSubmit={submitScarResponse}
            className="bg-white rounded-2xl w-full max-w-lg shadow-2xl flex flex-col max-h-[90vh]">
            <div className="p-5 border-b border-slate-100 flex items-start justify-between">
              <div>
                <h2 className="text-lg font-black text-slate-900">Respond to {respondingScar.scarNumber}</h2>
                <p className="text-xs text-slate-500 mt-0.5">
                  PO {respondingScar.poNumber} · {respondingScar.skuCode} · {respondingScar.rejectedQuantity} rejected (NCR {respondingScar.ncrNumber})
                </p>
              </div>
              <button type="button" onClick={() => setRespondingScar(null)} className="p-1.5 text-slate-400 hover:text-slate-700">
                <X size={18} />
              </button>
            </div>
            <div className="p-5 space-y-4 overflow-y-auto">
              {([
                { key: 'rootCause', label: 'Root Cause *', placeholder: 'Why did the nonconformance happen? (e.g. 5-Why / fishbone result)' },
                { key: 'correctiveAction', label: 'Corrective Action *', placeholder: 'What has been done to fix this occurrence and contain affected stock?' },
                { key: 'preventiveAction', label: 'Preventive Action', placeholder: 'What will stop it from happening again?' },
              ] as const).map(f => (
                <div key={f.key}>
                  <label className="text-[11px] font-black uppercase text-slate-500">{f.label}</label>
                  <textarea rows={3} maxLength={2000} placeholder={f.placeholder}
                    value={scarForm[f.key]}
                    onChange={e => setScarForm(prev => ({ ...prev, [f.key]: e.target.value }))}
                    className="mt-1 w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
                </div>
              ))}
            </div>
            <div className="p-5 border-t border-slate-100 flex justify-end gap-2">
              <button type="button" onClick={() => setRespondingScar(null)}
                className="px-4 py-2 text-slate-500 text-sm font-bold">Cancel</button>
              <button type="submit" disabled={scarSubmitting}
                className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white text-sm font-black rounded-xl disabled:opacity-50">
                {scarSubmitting ? 'Submitting...' : 'Submit Response'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default SupplierDashboard;
