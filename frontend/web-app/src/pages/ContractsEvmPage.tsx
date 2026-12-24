import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  Briefcase, CheckCircle2, DollarSign, Loader2, PlusCircle,
  Receipt, TrendingUp, X
} from 'lucide-react';
import salesApi from '../api/salesAxios';
import { ApiResponse } from '../types/inventory';
import { Customer, ProgramContract } from '../types/sales';
import { useAuth } from '../context/AuthContext';
import { hasAnyRole } from '../utils/permissions';

const MANAGE_CONTRACT_ROLES = ['SALES_MANAGER', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'];
const BILL_ROLES = ['SALES_MANAGER', 'ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'];
// Direct cost posting is a finance action — matches the backend /actual-cost rule (no SALES_MANAGER).
const COST_ROLES = ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'];
const CLIN_UPDATE_ROLES = ['SALES_EXECUTIVE', 'SALES_MANAGER', 'PRODUCTION_ENGINEER', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'];

const fmtMoney = (n?: number | null, curr = 'USD') =>
  `${curr === 'EUR' ? '€' : curr === 'INR' ? '₹' : '$'}${Number(n ?? 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

const ContractsEvmPage: React.FC = () => {
  const { user } = useAuth();
  const canCreate = hasAnyRole(user?.roles, MANAGE_CONTRACT_ROLES);
  const canBill = hasAnyRole(user?.roles, BILL_ROLES);
  const canRecordCost = hasAnyRole(user?.roles, COST_ROLES);
  const canUpdateClin = hasAnyRole(user?.roles, CLIN_UPDATE_ROLES);

  const [contracts, setContracts] = useState<ProgramContract[]>([]);
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [selected, setSelected] = useState<ProgramContract | null>(null);
  const [loading, setLoading] = useState(true);
  const [activeTab, setActiveTab] = useState<'evm' | 'clins' | 'milestones'>('evm');

  const [showNewModal, setShowNewModal] = useState(false);
  const [contractForm, setContractForm] = useState({
    programCode: '',
    title: '',
    customerId: '',
    contractType: 'FIXED_PRICE',
    currency: 'USD',
    totalContractValue: '',
    budgetAtCompletion: '',
    startDate: new Date().toISOString().slice(0, 10),
    endDate: new Date(Date.now() + 180 * 86400000).toISOString().slice(0, 10),
    notes: '',
  });

  const [clinForm, setClinForm] = useState({
    clinNumber: '',
    description: '',
    partNumber: '',
    clinType: 'FFP',
    quantity: '',
    unitPrice: '',
    plannedDueDate: '',
  });

  const [msForm, setMsForm] = useState({
    milestoneCode: '',
    description: '',
    billingPercent: '',
    amount: '',
    dueDate: '',
  });

  const [directCostInput, setDirectCostInput] = useState('');

  const loadAll = async (keepSelectedId?: number) => {
    setLoading(true);
    try {
      // Customers are only needed by the Create Contract form; finance / production roles
      // cannot read the customer master, so don't fetch it for them (a 403 broke the whole page).
      const [cRes, custRes] = await Promise.all([
        salesApi.get<ApiResponse<ProgramContract[]>>('/sales/contracts'),
        canCreate ? salesApi.get<ApiResponse<Customer[]>>('/sales/customers') : Promise.resolve(null),
      ]);
      const list = cRes.data.data || [];
      setContracts(list);
      setCustomers(custRes?.data.data || []);
      const targetId = keepSelectedId ?? selected?.id;
      if (targetId) {
        const refreshed = list.find(x => x.id === targetId);
        if (refreshed) setSelected(refreshed);
      } else if (list.length > 0) {
        setSelected(list[0]);
      }
    } catch {
      toast.error('Failed to load contracts & EVM data.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { loadAll(); }, []);

  const handleCreateContract = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!contractForm.customerId || !contractForm.programCode.trim() || !contractForm.title.trim()) {
      toast.error('Program code, title and customer are required.');
      return;
    }
    try {
      const res = await toast.promise(
        salesApi.post<ApiResponse<ProgramContract>>('/sales/contracts', {
          programCode: contractForm.programCode,
          title: contractForm.title,
          customerId: Number(contractForm.customerId),
          contractType: contractForm.contractType,
          currency: contractForm.currency,
          totalContractValue: contractForm.totalContractValue !== '' ? Number(contractForm.totalContractValue) : 0,
          budgetAtCompletion: contractForm.budgetAtCompletion !== '' ? Number(contractForm.budgetAtCompletion) : undefined,
          startDate: contractForm.startDate,
          endDate: contractForm.endDate,
          notes: contractForm.notes || undefined,
        }),
        {
          loading: 'Creating program contract...',
          success: 'Contract created',
          error: (err) => err.response?.data?.message || 'Failed to create contract',
        }
      );
      setShowNewModal(false);
      setContractForm({
        programCode: '', title: '', customerId: '', contractType: 'FIXED_PRICE', currency: 'USD',
        totalContractValue: '', budgetAtCompletion: '',
        startDate: new Date().toISOString().slice(0, 10),
        endDate: new Date(Date.now() + 180 * 86400000).toISOString().slice(0, 10),
        notes: '',
      });
      loadAll(res.data.data.id);
    } catch {}
  };

  const handleAddClin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    try {
      const res = await toast.promise(
        salesApi.post<ApiResponse<ProgramContract>>(`/sales/contracts/${selected.id}/clins`, {
          clinNumber: clinForm.clinNumber,
          description: clinForm.description,
          partNumber: clinForm.partNumber || undefined,
          clinType: clinForm.clinType,
          quantity: clinForm.quantity !== '' ? Number(clinForm.quantity) : 1,
          unitPrice: clinForm.unitPrice !== '' ? Number(clinForm.unitPrice) : 0,
          plannedDueDate: clinForm.plannedDueDate || undefined,
        }),
        { loading: 'Adding CLIN...', success: 'CLIN added', error: (err) => err.response?.data?.message || 'Failed to add CLIN' }
      );
      setClinForm({ clinNumber: '', description: '', partNumber: '', clinType: 'FFP', quantity: '', unitPrice: '', plannedDueDate: '' });
      setSelected(res.data.data);
      loadAll(selected.id);
    } catch {}
  };

  const handleUpdateClinPct = async (clinId: number, pct: number) => {
    if (!selected) return;
    try {
      const res = await salesApi.patch<ApiResponse<ProgramContract>>(
        `/sales/contracts/${selected.id}/clins/${clinId}/progress`,
        { percentComplete: pct }
      );
      toast.success(`CLIN progress updated to ${pct}%`);
      setSelected(res.data.data);
      setContracts(prev => prev.map(c => (c.id === selected.id ? res.data.data : c)));
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'Failed to update CLIN %');
    }
  };

  const handleAddMilestone = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    try {
      const res = await toast.promise(
        salesApi.post<ApiResponse<ProgramContract>>(`/sales/contracts/${selected.id}/milestones`, {
          milestoneCode: msForm.milestoneCode,
          description: msForm.description,
          billingPercent: msForm.billingPercent !== '' ? Number(msForm.billingPercent) : 0,
          amount: msForm.amount !== '' ? Number(msForm.amount) : undefined,
          dueDate: msForm.dueDate || undefined,
        }),
        { loading: 'Adding billing milestone...', success: 'Milestone added', error: (err) => err.response?.data?.message || 'Failed to add milestone' }
      );
      setMsForm({ milestoneCode: '', description: '', billingPercent: '', amount: '', dueDate: '' });
      setSelected(res.data.data);
      loadAll(selected.id);
    } catch {}
  };

  const handleBillMilestone = async (milestoneId: number) => {
    if (!selected) return;
    try {
      const res = await toast.promise(
        salesApi.post<ApiResponse<ProgramContract>>(`/sales/contracts/${selected.id}/milestones/${milestoneId}/bill`, {}),
        { loading: 'Generating milestone invoice...', success: 'Milestone billed', error: (err) => err.response?.data?.message || 'Failed to bill milestone' }
      );
      setSelected(res.data.data);
      loadAll(selected.id);
    } catch {}
  };

  const handleRecordDirectCost = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected || directCostInput === '') return;
    try {
      const res = await toast.promise(
        salesApi.post<ApiResponse<ProgramContract>>(`/sales/contracts/${selected.id}/actual-cost`, {
          amount: Number(directCostInput),
        }),
        { loading: 'Posting cost to ACWP...', success: 'Direct cost added to ACWP', error: (err) => err.response?.data?.message || 'Failed to post cost' }
      );
      setDirectCostInput('');
      setSelected(res.data.data);
      loadAll(selected.id);
    } catch {}
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      {/* Header */}
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-emerald-600 rounded-2xl text-white">
            <Briefcase size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Aerospace Contracts, CLINs & EVM</h1>
            <p className="text-slate-500 text-sm font-medium">
              Fixed-price / T&M / Cost-Plus contracts, Contract Line Item Numbers (CLINs), milestone billing & Earned Value (BCWS / BCWP / ACWP).
            </p>
          </div>
        </div>
        {canCreate && (
          <button onClick={() => setShowNewModal(true)}
            className="flex items-center gap-2 px-4 py-2.5 bg-emerald-600 text-white text-sm font-black rounded-xl hover:bg-emerald-700 transition shadow-lg shadow-emerald-200">
            <PlusCircle size={16} /> New Contract
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* LEFT: Contracts list */}
        <div className="lg:col-span-4 bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          <div className="p-5 border-b border-slate-100">
            <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Program Contracts ({contracts.length})</h2>
          </div>
          {loading ? (
            <div className="p-12 text-center"><Loader2 className="animate-spin text-emerald-500 mx-auto" size={26} /></div>
          ) : contracts.length === 0 ? (
            <div className="p-12 text-center text-xs font-bold text-slate-400 uppercase">No contracts created yet</div>
          ) : (
            <div className="divide-y divide-slate-50 max-h-[640px] overflow-y-auto">
              {contracts.map(c => (
                <button key={c.id} onClick={() => setSelected(c)}
                  className={`w-full text-left p-4 hover:bg-slate-50 transition ${
                    selected?.id === c.id ? 'bg-emerald-50/70 border-l-4 border-emerald-600' : ''
                  }`}>
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="text-xs font-black text-emerald-700">{c.contractNumber} · {c.programCode}</div>
                      <div className="font-black text-slate-900 text-sm mt-0.5">{c.title}</div>
                      <div className="text-[11px] text-slate-500 font-semibold">{c.customerName}</div>
                    </div>
                    <span className="text-[10px] font-black px-2 py-0.5 rounded-full bg-slate-100 text-slate-600">
                      {c.contractType.replace(/_/g, ' ')}
                    </span>
                  </div>
                  <div className="mt-2 flex items-center justify-between text-[11px] font-bold text-slate-600">
                    <span>Value: {fmtMoney(c.totalContractValue, c.currency)}</span>
                    <span>CPI {c.evm.cpi.toFixed(2)} · SPI {c.evm.spi.toFixed(2)}</span>
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        {/* RIGHT: Selected contract cockpit */}
        <div className="lg:col-span-8 bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
          {!selected ? (
            <div className="p-20 text-center text-slate-400 text-sm font-bold">Select or create a contract to inspect CLINs, Milestones & EVM.</div>
          ) : (
            <div>
              <div className="p-6 border-b border-slate-100 flex flex-wrap items-center justify-between gap-3">
                <div>
                  <div className="text-xs font-black text-emerald-700 uppercase">
                    {selected.contractNumber} · Program {selected.programCode} · {selected.contractType.replace(/_/g, ' ')}
                  </div>
                  <h2 className="text-xl font-black text-slate-900">{selected.title}</h2>
                  <p className="text-xs text-slate-500 font-semibold">
                    Customer: {selected.customerName} · Term: {selected.startDate} → {selected.endDate}
                  </p>
                </div>
                <div className="flex gap-1 bg-slate-100 p-1 rounded-xl">
                  {(['evm', 'clins', 'milestones'] as const).map(tab => (
                    <button key={tab} onClick={() => setActiveTab(tab)}
                      className={`px-3 py-1.5 rounded-lg text-xs font-black uppercase transition ${
                        activeTab === tab ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-500 hover:text-slate-700'
                      }`}>
                      {tab === 'evm' ? 'EVM Cockpit' : tab === 'clins' ? `CLINs (${selected.clins.length})` : `Milestones (${selected.milestones.length})`}
                    </button>
                  ))}
                </div>
              </div>

              {/* TAB 1: EVM COCKPIT */}
              {activeTab === 'evm' && (
                <div className="p-6 space-y-5">
                  <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                    <div className="p-4 rounded-2xl bg-slate-50 border border-slate-100">
                      <div className="text-[10px] font-black text-slate-400 uppercase">BAC (Budget)</div>
                      <div className="text-lg font-black text-slate-900 mt-1">{fmtMoney(selected.evm.bac, selected.currency)}</div>
                      <div className="text-[10px] font-bold text-slate-500">{selected.evm.percentComplete}% earned</div>
                    </div>
                    <div className="p-4 rounded-2xl bg-blue-50 border border-blue-100">
                      <div className="text-[10px] font-black text-blue-600 uppercase">BCWS (Planned Value)</div>
                      <div className="text-lg font-black text-blue-900 mt-1">{fmtMoney(selected.evm.bcws, selected.currency)}</div>
                      <div className="text-[10px] font-bold text-blue-600">Schedule baseline</div>
                    </div>
                    <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-100">
                      <div className="text-[10px] font-black text-emerald-700 uppercase">BCWP (Earned Value)</div>
                      <div className="text-lg font-black text-emerald-900 mt-1">{fmtMoney(selected.evm.bcwp, selected.currency)}</div>
                      <div className="text-[10px] font-bold text-emerald-700">SV: {selected.evm.scheduleVariance >= 0 ? '+' : ''}{fmtMoney(selected.evm.scheduleVariance, selected.currency)}</div>
                    </div>
                    <div className="p-4 rounded-2xl bg-amber-50 border border-amber-100">
                      <div className="text-[10px] font-black text-amber-700 uppercase">ACWP (Actual Cost)</div>
                      <div className="text-lg font-black text-amber-900 mt-1">{fmtMoney(selected.evm.acwp, selected.currency)}</div>
                      <div className="text-[10px] font-bold text-amber-700">
                        Prod {fmtMoney(selected.evm.productionActualCost, selected.currency)} + Direct {fmtMoney(selected.evm.directActualCost, selected.currency)}
                      </div>
                    </div>
                  </div>

                  <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
                    <div className="p-3.5 rounded-2xl border border-slate-100">
                      <div className="text-[10px] font-black text-slate-400 uppercase">CPI</div>
                      <div className={`text-xl font-black mt-0.5 ${selected.evm.cpi < 0.95 ? 'text-red-600' : 'text-emerald-600'}`}>
                        {selected.evm.cpi.toFixed(2)}
                      </div>
                    </div>
                    <div className="p-3.5 rounded-2xl border border-slate-100">
                      <div className="text-[10px] font-black text-slate-400 uppercase">SPI</div>
                      <div className={`text-xl font-black mt-0.5 ${selected.evm.spi < 0.95 ? 'text-red-600' : 'text-emerald-600'}`}>
                        {selected.evm.spi.toFixed(2)}
                      </div>
                    </div>
                    <div className="p-3.5 rounded-2xl border border-slate-100">
                      <div className="text-[10px] font-black text-slate-400 uppercase">EAC (Forecast)</div>
                      <div className="text-base font-black text-slate-900 mt-1">{fmtMoney(selected.evm.eac, selected.currency)}</div>
                    </div>
                    <div className="p-3.5 rounded-2xl border border-slate-100">
                      <div className="text-[10px] font-black text-slate-400 uppercase">ETC (To Complete)</div>
                      <div className="text-base font-black text-slate-900 mt-1">{fmtMoney(selected.evm.etc, selected.currency)}</div>
                    </div>
                    <div className="p-3.5 rounded-2xl border border-slate-100">
                      <div className="text-[10px] font-black text-slate-400 uppercase">Billed / Backlog</div>
                      <div className="text-xs font-black text-emerald-700 mt-1">{fmtMoney(selected.evm.billedAmount, selected.currency)}</div>
                      <div className="text-[10px] font-bold text-slate-400">Rem: {fmtMoney(selected.evm.remainingBacklog, selected.currency)}</div>
                    </div>
                  </div>

                  {canRecordCost && (
                    <form onSubmit={handleRecordDirectCost} className="p-4 bg-slate-50 rounded-2xl border border-slate-100 flex flex-wrap items-center gap-3">
                      <div className="flex items-center gap-2 text-xs font-black text-slate-700">
                        <TrendingUp size={15} className="text-amber-600" />
                        Post Direct / Non-PO Program Cost to ACWP:
                      </div>
                      <input
                        type="number" min={0} step="0.01"
                        value={directCostInput}
                        onChange={e => setDirectCostInput(e.target.value)}
                        placeholder="Amount e.g. 4500.00"
                        className="px-3 py-1.5 bg-white border border-slate-200 rounded-xl text-xs w-44"
                      />
                      <button type="submit"
                        className="px-4 py-1.5 bg-slate-900 text-white text-xs font-black rounded-xl hover:bg-slate-800">
                        Record Cost
                      </button>
                    </form>
                  )}
                </div>
              )}

              {/* TAB 2: CLINs */}
              {activeTab === 'clins' && (
                <div className="p-6 space-y-4">
                  {canCreate && (
                    <form onSubmit={handleAddClin} className="p-4 bg-slate-50 rounded-2xl border border-slate-100 grid grid-cols-2 sm:grid-cols-6 gap-2">
                      <input required value={clinForm.clinNumber} onChange={e => setClinForm({ ...clinForm, clinNumber: e.target.value })}
                        placeholder="CLIN # (0001)" className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <input required value={clinForm.description} onChange={e => setClinForm({ ...clinForm, description: e.target.value })}
                        placeholder="Deliverable description" className="sm:col-span-2 px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <input type="number" min={1} value={clinForm.quantity} onChange={e => setClinForm({ ...clinForm, quantity: e.target.value })}
                        placeholder="Qty" className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <input type="number" min={0} step="0.01" value={clinForm.unitPrice} onChange={e => setClinForm({ ...clinForm, unitPrice: e.target.value })}
                        placeholder="Unit Price" className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <button type="submit" className="px-3 py-2 bg-emerald-600 text-white text-xs font-black rounded-xl hover:bg-emerald-700">
                        + Add CLIN
                      </button>
                    </form>
                  )}

                  <div className="divide-y divide-slate-100">
                    {selected.clins.length === 0 ? (
                      <div className="py-10 text-center text-xs font-bold text-slate-400 uppercase">No CLINs added yet</div>
                    ) : selected.clins.map(cl => (
                      <div key={cl.id} className="py-3.5 flex flex-wrap items-center justify-between gap-3">
                        <div>
                          <div className="font-black text-slate-900 text-sm">
                            CLIN {cl.clinNumber} · {cl.description}
                          </div>
                          <div className="text-[11px] font-semibold text-slate-500">
                            {cl.clinType} · {cl.quantity} EA × {fmtMoney(cl.unitPrice, selected.currency)} = {fmtMoney(cl.totalValue, selected.currency)}
                          </div>
                        </div>
                        <div className="flex items-center gap-2">
                          <span className="text-xs font-black text-emerald-700 w-14 text-right">{cl.percentComplete}%</span>
                          {canUpdateClin && (
                            <div className="flex gap-1">
                              {[25, 50, 75, 100].map(pct => (
                                <button key={pct} type="button" onClick={() => handleUpdateClinPct(cl.id, pct)}
                                  className={`px-2 py-1 rounded-lg text-[10px] font-black border transition ${
                                    Number(cl.percentComplete) === pct
                                      ? 'bg-emerald-600 text-white border-emerald-600'
                                      : 'bg-white text-slate-600 border-slate-200 hover:border-emerald-400'
                                  }`}>
                                  {pct}%
                                </button>
                              ))}
                            </div>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              {/* TAB 3: MILESTONE BILLING */}
              {activeTab === 'milestones' && (
                <div className="p-6 space-y-4">
                  {canCreate && (
                    <form onSubmit={handleAddMilestone} className="p-4 bg-slate-50 rounded-2xl border border-slate-100 grid grid-cols-2 sm:grid-cols-6 gap-2">
                      <input required value={msForm.milestoneCode} onChange={e => setMsForm({ ...msForm, milestoneCode: e.target.value })}
                        placeholder="MS-01 (PDR/CDR)" className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <input required value={msForm.description} onChange={e => setMsForm({ ...msForm, description: e.target.value })}
                        placeholder="Milestone deliverable" className="sm:col-span-2 px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <input type="number" min={0} max={100} step="0.1" value={msForm.billingPercent} onChange={e => setMsForm({ ...msForm, billingPercent: e.target.value })}
                        placeholder="Bill %" className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <input type="number" min={0} step="0.01" value={msForm.amount} onChange={e => setMsForm({ ...msForm, amount: e.target.value })}
                        placeholder="Amount (auto)" className="px-2.5 py-2 bg-white border border-slate-200 rounded-xl text-xs" />
                      <button type="submit" className="px-3 py-2 bg-emerald-600 text-white text-xs font-black rounded-xl hover:bg-emerald-700">
                        + Milestone
                      </button>
                    </form>
                  )}

                  <div className="divide-y divide-slate-100">
                    {selected.milestones.length === 0 ? (
                      <div className="py-10 text-center text-xs font-bold text-slate-400 uppercase">No billing milestones defined</div>
                    ) : selected.milestones.map(m => (
                      <div key={m.id} className="py-3.5 flex flex-wrap items-center justify-between gap-3">
                        <div>
                          <div className="font-black text-slate-900 text-sm flex items-center gap-2">
                            <span>{m.milestoneCode} · {m.description}</span>
                            <span className={`text-[10px] px-2 py-0.5 rounded-full font-black ${
                              m.status === 'BILLED' || m.status === 'PAID'
                                ? 'bg-emerald-50 text-emerald-700'
                                : 'bg-amber-50 text-amber-700'
                            }`}>{m.status}</span>
                          </div>
                          <div className="text-[11px] font-semibold text-slate-500">
                            {m.billingPercent}% · {fmtMoney(m.amount, selected.currency)}
                            {m.invoiceRef ? ` · Invoice: ${m.invoiceRef} (by ${m.billedBy})` : ''}
                          </div>
                        </div>
                        {canBill && m.status !== 'BILLED' && m.status !== 'PAID' && (
                          <button onClick={() => handleBillMilestone(m.id)}
                            className="flex items-center gap-1.5 px-3.5 py-2 bg-slate-900 text-white text-xs font-black rounded-xl hover:bg-slate-800">
                            <Receipt size={13} /> Bill Milestone
                          </button>
                        )}
                        {(m.status === 'BILLED' || m.status === 'PAID') && (
                          <span className="flex items-center gap-1 text-xs font-black text-emerald-600">
                            <CheckCircle2 size={14} /> Invoiced
                          </span>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Create Contract Modal */}
      {showNewModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleCreateContract} className="bg-white rounded-3xl shadow-2xl w-full max-w-lg p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-black text-slate-900">New Aerospace Contract</h2>
              <button type="button" onClick={() => setShowNewModal(false)} className="text-slate-400 hover:text-slate-600">
                <X size={18} />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Program Code *</label>
                <input required value={contractForm.programCode}
                  onChange={e => setContractForm({ ...contractForm, programCode: e.target.value })}
                  placeholder="e.g. AERO-X1" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Contract Type *</label>
                <select value={contractForm.contractType}
                  onChange={e => setContractForm({ ...contractForm, contractType: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="FIXED_PRICE">FIXED PRICE (FFP)</option>
                  <option value="TIME_AND_MATERIALS">TIME & MATERIALS (T&M)</option>
                  <option value="COST_PLUS">COST PLUS (CPFF/CPAF)</option>
                </select>
              </div>
            </div>

            <div>
              <label className="text-xs font-black text-slate-500 uppercase block mb-1">Contract Title *</label>
              <input required value={contractForm.title}
                onChange={e => setContractForm({ ...contractForm, title: e.target.value })}
                placeholder="Wing Rib Lot-1 Production & Qualification"
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Customer *</label>
                <select required value={contractForm.customerId}
                  onChange={e => setContractForm({ ...contractForm, customerId: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="">Select customer...</option>
                  {customers.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Currency</label>
                <select value={contractForm.currency}
                  onChange={e => setContractForm({ ...contractForm, currency: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm">
                  <option value="USD">USD</option>
                  <option value="EUR">EUR</option>
                  <option value="INR">INR</option>
                </select>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Total Value</label>
                <input type="number" min={0} step="0.01" value={contractForm.totalContractValue}
                  onChange={e => setContractForm({ ...contractForm, totalContractValue: e.target.value })}
                  placeholder="e.g. 250000.00" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Budget at Completion (BAC)</label>
                <input type="number" min={0} step="0.01" value={contractForm.budgetAtCompletion}
                  onChange={e => setContractForm({ ...contractForm, budgetAtCompletion: e.target.value })}
                  placeholder="Defaults to Total Value" className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Start Date *</label>
                <input required type="date" value={contractForm.startDate}
                  onChange={e => setContractForm({ ...contractForm, startDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">End Date *</label>
                <input required type="date" value={contractForm.endDate}
                  onChange={e => setContractForm({ ...contractForm, endDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setShowNewModal(false)}
                className="px-4 py-2 text-xs font-black text-slate-500">Cancel</button>
              <button type="submit"
                className="px-5 py-2.5 bg-emerald-600 text-white text-xs font-black rounded-xl hover:bg-emerald-700 flex items-center gap-1.5">
                <DollarSign size={14} /> Create Contract
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default ContractsEvmPage;
