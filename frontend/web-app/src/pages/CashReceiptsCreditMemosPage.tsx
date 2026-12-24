import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  BadgeDollarSign, FileMinus2, Loader2, PlusCircle, X, XCircle
} from 'lucide-react';
import financeApi from '../api/financeAxios';
import { fetchCustomers } from '../api/financeCustomers';
import { ApiResponse } from '../types/inventory';
import { CashReceipt, Customer, CustomerCreditMemo, PaymentMethod } from '../types/finance';
import { useAuth } from '../context/AuthContext';
import { CAN_APPROVE_FINANCE, CAN_MANAGE_FINANCE, hasAnyRole } from '../utils/permissions';

const CashReceiptsCreditMemosPage: React.FC = () => {
  const { user } = useAuth();
  const canCreateReceipt = hasAnyRole(user?.roles, CAN_MANAGE_FINANCE);
  const canCreateMemo = hasAnyRole(user?.roles, [...CAN_MANAGE_FINANCE, 'SALES_MANAGER']);
  const canCancel = hasAnyRole(user?.roles, CAN_APPROVE_FINANCE);

  const [tab, setTab] = useState<'receipts' | 'memos'>('receipts');
  const [receipts, setReceipts] = useState<CashReceipt[]>([]);
  const [memos, setMemos] = useState<CustomerCreditMemo[]>([]);
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [loading, setLoading] = useState(true);

  const [showReceiptModal, setShowReceiptModal] = useState(false);
  const [rcptForm, setRcptForm] = useState({
    customerId: '',
    invoiceNumber: '',
    receiptDate: new Date().toISOString().slice(0, 10),
    amount: '',
    currency: 'INR',
    paymentMethod: 'BANK_TRANSFER' as PaymentMethod,
    referenceNo: '',
    remarks: '',
  });

  const [showMemoModal, setShowMemoModal] = useState(false);
  const [memoForm, setMemoForm] = useState({
    customerId: '',
    invoiceNumber: '',
    memoDate: new Date().toISOString().slice(0, 10),
    amount: '',
    currency: 'INR',
    reason: '',
  });

  const loadAll = async () => {
    setLoading(true);
    try {
      const [rRes, mRes, custList] = await Promise.all([
        financeApi.get<ApiResponse<CashReceipt[]>>('/finance/ar/receipts'),
        financeApi.get<ApiResponse<CustomerCreditMemo[]>>('/finance/ar/credit-memos'),
        fetchCustomers(),
      ]);
      setReceipts(rRes.data.data || []);
      setMemos(mRes.data.data || []);
      setCustomers(custList || []);
    } catch {
      toast.error('Failed to fetch cash receipts & credit memos.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { loadAll(); }, []);

  const handleCreateReceipt = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!rcptForm.customerId || !rcptForm.amount) { toast.error('Customer & amount are required.'); return; }
    try {
      await toast.promise(
        financeApi.post('/finance/ar/receipts', {
          customerId: Number(rcptForm.customerId),
          invoiceNumber: rcptForm.invoiceNumber || undefined,
          receiptDate: rcptForm.receiptDate,
          amount: Number(rcptForm.amount),
          currency: rcptForm.currency,
          paymentMethod: rcptForm.paymentMethod,
          referenceNo: rcptForm.referenceNo || undefined,
          remarks: rcptForm.remarks || undefined,
        }),
        { loading: 'Recording cash receipt...', success: 'Cash receipt recorded', error: (err) => err.response?.data?.message || 'Failed' }
      );
      setShowReceiptModal(false);
      setRcptForm({ customerId: '', invoiceNumber: '', receiptDate: new Date().toISOString().slice(0, 10), amount: '', currency: 'INR', paymentMethod: 'BANK_TRANSFER', referenceNo: '', remarks: '' });
      loadAll();
    } catch {}
  };

  const handleCreateMemo = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!memoForm.customerId || !memoForm.amount) { toast.error('Customer & amount are required.'); return; }
    try {
      await toast.promise(
        financeApi.post('/finance/ar/credit-memos', {
          customerId: Number(memoForm.customerId),
          invoiceNumber: memoForm.invoiceNumber || undefined,
          memoDate: memoForm.memoDate,
          amount: Number(memoForm.amount),
          currency: memoForm.currency,
          reason: memoForm.reason || undefined,
        }),
        { loading: 'Issuing credit memo...', success: 'Credit memo issued & posted', error: (err) => err.response?.data?.message || 'Failed' }
      );
      setShowMemoModal(false);
      setMemoForm({ customerId: '', invoiceNumber: '', memoDate: new Date().toISOString().slice(0, 10), amount: '', currency: 'INR', reason: '' });
      loadAll();
    } catch {}
  };

  const handleCancelReceipt = async (id: number) => {
    if (!window.confirm('Cancel this cash receipt and reverse its journal?')) return;
    try {
      await toast.promise(financeApi.post(`/finance/ar/receipts/${id}/cancel`),
        { loading: 'Cancelling...', success: 'Cash receipt cancelled', error: (err) => err.response?.data?.message || 'Failed' });
      loadAll();
    } catch {}
  };

  const handleCancelMemo = async (id: number) => {
    if (!window.confirm('Cancel this credit memo and reverse its journal?')) return;
    try {
      await toast.promise(financeApi.post(`/finance/ar/credit-memos/${id}/cancel`),
        { loading: 'Cancelling...', success: 'Credit memo cancelled', error: (err) => err.response?.data?.message || 'Failed' });
      loadAll();
    } catch {}
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-emerald-600 rounded-2xl text-white"><BadgeDollarSign size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Cash Receipts & Credit Memos</h1>
            <p className="text-slate-500 text-sm font-medium">
              Incoming customer payments (Dr Bank / Cr AR) and customer credit memos from returns or price adjustments.
            </p>
          </div>
        </div>
        <div className="flex gap-2">
          {canCreateReceipt && (
            <button onClick={() => setShowReceiptModal(true)}
              className="flex items-center gap-1.5 px-4 py-2.5 bg-emerald-600 text-white text-xs font-black rounded-xl hover:bg-emerald-700">
              <PlusCircle size={15} /> Record Cash Receipt
            </button>
          )}
          {canCreateMemo && (
            <button onClick={() => setShowMemoModal(true)}
              className="flex items-center gap-1.5 px-4 py-2.5 bg-amber-600 text-white text-xs font-black rounded-xl hover:bg-amber-700">
              <FileMinus2 size={15} /> Issue Credit Memo
            </button>
          )}
        </div>
      </div>

      <div className="flex gap-2">
        <button onClick={() => setTab('receipts')}
          className={`px-4 py-2 rounded-xl text-xs font-black transition ${tab === 'receipts' ? 'bg-slate-900 text-white' : 'bg-white text-slate-500 border border-slate-200'}`}>
          Cash Receipts ({receipts.length})
        </button>
        <button onClick={() => setTab('memos')}
          className={`px-4 py-2 rounded-xl text-xs font-black transition ${tab === 'memos' ? 'bg-slate-900 text-white' : 'bg-white text-slate-500 border border-slate-200'}`}>
          Customer Credit Memos ({memos.length})
        </button>
      </div>

      {loading ? (
        <div className="bg-white rounded-3xl p-16 text-center"><Loader2 className="animate-spin text-emerald-500 mx-auto" size={28} /></div>
      ) : tab === 'receipts' ? (
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {receipts.length === 0 ? (
            <div className="p-16 text-center text-slate-400 text-xs font-bold uppercase">No cash receipts recorded yet</div>
          ) : (
            <div className="divide-y divide-slate-50">
              {receipts.map(r => (
                <div key={r.id} className="p-4 px-5 flex flex-wrap items-center justify-between gap-3 text-xs">
                  <div>
                    <div className="font-black text-slate-900 text-sm">
                      {r.receiptNumber} · {r.customerName}
                      <span className={`ml-2 text-[10px] px-2 py-0.5 rounded-full font-black ${
                        r.status === 'POSTED' ? 'bg-emerald-50 text-emerald-700' : 'bg-red-50 text-red-700'
                      }`}>{r.status}</span>
                    </div>
                    <div className="text-slate-500 font-semibold mt-0.5">
                      {r.receiptDate} · {r.paymentMethod}{r.referenceNo ? ` · Ref: ${r.referenceNo}` : ''}
                      {r.invoiceNumber ? ` · Applied to: ${r.invoiceNumber}` : ''}
                      {r.journalEntryRef ? ` · JE: ${r.journalEntryRef}` : ''}
                    </div>
                  </div>
                  <div className="flex items-center gap-4">
                    <div className="text-right">
                      <div className="font-black text-slate-900 text-sm">{r.currency} {Number(r.amount).toFixed(2)}</div>
                      <div className="text-[11px] font-bold text-blue-600">Unallocated: {Number(r.unallocatedAmount).toFixed(2)}</div>
                    </div>
                    {canCancel && r.status === 'POSTED' && r.unallocatedAmount === r.amount && (
                      <button onClick={() => handleCancelReceipt(r.id)} className="text-red-500 hover:text-red-700"><XCircle size={16} /></button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      ) : (
        <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {memos.length === 0 ? (
            <div className="p-16 text-center text-slate-400 text-xs font-bold uppercase">No customer credit memos yet</div>
          ) : (
            <div className="divide-y divide-slate-50">
              {memos.map(m => (
                <div key={m.id} className="p-4 px-5 flex flex-wrap items-center justify-between gap-3 text-xs">
                  <div>
                    <div className="font-black text-slate-900 text-sm">
                      {m.creditMemoNumber} · {m.customerName}
                      <span className={`ml-2 text-[10px] px-2 py-0.5 rounded-full font-black ${
                        m.status === 'APPLIED' ? 'bg-emerald-50 text-emerald-700' : m.status === 'CANCELLED' ? 'bg-red-50 text-red-700' : 'bg-amber-50 text-amber-700'
                      }`}>{m.status}</span>
                    </div>
                    <div className="text-slate-500 font-semibold mt-0.5">
                      {m.memoDate}{m.rmaNumber ? ` · RMA: ${m.rmaNumber}` : ''}{m.invoiceNumber ? ` · Inv: ${m.invoiceNumber}` : ''}
                      {m.reason ? ` · ${m.reason}` : ''}
                    </div>
                  </div>
                  <div className="flex items-center gap-4">
                    <div className="text-right">
                      <div className="font-black text-slate-900 text-sm">{m.currency} {Number(m.amount).toFixed(2)}</div>
                      <div className="text-[11px] font-bold text-amber-600">Remaining: {Number(m.remainingAmount).toFixed(2)}</div>
                    </div>
                    {canCancel && m.status === 'POSTED' && m.remainingAmount === m.amount && (
                      <button onClick={() => handleCancelMemo(m.id)} className="text-red-500 hover:text-red-700"><XCircle size={16} /></button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Record Cash Receipt Modal */}
      {showReceiptModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleCreateReceipt} className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-lg font-black text-slate-900">Record Cash Receipt</h3>
              <button type="button" onClick={() => setShowReceiptModal(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Customer *</label>
              <select required value={rcptForm.customerId} onChange={e => setRcptForm({ ...rcptForm, customerId: e.target.value })}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                <option value="">Select customer...</option>
                {customers.map(c => <option key={c.id} value={c.id}>{c.customerName}</option>)}
              </select>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Amount *</label>
                <input required type="number" min={0.01} step="0.01" value={rcptForm.amount}
                  onChange={e => setRcptForm({ ...rcptForm, amount: e.target.value })}
                  placeholder="e.g. 50000" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Currency</label>
                <select value={rcptForm.currency} onChange={e => setRcptForm({ ...rcptForm, currency: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="INR">INR</option><option value="USD">USD</option><option value="EUR">EUR</option>
                </select>
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Invoice # (optional)</label>
                <input value={rcptForm.invoiceNumber} onChange={e => setRcptForm({ ...rcptForm, invoiceNumber: e.target.value })}
                  placeholder="Auto-clears if matched" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Method</label>
                <select value={rcptForm.paymentMethod} onChange={e => setRcptForm({ ...rcptForm, paymentMethod: e.target.value as PaymentMethod })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs">
                  <option value="BANK_TRANSFER">BANK TRANSFER</option>
                  <option value="CHEQUE">CHEQUE</option>
                  <option value="ONLINE">ONLINE</option>
                  <option value="CASH">CASH</option>
                </select>
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Receipt Date</label>
                <input type="date" value={rcptForm.receiptDate} onChange={e => setRcptForm({ ...rcptForm, receiptDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Bank / UTR Ref</label>
                <input value={rcptForm.referenceNo} onChange={e => setRcptForm({ ...rcptForm, referenceNo: e.target.value })}
                  placeholder="UTR / Cheque #" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setShowReceiptModal(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-emerald-600 text-white text-xs font-black rounded-xl">Post Receipt</button>
            </div>
          </form>
        </div>
      )}

      {/* Issue Credit Memo Modal */}
      {showMemoModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleCreateMemo} className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-lg font-black text-slate-900">Issue Customer Credit Memo</h3>
              <button type="button" onClick={() => setShowMemoModal(false)} className="text-slate-400"><X size={18} /></button>
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Customer *</label>
              <select required value={memoForm.customerId} onChange={e => setMemoForm({ ...memoForm, customerId: e.target.value })}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                <option value="">Select customer...</option>
                {customers.map(c => <option key={c.id} value={c.id}>{c.customerName}</option>)}
              </select>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Credit Amount *</label>
                <input required type="number" min={0.01} step="0.01" value={memoForm.amount}
                  onChange={e => setMemoForm({ ...memoForm, amount: e.target.value })}
                  placeholder="e.g. 5000" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Currency</label>
                <select value={memoForm.currency} onChange={e => setMemoForm({ ...memoForm, currency: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="INR">INR</option><option value="USD">USD</option><option value="EUR">EUR</option>
                </select>
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Invoice # (optional)</label>
                <input value={memoForm.invoiceNumber} onChange={e => setMemoForm({ ...memoForm, invoiceNumber: e.target.value })}
                  placeholder="Auto-applies if matched" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Memo Date</label>
                <input type="date" value={memoForm.memoDate} onChange={e => setMemoForm({ ...memoForm, memoDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
            </div>
            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Reason</label>
              <input value={memoForm.reason} onChange={e => setMemoForm({ ...memoForm, reason: e.target.value })}
                placeholder="Return allowance / pricing adjustment" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setShowMemoModal(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-amber-600 text-white text-xs font-black rounded-xl">Issue Credit Memo</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default CashReceiptsCreditMemosPage;
