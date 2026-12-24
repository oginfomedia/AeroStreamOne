import React, { useEffect, useState } from 'react';
import financeApi from '../api/financeAxios';
import toast from 'react-hot-toast';
import { ArrowRightLeft, HandCoins, Loader2, X } from 'lucide-react';
import { ApiResponse } from '../types/inventory';
import {
  AgingBucket, LedgerView, OpenDocumentItem, OpenItemClearingSummary
} from '../types/finance';

type TabKey = 'ap' | 'ar' | 'clearing';

const ApArPage = () => {
  const [tab, setTab] = useState<TabKey>('ap');
  const [ledger, setLedger] = useState<LedgerView[]>([]);
  const [aging, setAging] = useState<AgingBucket[]>([]);
  const [asOfDate, setAsOfDate] = useState(new Date().toISOString().slice(0, 10));
  const [loading, setLoading] = useState(true);
  const [clearingSummary, setClearingSummary] = useState<OpenItemClearingSummary | null>(null);
  const [clearingSide, setClearingSide] = useState<'AR' | 'AP'>('AR');
  const [selectedInvoice, setSelectedInvoice] = useState<OpenDocumentItem | null>(null);
  const [selectedSettlementRef, setSelectedSettlementRef] = useState('');
  const [clearAmount, setClearAmount] = useState('');
  const [clearRemarks, setClearRemarks] = useState('');

  const fetchData = async (t: TabKey, date: string) => {
    setLoading(true);
    try {
      if (t === 'clearing') {
        const res = await financeApi.get<ApiResponse<OpenItemClearingSummary>>('/finance/clearing/summary');
        setClearingSummary(res.data.data);
      } else {
        const prefix = t === 'ap' ? '/finance/ap' : '/finance/ar';
        const [ledgerRes, agingRes] = await Promise.all([
          financeApi.get<ApiResponse<LedgerView[]>>(`${prefix}/ledger`),
          financeApi.get<ApiResponse<AgingBucket[]>>(`${prefix}/aging`, { params: { asOfDate: date } }),
        ]);
        setLedger(ledgerRes.data.data);
        setAging(agingRes.data.data);
      }
    } catch {
      toast.error(`Failed to fetch ${t === 'ap' ? 'Accounts Payable' : t === 'ar' ? 'Accounts Receivable' : 'Open-Item Clearing'} data.`);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchData(tab, asOfDate); }, [tab]); // eslint-disable-line react-hooks/exhaustive-deps

  const openClearModal = (inv: OpenDocumentItem) => {
    setSelectedInvoice(inv);
    setSelectedSettlementRef('');
    setClearAmount(String(inv.openAmount));
    setClearRemarks('');
  };

  const handleConfirmClear = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedInvoice || !selectedSettlementRef || !clearAmount || !clearingSummary) return;
    const pool = clearingSide === 'AR' ? clearingSummary.arAvailableSettlements : clearingSummary.apAvailableSettlements;
    const settlement = pool.find(s => s.documentRef === selectedSettlementRef);
    if (!settlement) return;
    try {
      await toast.promise(
        financeApi.post('/finance/clearing', {
          ledgerType: clearingSide,
          invoiceRef: selectedInvoice.documentRef,
          settlementRef: settlement.documentRef,
          settlementType: settlement.documentType,
          amount: Number(clearAmount),
          remarks: clearRemarks || undefined,
        }),
        { loading: 'Clearing open item...', success: 'Open item cleared', error: (err) => err.response?.data?.message || 'Failed to clear' }
      );
      setSelectedInvoice(null);
      fetchData('clearing', asOfDate);
    } catch {}
  };

  const bucketColor = (label: string) =>
    label === '0-30' ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
    : label === '31-60' ? 'bg-amber-50 text-amber-700 border-amber-200'
    : label === '61-90' ? 'bg-orange-50 text-orange-700 border-orange-200'
    : 'bg-red-50 text-red-700 border-red-200';

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex items-center justify-between flex-wrap gap-3">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-blue-600 rounded-2xl text-white"><HandCoins size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Accounts Payable / Receivable</h1>
            <p className="text-slate-500 text-sm font-medium">Who owes whom — read directly off the General Ledger, grouped by counterparty.</p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <label className="text-xs font-bold text-slate-500 uppercase tracking-wider">As of</label>
          <input type="date" value={asOfDate} onChange={e => { setAsOfDate(e.target.value); fetchData(tab, e.target.value); }}
            className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
        </div>
      </div>

      <div className="flex flex-wrap gap-2">
        <button onClick={() => setTab('ap')} className={`px-4 py-2 rounded-xl text-xs font-black transition ${tab === 'ap' ? 'bg-slate-900 text-white' : 'bg-white text-slate-500 border border-slate-200'}`}>Accounts Payable</button>
        <button onClick={() => setTab('ar')} className={`px-4 py-2 rounded-xl text-xs font-black transition ${tab === 'ar' ? 'bg-slate-900 text-white' : 'bg-white text-slate-500 border border-slate-200'}`}>Accounts Receivable</button>
        <button onClick={() => setTab('clearing')} className={`flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-black transition ${tab === 'clearing' ? 'bg-indigo-600 text-white' : 'bg-white text-slate-600 border border-slate-200'}`}>
          <ArrowRightLeft size={14} /> Open-Item AR/AP Clearing
        </button>
      </div>

      {loading ? (
        <div className="bg-white rounded-3xl p-16 text-center border border-slate-100"><Loader2 className="animate-spin text-blue-500 mx-auto" size={28} /></div>
      ) : tab === 'clearing' && clearingSummary ? (
        <div className="space-y-6">
          <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
            <div className="bg-white rounded-2xl p-4 border border-slate-100">
              <div className="text-[10px] font-black text-slate-400 uppercase">AR Open Invoices</div>
              <div className="text-xl font-black text-blue-700 mt-1">{clearingSummary.totalArOpenInvoices.toFixed(2)}</div>
            </div>
            <div className="bg-white rounded-2xl p-4 border border-slate-100">
              <div className="text-[10px] font-black text-slate-400 uppercase">AR Unapplied Receipts / CM</div>
              <div className="text-xl font-black text-emerald-700 mt-1">{clearingSummary.totalArUnappliedCredits.toFixed(2)}</div>
            </div>
            <div className="bg-white rounded-2xl p-4 border border-slate-100">
              <div className="text-[10px] font-black text-slate-400 uppercase">AP Open Payables</div>
              <div className="text-xl font-black text-amber-700 mt-1">{clearingSummary.totalApOpenPayables.toFixed(2)}</div>
            </div>
            <div className="bg-white rounded-2xl p-4 border border-slate-100">
              <div className="text-[10px] font-black text-slate-400 uppercase">AP Unapplied Payments / DN</div>
              <div className="text-xl font-black text-indigo-700 mt-1">{clearingSummary.totalApUnappliedPayments.toFixed(2)}</div>
            </div>
          </div>

          <div className="flex gap-2">
            <button onClick={() => setClearingSide('AR')} className={`px-3.5 py-1.5 rounded-xl text-xs font-black ${clearingSide === 'AR' ? 'bg-blue-600 text-white' : 'bg-white text-slate-600 border border-slate-200'}`}>
              AR Clearing (Invoices ↔ Receipts / Credit Memos)
            </button>
            <button onClick={() => setClearingSide('AP')} className={`px-3.5 py-1.5 rounded-xl text-xs font-black ${clearingSide === 'AP' ? 'bg-amber-600 text-white' : 'bg-white text-slate-600 border border-slate-200'}`}>
              AP Clearing (Payables ↔ Payments / Debit Notes)
            </button>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Open Invoices / Payables */}
            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-4 px-5 border-b border-slate-100 font-black text-xs uppercase text-slate-700">
                {clearingSide === 'AR' ? 'Open Customer Invoices' : 'Open Vendor Payables'}
              </div>
              <div className="divide-y divide-slate-50 max-h-96 overflow-y-auto">
                {(clearingSide === 'AR' ? clearingSummary.arOpenInvoices : clearingSummary.apOpenInvoices).map(doc => (
                  <div key={doc.documentRef} className="p-3.5 px-5 flex items-center justify-between gap-2 text-xs">
                    <div>
                      <div className="font-black text-slate-900">{doc.documentRef} · {doc.counterpartyName}</div>
                      <div className="text-slate-400">{doc.documentDate} · Orig {doc.currency} {doc.originalAmount.toFixed(2)} · {doc.status}</div>
                    </div>
                    <div className="flex items-center gap-3">
                      <span className="font-black text-blue-700">Open: {doc.openAmount.toFixed(2)}</span>
                      {doc.openAmount > 0 && (
                        <button onClick={() => openClearModal(doc)}
                          className="px-2.5 py-1 bg-indigo-600 text-white rounded-lg text-[10px] font-black hover:bg-indigo-700">
                          Match & Clear
                        </button>
                      )}
                    </div>
                  </div>
                ))}
                {(clearingSide === 'AR' ? clearingSummary.arOpenInvoices : clearingSummary.apOpenInvoices).length === 0 && (
                  <div className="p-10 text-center text-xs font-bold text-slate-300 uppercase">No documents found</div>
                )}
              </div>
            </div>

            {/* Available Settlements */}
            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-4 px-5 border-b border-slate-100 font-black text-xs uppercase text-slate-700">
                {clearingSide === 'AR' ? 'Cash Receipts & Credit Memos' : 'Supplier Payments & Debit Notes'}
              </div>
              <div className="divide-y divide-slate-50 max-h-96 overflow-y-auto">
                {(clearingSide === 'AR' ? clearingSummary.arAvailableSettlements : clearingSummary.apAvailableSettlements).map(s => (
                  <div key={s.documentRef} className="p-3.5 px-5 flex items-center justify-between text-xs">
                    <div>
                      <div className="font-black text-slate-900">{s.documentRef} · {s.counterpartyName}</div>
                      <div className="text-slate-400">{s.documentType.replace(/_/g, ' ')} · {s.documentDate} · {s.status}</div>
                    </div>
                    <div className="text-right">
                      <div className="font-black text-emerald-700">Avail: {s.openAmount.toFixed(2)}</div>
                      <div className="text-[10px] text-slate-400">of {s.currency} {s.originalAmount.toFixed(2)}</div>
                    </div>
                  </div>
                ))}
                {(clearingSide === 'AR' ? clearingSummary.arAvailableSettlements : clearingSummary.apAvailableSettlements).length === 0 && (
                  <div className="p-10 text-center text-xs font-bold text-slate-300 uppercase">No settlement items</div>
                )}
              </div>
            </div>
          </div>

          {/* Clearing Audit Log */}
          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-4 px-5 border-b border-slate-100 font-black text-xs uppercase text-slate-700">
              Clearing Settlement Audit Log ({clearingSummary.clearingHistory.length})
            </div>
            <div className="divide-y divide-slate-50 max-h-72 overflow-y-auto">
              {clearingSummary.clearingHistory.length === 0 ? (
                <div className="p-10 text-center text-xs font-bold text-slate-300 uppercase">No clearing allocations yet</div>
              ) : clearingSummary.clearingHistory.map(c => (
                <div key={c.id} className="p-3.5 px-5 flex flex-wrap items-center justify-between gap-2 text-xs">
                  <div>
                    <span className="font-black text-indigo-700 mr-2">{c.clearingNumber}</span>
                    <span className="font-bold text-slate-800">{c.ledgerType} · {c.counterpartyName}</span>
                    <span className="text-slate-500 ml-2">{c.invoiceRef} ↔ {c.settlementRef} ({c.settlementType})</span>
                  </div>
                  <div className="font-black text-emerald-700">
                    {c.currency} {c.clearedAmount.toFixed(2)} · <span className="text-slate-400 font-normal">{c.clearedDate} by {c.clearedBy}</span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      ) : (
        <>
          <div className="grid grid-cols-4 gap-3">
            {aging.map(b => (
              <div key={b.bucketLabel} className={`rounded-2xl border p-4 ${bucketColor(b.bucketLabel)}`}>
                <div className="text-[10px] font-black uppercase tracking-widest">{b.bucketLabel} days</div>
                <div className="text-xl font-black mt-1">{b.totalAmount.toFixed(2)}</div>
                <div className="text-[11px] font-bold mt-1 opacity-70">{Object.keys(b.byCounterparty).length} counterpart{Object.keys(b.byCounterparty).length === 1 ? 'y' : 'ies'}</div>
              </div>
            ))}
          </div>

          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-5 border-b border-slate-100">
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                {tab === 'ap' ? 'Supplier' : 'Customer'} Ledger
              </h2>
            </div>
            {ledger.length === 0 ? (
              <div className="p-16 text-center text-slate-300">
                <HandCoins size={48} className="mx-auto mb-3 opacity-30" />
                <p className="font-bold uppercase tracking-widest text-xs">No open balances</p>
              </div>
            ) : (
              <div className="divide-y divide-slate-50">
                {ledger.map(l => (
                  <div key={l.counterpartyRef} className="p-4 px-5 flex items-center justify-between text-sm">
                    <span className="font-mono font-bold text-slate-700">{l.counterpartyRef}</span>
                    <div className="flex items-center gap-4">
                      <span className="text-[11px] text-slate-400">{l.transactionCount} transaction{l.transactionCount === 1 ? '' : 's'}</span>
                      <span className="font-black text-slate-800 font-mono">{l.openBalance.toFixed(2)}</span>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </>
      )}

      {/* Match & Clear Modal */}
      {selectedInvoice && clearingSummary && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleConfirmClear} className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-lg font-black text-slate-900">Clear Open {clearingSide} Item</h3>
                <p className="text-xs font-semibold text-slate-500">
                  {selectedInvoice.documentRef} · {selectedInvoice.counterpartyName} · Open: {selectedInvoice.openAmount.toFixed(2)}
                </p>
              </div>
              <button type="button" onClick={() => setSelectedInvoice(null)} className="text-slate-400"><X size={18} /></button>
            </div>

            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Select Settlement Document *</label>
              <select required value={selectedSettlementRef}
                onChange={e => {
                  const ref = e.target.value;
                  setSelectedSettlementRef(ref);
                  const pool = clearingSide === 'AR' ? clearingSummary.arAvailableSettlements : clearingSummary.apAvailableSettlements;
                  const match = pool.find(x => x.documentRef === ref);
                  if (match) {
                    setClearAmount(String(Math.min(selectedInvoice.openAmount, match.openAmount)));
                  }
                }}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs">
                <option value="">Pick receipt / credit memo / payment...</option>
                {(clearingSide === 'AR' ? clearingSummary.arAvailableSettlements : clearingSummary.apAvailableSettlements)
                  .filter(s => s.counterpartyRef === selectedInvoice.counterpartyRef && s.openAmount > 0)
                  .map(s => (
                    <option key={s.documentRef} value={s.documentRef}>
                      {s.documentRef} ({s.documentType}) — Available: {s.openAmount.toFixed(2)}
                    </option>
                  ))}
              </select>
            </div>

            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Clear Amount *</label>
              <input required type="number" min={0.01} step="0.01" value={clearAmount}
                onChange={e => setClearAmount(e.target.value)}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>

            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Remarks</label>
              <input value={clearRemarks} onChange={e => setClearRemarks(e.target.value)}
                placeholder="Settlement / remittance note"
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setSelectedInvoice(null)} className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit" className="px-5 py-2.5 bg-indigo-600 text-white text-xs font-black rounded-xl hover:bg-indigo-700">
                Confirm Clearing
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default ApArPage;
