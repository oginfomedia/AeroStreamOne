import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  CheckCircle2, DollarSign, FileText, Loader2, Plus, PlusCircle,
  Printer, Trash2, X, XCircle
} from 'lucide-react';
import financeApi from '../api/financeAxios';
import { fetchCustomers } from '../api/financeCustomers';
import { ApiResponse } from '../types/inventory';
import { Customer, CustomerInvoice, PaymentMethod } from '../types/finance';
import { useAuth } from '../context/AuthContext';
import { CAN_APPROVE_FINANCE, CAN_MANAGE_FINANCE, hasAnyRole } from '../utils/permissions';

interface LineDraft {
  description: string;
  partNumber: string;
  quantity: string;
  unitPrice: string;
  taxPercent: string;
}

const emptyLine = (): LineDraft => ({
  description: '', partNumber: '', quantity: '', unitPrice: '', taxPercent: '',
});

const statusStyle: Record<string, string> = {
  POSTED: 'bg-blue-50 text-blue-700 border-blue-200',
  PARTIAL: 'bg-amber-50 text-amber-700 border-amber-200',
  PAID: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  CANCELLED: 'bg-red-50 text-red-700 border-red-200',
};

const CustomerInvoicesPage: React.FC = () => {
  const { user } = useAuth();
  const canCreate = hasAnyRole(user?.roles, [...CAN_MANAGE_FINANCE, 'SALES_MANAGER']);
  const canCancel = hasAnyRole(user?.roles, CAN_APPROVE_FINANCE);
  const canReceiveCash = hasAnyRole(user?.roles, CAN_MANAGE_FINANCE);

  const [invoices, setInvoices] = useState<CustomerInvoice[]>([]);
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<CustomerInvoice | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  const [form, setForm] = useState({
    customerId: '',
    salesOrderNumber: '',
    contractNumber: '',
    invoiceDate: new Date().toISOString().slice(0, 10),
    dueDate: new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10),
    currency: 'INR',
    remarks: '',
  });
  const [lines, setLines] = useState<LineDraft[]>([emptyLine()]);

  // Quick Cash Receipt Modal
  const [payTarget, setPayTarget] = useState<CustomerInvoice | null>(null);
  const [payForm, setPayForm] = useState({
    amount: '',
    paymentMethod: 'BANK_TRANSFER' as PaymentMethod,
    referenceNo: '',
    remarks: '',
  });

  const loadData = async () => {
    setLoading(true);
    try {
      const [invRes, custList] = await Promise.all([
        financeApi.get<ApiResponse<CustomerInvoice[]>>('/finance/ar/invoices/documents'),
        fetchCustomers(),
      ]);
      setInvoices(invRes.data.data || []);
      setCustomers(custList || []);
    } catch {
      toast.error('Failed to load customer invoices.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { loadData(); }, []);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.customerId) { toast.error('Select a customer.'); return; }
    if (lines.some(l => !l.description.trim() || !l.quantity || !l.unitPrice)) {
      toast.error('Every line needs description, quantity and unit price.');
      return;
    }
    try {
      await toast.promise(
        financeApi.post('/finance/ar/invoices/documents', {
          customerId: Number(form.customerId),
          salesOrderNumber: form.salesOrderNumber || undefined,
          contractNumber: form.contractNumber || undefined,
          invoiceDate: form.invoiceDate,
          dueDate: form.dueDate,
          currency: form.currency,
          remarks: form.remarks || undefined,
          lines: lines.map(l => ({
            description: l.description,
            partNumber: l.partNumber || undefined,
            quantity: Number(l.quantity),
            unitPrice: Number(l.unitPrice),
            taxPercent: l.taxPercent !== '' ? Number(l.taxPercent) : 0,
          })),
        }),
        { loading: 'Posting customer invoice...', success: 'Customer invoice created & posted to AR', error: (err) => err.response?.data?.message || 'Failed to create invoice' }
      );
      setShowCreate(false);
      setLines([emptyLine()]);
      loadData();
    } catch {}
  };

  const handleCancel = async (inv: CustomerInvoice) => {
    if (!window.confirm(`Cancel customer invoice ${inv.invoiceNumber} and reverse its AR journal?`)) return;
    try {
      await toast.promise(
        financeApi.post(`/finance/ar/invoices/documents/${inv.id}/cancel`),
        { loading: 'Reversing invoice...', success: 'Invoice cancelled', error: (err) => err.response?.data?.message || 'Cannot cancel invoice' }
      );
      loadData();
    } catch {}
  };

  const handleQuickReceipt = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!payTarget || !payForm.amount) return;
    try {
      await toast.promise(
        financeApi.post('/finance/ar/receipts', {
          customerId: payTarget.customerId,
          invoiceNumber: payTarget.invoiceNumber,
          receiptDate: new Date().toISOString().slice(0, 10),
          amount: Number(payForm.amount),
          currency: payTarget.currency,
          paymentMethod: payForm.paymentMethod,
          referenceNo: payForm.referenceNo || undefined,
          remarks: payForm.remarks || undefined,
        }),
        { loading: 'Recording cash receipt & clearing AR...', success: 'Cash receipt posted & invoice cleared', error: (err) => err.response?.data?.message || 'Failed to post cash receipt' }
      );
      setPayTarget(null);
      loadData();
    } catch {}
  };

  const activeInvoices = invoices.filter(i => i.status !== 'CANCELLED');
  const totalBilled = activeInvoices.reduce((s, i) => s + Number(i.totalAmount || 0), 0);
  const totalCollected = activeInvoices.reduce((s, i) => s + Number(i.paidAmount || 0), 0);
  const totalOpen = activeInvoices.reduce((s, i) => s + Number(i.openBalance || 0), 0);
  const overdueCount = activeInvoices.filter(i => i.openBalance > 0 && i.dueDate < new Date().toISOString().slice(0, 10)).length;

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-indigo-600 rounded-2xl text-white"><FileText size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Customer Invoices (AR)</h1>
            <p className="text-slate-500 text-sm font-medium">
              Issue AR invoices, track open receivables, record cash receipts & auto-bill dispatches.
            </p>
          </div>
        </div>
        {canCreate && (
          <button onClick={() => setShowCreate(true)}
            className="flex items-center gap-2 px-4 py-2.5 bg-indigo-600 text-white text-sm font-black rounded-xl hover:bg-indigo-700 transition shadow-lg shadow-indigo-200">
            <PlusCircle size={16} /> New Customer Invoice
          </button>
        )}
      </div>

      {/* KPIs */}
      <div className="grid grid-cols-1 sm:grid-cols-4 gap-4">
        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="text-[10px] font-black uppercase text-slate-400">Total Billed</div>
          <div className="text-2xl font-black text-slate-900 mt-1">{totalBilled.toLocaleString(undefined, { minimumFractionDigits: 2 })}</div>
          <div className="text-[11px] font-bold text-slate-400">{activeInvoices.length} active invoices</div>
        </div>
        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="text-[10px] font-black uppercase text-emerald-600">Collected / Cleared</div>
          <div className="text-2xl font-black text-emerald-700 mt-1">{totalCollected.toLocaleString(undefined, { minimumFractionDigits: 2 })}</div>
        </div>
        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="text-[10px] font-black uppercase text-blue-600">Open Receivables (AR)</div>
          <div className="text-2xl font-black text-blue-700 mt-1">{totalOpen.toLocaleString(undefined, { minimumFractionDigits: 2 })}</div>
        </div>
        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="text-[10px] font-black uppercase text-red-500">Overdue Invoices</div>
          <div className="text-2xl font-black text-red-600 mt-1">{overdueCount}</div>
        </div>
      </div>

      {/* Table */}
      <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
        <div className="p-5 border-b border-slate-100">
          <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">AR Invoice Register</h2>
        </div>
        {loading ? (
          <div className="p-16 text-center"><Loader2 className="animate-spin text-indigo-500 mx-auto" size={28} /></div>
        ) : invoices.length === 0 ? (
          <div className="p-16 text-center text-slate-400 text-xs font-bold uppercase">No customer invoices yet</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 text-[10px] font-black uppercase text-slate-400 border-b border-slate-100">
                <tr>
                  <th className="px-4 py-3">Invoice #</th>
                  <th className="px-4 py-3">Customer</th>
                  <th className="px-4 py-3">Refs (SO / Dispatch / Contract)</th>
                  <th className="px-4 py-3">Dates</th>
                  <th className="px-4 py-3 text-right">Total</th>
                  <th className="px-4 py-3 text-right">Paid</th>
                  <th className="px-4 py-3 text-right">Open Balance</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-50">
                {invoices.map(inv => (
                  <tr key={inv.id} className="hover:bg-slate-50/70">
                    <td className="px-4 py-3.5 font-black text-slate-900">
                      <button onClick={() => setSelected(inv)} className="hover:text-indigo-600 underline decoration-slate-300">
                        {inv.invoiceNumber}
                      </button>
                      {inv.journalEntryRef && <div className="text-[10px] font-mono text-slate-400">{inv.journalEntryRef}</div>}
                    </td>
                    <td className="px-4 py-3.5 font-bold text-slate-700">{inv.customerName}</td>
                    <td className="px-4 py-3.5 text-[11px] text-slate-500">
                      {inv.salesOrderNumber || inv.dispatchNumber || inv.contractNumber ? (
                        <>
                          {inv.salesOrderNumber && <span className="mr-2">SO: {inv.salesOrderNumber}</span>}
                          {inv.dispatchNumber && <span className="mr-2">DISP: {inv.dispatchNumber}</span>}
                          {inv.contractNumber && <span>CTR: {inv.contractNumber}</span>}
                        </>
                      ) : '—'}
                    </td>
                    <td className="px-4 py-3.5 text-[11px] text-slate-500">
                      <div>Inv: {inv.invoiceDate}</div>
                      <div>Due: {inv.dueDate}</div>
                    </td>
                    <td className="px-4 py-3.5 text-right font-bold text-slate-800">{inv.currency} {Number(inv.totalAmount).toFixed(2)}</td>
                    <td className="px-4 py-3.5 text-right font-bold text-emerald-600">{Number(inv.paidAmount).toFixed(2)}</td>
                    <td className="px-4 py-3.5 text-right font-black text-blue-700">{Number(inv.openBalance).toFixed(2)}</td>
                    <td className="px-4 py-3.5">
                      <span className={`text-[10px] font-black px-2.5 py-0.5 rounded-full border ${statusStyle[inv.status] || 'bg-slate-100 text-slate-600'}`}>
                        {inv.status}
                      </span>
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="flex items-center justify-end gap-1.5">
                        {canReceiveCash && inv.openBalance > 0 && inv.status !== 'CANCELLED' && (
                          <button onClick={() => {
                            setPayTarget(inv);
                            setPayForm({ amount: String(inv.openBalance), paymentMethod: 'BANK_TRANSFER', referenceNo: '', remarks: '' });
                          }}
                            className="px-2.5 py-1 bg-emerald-600 text-white text-[10px] font-black rounded-lg hover:bg-emerald-700">
                            Receive Cash
                          </button>
                        )}
                        {canCancel && inv.status === 'POSTED' && inv.paidAmount === 0 && (
                          <button onClick={() => handleCancel(inv)} className="text-red-500 hover:text-red-700" title="Cancel & Reverse">
                            <XCircle size={15} />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Create Customer Invoice Modal */}
      {showCreate && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4 overflow-y-auto">
          <form onSubmit={handleCreate} className="bg-white rounded-3xl shadow-2xl w-full max-w-2xl p-6 space-y-4 my-8">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">Create Customer Invoice</h2>
              <button type="button" onClick={() => setShowCreate(false)} className="text-slate-400 hover:text-slate-600"><X size={18} /></button>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
              <div className="sm:col-span-2">
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Customer *</label>
                <select required value={form.customerId} onChange={e => setForm({ ...form, customerId: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="">Select customer...</option>
                  {customers.map(c => <option key={c.id} value={c.id}>{c.customerName} ({c.customerCode})</option>)}
                </select>
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Currency</label>
                <select value={form.currency} onChange={e => setForm({ ...form, currency: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="INR">INR</option>
                  <option value="USD">USD</option>
                  <option value="EUR">EUR</option>
                </select>
              </div>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Sales Order #</label>
                <input value={form.salesOrderNumber} onChange={e => setForm({ ...form, salesOrderNumber: e.target.value })}
                  placeholder="SO-2026-..." className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Contract #</label>
                <input value={form.contractNumber} onChange={e => setForm({ ...form, contractNumber: e.target.value })}
                  placeholder="CTR-2026-..." className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Invoice Date</label>
                <input type="date" value={form.invoiceDate} onChange={e => setForm({ ...form, invoiceDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Due Date</label>
                <input type="date" value={form.dueDate} onChange={e => setForm({ ...form, dueDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <label className="text-xs font-black text-slate-500 uppercase">Line Items *</label>
                <button type="button" onClick={() => setLines([...lines, emptyLine()])}
                  className="text-xs font-black text-indigo-600 flex items-center gap-1 hover:underline">
                  <Plus size={13} /> Add Line
                </button>
              </div>
              {lines.map((l, idx) => (
                <div key={idx} className="grid grid-cols-12 gap-2 items-center">
                  <input required value={l.description}
                    onChange={e => { const copy = [...lines]; copy[idx].description = e.target.value; setLines(copy); }}
                    placeholder="Item / Milestone description"
                    className="col-span-5 px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                  <input value={l.partNumber}
                    onChange={e => { const copy = [...lines]; copy[idx].partNumber = e.target.value; setLines(copy); }}
                    placeholder="Part #"
                    className="col-span-2 px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                  <input required type="number" min={1} value={l.quantity}
                    onChange={e => { const copy = [...lines]; copy[idx].quantity = e.target.value; setLines(copy); }}
                    placeholder="Qty"
                    className="col-span-2 px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                  <input required type="number" min={0} step="0.01" value={l.unitPrice}
                    onChange={e => { const copy = [...lines]; copy[idx].unitPrice = e.target.value; setLines(copy); }}
                    placeholder="Unit Price"
                    className="col-span-2 px-2.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
                  <button type="button" onClick={() => lines.length > 1 && setLines(lines.filter((_, i) => i !== idx))}
                    className="col-span-1 text-red-400 hover:text-red-600 flex justify-center">
                    <Trash2 size={14} />
                  </button>
                </div>
              ))}
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setShowCreate(false)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-indigo-600 text-white text-xs font-black rounded-xl hover:bg-indigo-700">
                Post Invoice to AR
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Quick Receive Cash Modal */}
      {payTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleQuickReceipt} className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-lg font-black text-slate-900">Record Cash Receipt</h3>
                <p className="text-xs font-semibold text-slate-500">
                  {payTarget.invoiceNumber} · Open: {payTarget.currency} {Number(payTarget.openBalance).toFixed(2)}
                </p>
              </div>
              <button type="button" onClick={() => setPayTarget(null)} className="text-slate-400"><X size={18} /></button>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Amount *</label>
                <input required type="number" min={0.01} step="0.01" max={payTarget.openBalance}
                  value={payForm.amount} onChange={e => setPayForm({ ...payForm, amount: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Method</label>
                <select value={payForm.paymentMethod}
                  onChange={e => setPayForm({ ...payForm, paymentMethod: e.target.value as PaymentMethod })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="BANK_TRANSFER">BANK TRANSFER</option>
                  <option value="CHEQUE">CHEQUE</option>
                  <option value="ONLINE">ONLINE / WIRE</option>
                  <option value="CASH">CASH</option>
                </select>
              </div>
            </div>

            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Bank / UTR Reference</label>
              <input value={payForm.referenceNo} onChange={e => setPayForm({ ...payForm, referenceNo: e.target.value })}
                placeholder="e.g. UTR99182736" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>

            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setPayTarget(null)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-emerald-600 text-white text-xs font-black rounded-xl hover:bg-emerald-700 flex items-center gap-1.5">
                <DollarSign size={14} /> Post & Clear Invoice
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Invoice Detail / Print Drawer */}
      {selected && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <div className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between border-b border-slate-100 pb-3">
              <div>
                <div className="text-xs font-black text-indigo-600">{selected.invoiceNumber}</div>
                <h3 className="text-lg font-black text-slate-900">{selected.customerName}</h3>
              </div>
              <div className="flex items-center gap-2">
                <button onClick={() => window.print()} className="p-2 rounded-xl bg-slate-100 text-slate-600 hover:bg-slate-200">
                  <Printer size={16} />
                </button>
                <button onClick={() => setSelected(null)} className="text-slate-400 hover:text-slate-600"><X size={18} /></button>
              </div>
            </div>
            <div className="divide-y divide-slate-100 text-xs">
              {selected.lines.map(l => (
                <div key={l.id} className="py-2 flex justify-between">
                  <div>
                    <div className="font-bold text-slate-800">{l.description}</div>
                    <div className="text-slate-400">{l.quantity} × {Number(l.unitPrice).toFixed(2)}</div>
                  </div>
                  <div className="font-black text-slate-900">{selected.currency} {Number(l.lineTotal).toFixed(2)}</div>
                </div>
              ))}
            </div>
            <div className="p-3 bg-slate-50 rounded-2xl text-xs space-y-1">
              <div className="flex justify-between font-bold"><span>Total</span><span>{selected.currency} {Number(selected.totalAmount).toFixed(2)}</span></div>
              <div className="flex justify-between font-bold text-emerald-700"><span>Paid / Credited</span><span>{Number(selected.paidAmount).toFixed(2)}</span></div>
              <div className="flex justify-between font-black text-blue-700 text-sm pt-1 border-t border-slate-200">
                <span>Open Balance</span><span>{selected.currency} {Number(selected.openBalance).toFixed(2)}</span>
              </div>
            </div>
            <div className="flex justify-end">
              <button onClick={() => setSelected(null)} className="px-4 py-2 bg-slate-900 text-white text-xs font-black rounded-xl flex items-center gap-1">
                <CheckCircle2 size={14} /> Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default CustomerInvoicesPage;
