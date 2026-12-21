import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  Award, CheckCircle2, DollarSign, Loader2, PlusCircle, Printer,
  RefreshCw, ShieldCheck, X
} from 'lucide-react';
import workOrderApi from '../api/workOrderAxios';
import {
  ApiResponse, MroAircraft, MroQuote, MroReleaseCertificate, MroServiceOrder, MroTaskCard
} from '../types/workOrder';

const MroReleaseAndCommercialPage: React.FC = () => {
  const [tab, setTab] = useState<'release' | 'quotes' | 'services'>('release');
  const [loading, setLoading] = useState(true);
  const [fleet, setFleet] = useState<MroAircraft[]>([]);
  const [taskCards, setTaskCards] = useState<MroTaskCard[]>([]);
  const [certs, setCerts] = useState<MroReleaseCertificate[]>([]);
  const [quotes, setQuotes] = useState<MroQuote[]>([]);
  const [services, setServices] = useState<MroServiceOrder[]>([]);
  const [printCert, setPrintCert] = useState<MroReleaseCertificate | null>(null);

  const [showCertModal, setShowCertModal] = useState(false);
  const [certForm, setCertForm] = useState({
    formType: 'FAA_8130_3', aircraftId: '', taskCardId: '', partDescription: '', partNumber: '',
    serialOrBatch: '', quantity: '1', workStatus: 'INSPECTED', certifyingLicenceNo: '', remarks: '',
  });

  const [showQuoteModal, setShowQuoteModal] = useState(false);
  const [quoteForm, setQuoteForm] = useState({
    aircraftId: '', customerName: '', quoteType: 'TIME_AND_MATERIALS',
    estimatedLabourHours: '', labourRate: '95', estimatedMaterialCost: '',
    flatRateAmount: '', nteCapAmount: '', notes: '',
  });

  const [showSvcModal, setShowSvcModal] = useState(false);
  const [svcForm, setSvcForm] = useState({
    orderCategory: 'CORE_EXCHANGE', aircraftId: '', customerOrVendor: '',
    partNumber: '', partName: '', removedSerialNumber: '', replacementSerialNumber: '',
    coreDepositAmount: '', coreDueDate: '', claimAmount: '', defectSummary: '',
  });

  const loadAll = async () => {
    setLoading(true);
    try {
      const [fl, c, q, s, tc] = await Promise.all([
        workOrderApi.get<ApiResponse<MroAircraft[]>>('/work-orders/mro/aircraft'),
        workOrderApi.get<ApiResponse<MroReleaseCertificate[]>>('/work-orders/mro/release-certificates'),
        workOrderApi.get<ApiResponse<MroQuote[]>>('/work-orders/mro/quotes'),
        workOrderApi.get<ApiResponse<MroServiceOrder[]>>('/work-orders/mro/service-orders'),
        workOrderApi.get<ApiResponse<MroTaskCard[]>>('/work-orders/mro/task-cards'),
      ]);
      setFleet(fl.data.data || []);
      setCerts(c.data.data || []);
      setQuotes(q.data.data || []);
      setServices(s.data.data || []);
      setTaskCards(tc.data.data || []);
    } catch {
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { loadAll(); }, []);

  const handleIssueCert = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await workOrderApi.post('/work-orders/mro/release-certificates', {
        formType: certForm.formType,
        aircraftId: Number(certForm.aircraftId),
        taskCardId: certForm.taskCardId ? Number(certForm.taskCardId) : undefined,
        partDescription: certForm.partDescription,
        partNumber: certForm.partNumber,
        serialOrBatch: certForm.serialOrBatch || undefined,
        quantity: Number(certForm.quantity || 1),
        workStatus: certForm.workStatus,
        certifyingLicenceNo: certForm.certifyingLicenceNo,
        remarks: certForm.remarks || undefined,
      });
      toast.success('Airworthiness Release Certificate issued');
      setShowCertModal(false);
      setCertForm({ formType: 'FAA_8130_3', aircraftId: '', taskCardId: '', partDescription: '', partNumber: '', serialOrBatch: '', quantity: '1', workStatus: 'INSPECTED', certifyingLicenceNo: '', remarks: '' });
      loadAll();
    } catch {}
  };

  const handleRevokeCert = async (id: number, certNo: string) => {
    try {
      await workOrderApi.post(`/work-orders/mro/release-certificates/${id}/revoke`, null, {
        params: { reason: 'Revoked via MRO Console' },
      });
      toast.success(`Certificate ${certNo} revoked`);
      loadAll();
    } catch {}
  };

  const handleCreateQuote = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await workOrderApi.post('/work-orders/mro/quotes', {
        aircraftId: Number(quoteForm.aircraftId),
        customerName: quoteForm.customerName,
        quoteType: quoteForm.quoteType,
        estimatedLabourHours: quoteForm.estimatedLabourHours !== '' ? Number(quoteForm.estimatedLabourHours) : 0,
        labourRate: quoteForm.labourRate !== '' ? Number(quoteForm.labourRate) : 95,
        estimatedMaterialCost: quoteForm.estimatedMaterialCost !== '' ? Number(quoteForm.estimatedMaterialCost) : 0,
        flatRateAmount: quoteForm.flatRateAmount !== '' ? Number(quoteForm.flatRateAmount) : undefined,
        nteCapAmount: quoteForm.nteCapAmount !== '' ? Number(quoteForm.nteCapAmount) : undefined,
        notes: quoteForm.notes || undefined,
      });
      toast.success('MRO Quote created');
      setShowQuoteModal(false);
      setQuoteForm({ aircraftId: '', customerName: '', quoteType: 'TIME_AND_MATERIALS', estimatedLabourHours: '', labourRate: '95', estimatedMaterialCost: '', flatRateAmount: '', nteCapAmount: '', notes: '' });
      loadAll();
    } catch {}
  };

  const handleQuoteStatus = async (id: number, status: string) => {
    try {
      await workOrderApi.post(`/work-orders/mro/quotes/${id}/status`, null, { params: { status } });
      toast.success(`Quote marked ${status}`);
      loadAll();
    } catch {}
  };

  const handleCreateServiceOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await workOrderApi.post('/work-orders/mro/service-orders', {
        orderCategory: svcForm.orderCategory,
        aircraftId: svcForm.aircraftId ? Number(svcForm.aircraftId) : undefined,
        customerOrVendor: svcForm.customerOrVendor,
        partNumber: svcForm.partNumber,
        partName: svcForm.partName,
        removedSerialNumber: svcForm.removedSerialNumber || undefined,
        replacementSerialNumber: svcForm.replacementSerialNumber || undefined,
        coreDepositAmount: svcForm.coreDepositAmount !== '' ? Number(svcForm.coreDepositAmount) : 0,
        coreDueDate: svcForm.coreDueDate || undefined,
        claimAmount: svcForm.claimAmount !== '' ? Number(svcForm.claimAmount) : 0,
        defectSummary: svcForm.defectSummary || undefined,
      });
      toast.success('MRO commercial order created');
      setShowSvcModal(false);
      setSvcForm({ orderCategory: 'CORE_EXCHANGE', aircraftId: '', customerOrVendor: '', partNumber: '', partName: '', removedSerialNumber: '', replacementSerialNumber: '', coreDepositAmount: '', coreDueDate: '', claimAmount: '', defectSummary: '' });
      loadAll();
    } catch {}
  };

  const handleServiceStatus = async (id: number, status: string) => {
    try {
      await workOrderApi.post(`/work-orders/mro/service-orders/${id}/status`, { status });
      toast.success(`Order updated to ${status}`);
      loadAll();
    } catch {}
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-emerald-600 rounded-2xl text-white"><Award size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">MRO Release Certificates & Commercial</h1>
            <p className="text-slate-500 text-sm font-medium">
              FAA 8130-3 / EASA Form 1 Release-to-Service, T&M / Flat-Rate / NTE Quotes, Core Exchange, Repair-and-Return & Warranty Claims.
            </p>
          </div>
        </div>
        <div className="flex flex-wrap gap-2">
          <button onClick={() => setShowCertModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 bg-emerald-600 text-white text-xs font-black rounded-xl hover:bg-emerald-700">
            <ShieldCheck size={14} /> Issue 8130-3 / Form 1
          </button>
          <button onClick={() => setShowQuoteModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 bg-indigo-600 text-white text-xs font-black rounded-xl hover:bg-indigo-700">
            <DollarSign size={14} /> New MRO Quote
          </button>
          <button onClick={() => setShowSvcModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 bg-slate-900 text-white text-xs font-black rounded-xl hover:bg-slate-800">
            <PlusCircle size={14} /> Core / Repair / Warranty
          </button>
        </div>
      </div>

      <div className="flex flex-wrap gap-2">
        <button onClick={() => setTab('release')}
          className={`px-4 py-2 rounded-xl text-xs font-black ${tab === 'release' ? 'bg-slate-900 text-white' : 'bg-white text-slate-600 border border-slate-200'}`}>
          FAA 8130-3 / EASA Form 1 ({certs.length})
        </button>
        <button onClick={() => setTab('quotes')}
          className={`px-4 py-2 rounded-xl text-xs font-black ${tab === 'quotes' ? 'bg-slate-900 text-white' : 'bg-white text-slate-600 border border-slate-200'}`}>
          MRO Quotes ({quotes.length})
        </button>
        <button onClick={() => setTab('services')}
          className={`px-4 py-2 rounded-xl text-xs font-black ${tab === 'services' ? 'bg-slate-900 text-white' : 'bg-white text-slate-600 border border-slate-200'}`}>
          Core Exchange / Repair & Return / Warranty ({services.length})
        </button>
      </div>

      {loading ? (
        <div className="bg-white rounded-3xl p-16 text-center"><Loader2 className="animate-spin text-emerald-500 mx-auto" size={28} /></div>
      ) : tab === 'release' ? (
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {certs.length === 0 ? (
            <div className="p-16 text-center text-xs font-bold text-slate-400 uppercase">No release certificates issued yet</div>
          ) : (
            <div className="divide-y divide-slate-50">
              {certs.map(c => (
                <div key={c.id} className="p-5 flex flex-wrap items-center justify-between gap-3 text-xs">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-mono font-black text-emerald-700">{c.certificateNumber}</span>
                      <span className="px-2 py-0.5 rounded bg-slate-900 text-white text-[10px] font-black">{c.formType.replace(/_/g, ' ')}</span>
                      <span className={`px-2 py-0.5 rounded-full text-[10px] font-black ${c.status === 'REVOKED' ? 'bg-red-100 text-red-700' : 'bg-emerald-50 text-emerald-700'}`}>{c.status}</span>
                      <span className="font-black text-slate-900 text-sm">{c.partDescription} ({c.partNumber})</span>
                    </div>
                    <div className="text-slate-500 font-semibold mt-1">
                      Tail: {c.tailNumber} ({c.aircraftType}) · Qty {c.quantity} · Status: {c.workStatus}
                      · Signed by {c.certifyingStaffName} ({c.certifyingAuthority} {c.certifyingLicenceNo})
                    </div>
                    <div className="font-mono text-[10px] text-slate-400 mt-0.5">SHA-256: {c.signatureHash.slice(0, 24)}...</div>
                  </div>
                  <div className="flex items-center gap-2">
                    <button onClick={() => setPrintCert(c)}
                      className="flex items-center gap-1.5 px-3 py-1.5 bg-slate-100 text-slate-800 font-black rounded-xl hover:bg-slate-200">
                      <Printer size={13} /> Print Tag
                    </button>
                    {c.status === 'ISSUED' && (
                      <button onClick={() => handleRevokeCert(c.id, c.certificateNumber)}
                        className="px-3 py-1.5 bg-red-50 text-red-700 font-black rounded-xl hover:bg-red-100">
                        Revoke
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      ) : tab === 'quotes' ? (
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {quotes.length === 0 ? (
            <div className="p-16 text-center text-xs font-bold text-slate-400 uppercase">No MRO quotes yet</div>
          ) : (
            <div className="divide-y divide-slate-50">
              {quotes.map(q => (
                <div key={q.id} className="p-5 flex flex-wrap items-center justify-between gap-3 text-xs">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-mono font-black text-indigo-700">{q.quoteNumber}</span>
                      <span className="px-2 py-0.5 rounded bg-indigo-50 text-indigo-700 text-[10px] font-black">{q.quoteType.replace(/_/g, ' ')}</span>
                      <span className="font-black text-slate-900 text-sm">{q.customerName} · {q.tailNumber}</span>
                    </div>
                    <div className="text-slate-500 font-semibold mt-1">
                      Quoted: <span className="font-black text-slate-900">${Number(q.quotedTotal).toFixed(2)}</span>
                      {q.nteCapAmount != null && ` (NTE Cap $${Number(q.nteCapAmount).toFixed(2)})`}
                      · Logged Actual Labour: ${Number(q.actualLabourCost).toFixed(2)} · Status: <span className="font-black">{q.status}</span>
                    </div>
                  </div>
                  {q.status === 'DRAFT' && (
                    <div className="flex gap-2">
                      <button onClick={() => handleQuoteStatus(q.id, 'APPROVED')}
                        className="px-3 py-1.5 bg-emerald-600 text-white font-black rounded-xl text-[11px]">Approve Quote</button>
                      <button onClick={() => handleQuoteStatus(q.id, 'REJECTED')}
                        className="px-3 py-1.5 bg-red-500 text-white font-black rounded-xl text-[11px]">Reject</button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>
      ) : (
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {services.length === 0 ? (
            <div className="p-16 text-center text-xs font-bold text-slate-400 uppercase">No core exchange / repair / warranty records yet</div>
          ) : (
            <div className="divide-y divide-slate-50">
              {services.map(s => (
                <div key={s.id} className="p-5 flex flex-wrap items-center justify-between gap-3 text-xs">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-mono font-black text-slate-900">{s.serviceNumber}</span>
                      <span className="px-2 py-0.5 rounded bg-amber-100 text-amber-800 text-[10px] font-black">{s.orderCategory.replace(/_/g, ' ')}</span>
                      <span className="font-black text-slate-900 text-sm">{s.partName} ({s.partNumber})</span>
                    </div>
                    <div className="text-slate-500 font-semibold mt-1">
                      Counterparty: {s.customerOrVendor}{s.tailNumber ? ` · Tail: ${s.tailNumber}` : ''}
                      {s.coreDepositAmount > 0 ? ` · Core Deposit: $${Number(s.coreDepositAmount).toFixed(2)}` : ''}
                      {s.claimAmount > 0 ? ` · Claim: $${Number(s.claimAmount).toFixed(2)}` : ''}
                      · Status: <span className="font-black text-slate-800">{s.status}</span>
                    </div>
                  </div>
                  {s.status !== 'COMPLETED' && s.status !== 'SETTLED' && (
                    <button onClick={() => handleServiceStatus(s.id, s.orderCategory === 'WARRANTY_CLAIM' ? 'SETTLED' : 'COMPLETED')}
                      className="flex items-center gap-1 px-3 py-1.5 bg-emerald-600 text-white font-black rounded-xl text-[11px]">
                      <RefreshCw size={12} /> {s.orderCategory === 'CORE_EXCHANGE' ? 'Record Core Returned' : s.orderCategory === 'WARRANTY_CLAIM' ? 'Settle Claim' : 'Complete Return'}
                    </button>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Issue Release Cert Modal */}
      {showCertModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleIssueCert} className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">Issue Release Certificate</h2>
              <button type="button" onClick={() => setShowCertModal(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <select value={certForm.formType} onChange={e => setCertForm({ ...certForm, formType: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                <option value="FAA_8130_3">FAA Form 8130-3</option>
                <option value="EASA_FORM_1">EASA Form 1</option>
              </select>
              <select required value={certForm.aircraftId} onChange={e => setCertForm({ ...certForm, aircraftId: e.target.value, taskCardId: '' })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                <option value="">Select aircraft...</option>
                {fleet.map(a => <option key={a.id} value={a.id}>{a.tailNumber} ({a.aircraftType})</option>)}
              </select>
            </div>
            <select value={certForm.taskCardId} onChange={e => setCertForm({ ...certForm, taskCardId: e.target.value })}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs">
              <option value="">Optional: Link Signed-Off Task Card...</option>
              {taskCards.filter(tc => (!certForm.aircraftId || tc.aircraftId === Number(certForm.aircraftId)) && tc.status === 'SIGNED_OFF')
                .map(tc => <option key={tc.id} value={tc.id}>{tc.cardNumber} · {tc.title}</option>)}
            </select>
            <div className="grid grid-cols-2 gap-3">
              <input required placeholder="Part Description *" value={certForm.partDescription} onChange={e => setCertForm({ ...certForm, partDescription: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              <input required placeholder="Part Number *" value={certForm.partNumber} onChange={e => setCertForm({ ...certForm, partNumber: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="grid grid-cols-3 gap-2">
              <input placeholder="Serial / Batch" value={certForm.serialOrBatch} onChange={e => setCertForm({ ...certForm, serialOrBatch: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input type="number" min={1} placeholder="Qty" value={certForm.quantity} onChange={e => setCertForm({ ...certForm, quantity: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <select value={certForm.workStatus} onChange={e => setCertForm({ ...certForm, workStatus: e.target.value })}
                className="px-2 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                <option value="INSPECTED">INSPECTED</option>
                <option value="REPAIRED">REPAIRED</option>
                <option value="OVERHAULED">OVERHAULED</option>
                <option value="MODIFIED">MODIFIED</option>
              </select>
            </div>
            <input required placeholder="Certifying Mechanic Licence # *" value={certForm.certifyingLicenceNo}
              onChange={e => setCertForm({ ...certForm, certifyingLicenceNo: e.target.value })}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowCertModal(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-emerald-600 text-white text-xs font-black rounded-xl">Verify Licence & Issue</button>
            </div>
          </form>
        </div>
      )}

      {/* Quote Modal */}
      {showQuoteModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleCreateQuote} className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">Create MRO Quote</h2>
              <button type="button" onClick={() => setShowQuoteModal(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <select required value={quoteForm.aircraftId} onChange={e => setQuoteForm({ ...quoteForm, aircraftId: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                <option value="">Select aircraft...</option>
                {fleet.map(a => <option key={a.id} value={a.id}>{a.tailNumber} ({a.aircraftType})</option>)}
              </select>
              <select value={quoteForm.quoteType} onChange={e => setQuoteForm({ ...quoteForm, quoteType: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                <option value="TIME_AND_MATERIALS">Time & Materials</option>
                <option value="FLAT_RATE">Flat Rate</option>
                <option value="NOT_TO_EXCEED">Not-To-Exceed (NTE)</option>
              </select>
            </div>
            <input required placeholder="Customer / Airline Name *" value={quoteForm.customerName}
              onChange={e => setQuoteForm({ ...quoteForm, customerName: e.target.value })}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            <div className="grid grid-cols-3 gap-2">
              <input type="number" step="0.5" placeholder="Est Hrs" value={quoteForm.estimatedLabourHours}
                onChange={e => setQuoteForm({ ...quoteForm, estimatedLabourHours: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input type="number" step="0.01" placeholder="Rate $/hr" value={quoteForm.labourRate}
                onChange={e => setQuoteForm({ ...quoteForm, labourRate: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input type="number" step="0.01" placeholder="Est Material $" value={quoteForm.estimatedMaterialCost}
                onChange={e => setQuoteForm({ ...quoteForm, estimatedMaterialCost: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <input type="number" step="0.01" placeholder="Flat Rate Amount $" value={quoteForm.flatRateAmount}
                onChange={e => setQuoteForm({ ...quoteForm, flatRateAmount: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input type="number" step="0.01" placeholder="NTE Cap $" value={quoteForm.nteCapAmount}
                onChange={e => setQuoteForm({ ...quoteForm, nteCapAmount: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowQuoteModal(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-indigo-600 text-white text-xs font-black rounded-xl">Save Quote</button>
            </div>
          </form>
        </div>
      )}

      {/* Core Exchange / Repair & Return / Warranty Modal */}
      {showSvcModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleCreateServiceOrder} className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">MRO Commercial Order</h2>
              <button type="button" onClick={() => setShowSvcModal(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <select value={svcForm.orderCategory} onChange={e => setSvcForm({ ...svcForm, orderCategory: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                <option value="CORE_EXCHANGE">Core Exchange</option>
                <option value="REPAIR_AND_RETURN">Repair & Return</option>
                <option value="WARRANTY_CLAIM">Warranty Claim</option>
              </select>
              <select value={svcForm.aircraftId} onChange={e => setSvcForm({ ...svcForm, aircraftId: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                <option value="">Optional Aircraft...</option>
                {fleet.map(a => <option key={a.id} value={a.id}>{a.tailNumber}</option>)}
              </select>
            </div>
            <input required placeholder="Customer / OEM Vendor *" value={svcForm.customerOrVendor}
              onChange={e => setSvcForm({ ...svcForm, customerOrVendor: e.target.value })}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            <div className="grid grid-cols-2 gap-3">
              <input required placeholder="Part Number *" value={svcForm.partNumber}
                onChange={e => setSvcForm({ ...svcForm, partNumber: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              <input required placeholder="Part Name *" value={svcForm.partName}
                onChange={e => setSvcForm({ ...svcForm, partName: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <input type="number" step="0.01" placeholder="Core Deposit $" value={svcForm.coreDepositAmount}
                onChange={e => setSvcForm({ ...svcForm, coreDepositAmount: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              <input type="number" step="0.01" placeholder="Warranty Claim $" value={svcForm.claimAmount}
                onChange={e => setSvcForm({ ...svcForm, claimAmount: e.target.value })}
                className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowSvcModal(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-slate-900 text-white text-xs font-black rounded-xl">Create Order</button>
            </div>
          </form>
        </div>
      )}

      {/* Printable FAA 8130-3 / EASA Form 1 Modal */}
      {printCert && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/70 p-4">
          <div className="bg-white rounded-3xl shadow-2xl w-full max-w-2xl p-6 space-y-4 border-2 border-slate-900">
            <div className="flex items-center justify-between border-b-2 border-slate-900 pb-3">
              <div>
                <div className="text-xs font-black uppercase text-slate-500">Authorized Release Certificate</div>
                <h3 className="text-xl font-black text-slate-900">
                  {printCert.formType === 'FAA_8130_3' ? 'FAA FORM 8130-3 — AIRWORTHINESS APPROVAL TAG' : 'EASA FORM 1 — AUTHORISED RELEASE CERTIFICATE'}
                </h3>
              </div>
              <button onClick={() => setPrintCert(null)} className="text-slate-400"><X size={18} /></button>
            </div>

            <div className="grid grid-cols-2 gap-3 text-xs border border-slate-300 p-4 rounded-xl bg-slate-50">
              <div><span className="font-bold text-slate-500">Tracking Number:</span> <span className="font-mono font-black">{printCert.certificateNumber}</span></div>
              <div><span className="font-bold text-slate-500">Aircraft Tail / Type:</span> <span className="font-black">{printCert.tailNumber} ({printCert.aircraftType})</span></div>
              <div><span className="font-bold text-slate-500">Description:</span> <span className="font-black">{printCert.partDescription}</span></div>
              <div><span className="font-bold text-slate-500">Part Number:</span> <span className="font-mono font-black">{printCert.partNumber}</span></div>
              <div><span className="font-bold text-slate-500">Serial / Batch:</span> <span className="font-mono">{printCert.serialOrBatch || 'N/A'}</span></div>
              <div><span className="font-bold text-slate-500">Quantity / Status:</span> <span className="font-black">{printCert.quantity} · {printCert.workStatus}</span></div>
              <div className="col-span-2"><span className="font-bold text-slate-500">Remarks:</span> {printCert.remarks || 'Certifies that the items identified above were inspected/maintained in conformity with approved data.'}</div>
              <div className="col-span-2 pt-2 border-t border-slate-300 flex justify-between items-center">
                <div>
                  <div className="font-black text-emerald-700 flex items-center gap-1">
                    <CheckCircle2 size={14} /> Signed: {printCert.certifyingStaffName} ({printCert.certifyingAuthority} · {printCert.certifyingCategory})
                  </div>
                  <div className="text-[11px] text-slate-500">Licence: {printCert.certifyingLicenceNo} · Issued: {new Date(printCert.issuedAt).toLocaleString()}</div>
                </div>
              </div>
              <div className="col-span-2 font-mono text-[10px] text-slate-400 break-all">Signature Hash: {printCert.signatureHash}</div>
            </div>

            <div className="flex justify-end gap-2">
              <button onClick={() => window.print()} className="px-4 py-2 bg-slate-900 text-white text-xs font-black rounded-xl flex items-center gap-1">
                <Printer size={14} /> Print Tag
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default MroReleaseAndCommercialPage;
