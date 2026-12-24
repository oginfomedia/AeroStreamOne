import React, { useEffect, useState } from 'react';
import toast from 'react-hot-toast';
import {
  Calculator, DollarSign, Factory, Loader2, Pencil, RefreshCw,
  ShieldAlert, TrendingDown, TrendingUp, Wrench, X
} from 'lucide-react';
import productionApi from '../api/productionAxios';
import { ApiResponse } from '../types/inventory';
import { CostingSummary, OrderCostBreakdown, UpdateOrderCostConfig } from '../types/production';
import { useAuth } from '../context/AuthContext';
import { hasAnyRole } from '../utils/permissions';

const EDIT_ROLES = ['PRODUCTION_ENGINEER', 'ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'];

const fmtMoney = (n?: number | null) =>
  `$${Number(n ?? 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

const JobCostingPage: React.FC = () => {
  const { user } = useAuth();
  const canEdit = hasAnyRole(user?.roles, EDIT_ROLES);

  const [summary, setSummary] = useState<CostingSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [editing, setEditing] = useState<OrderCostBreakdown | null>(null);
  const [configForm, setConfigForm] = useState<UpdateOrderCostConfig>({});
  const [saving, setSaving] = useState(false);

  const fetchSummary = async () => {
    setLoading(true);
    try {
      const res = await productionApi.get<ApiResponse<CostingSummary>>('/production/costing/summary');
      setSummary(res.data.data);
    } catch {
      toast.error('Failed to load job costing & WIP valuation.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchSummary(); }, []);

  const openEdit = (row: OrderCostBreakdown) => {
    setEditing(row);
    setConfigForm({
      programCode: row.programCode || '',
      contractNumber: row.contractNumber || '',
      standardLabourRate: row.standardLabourRate,
      standardOverheadRate: row.standardOverheadRate,
    });
  };

  const handleSaveConfig = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    setSaving(true);
    try {
      await toast.promise(
        productionApi.patch(`/production/costing/orders/${editing.orderId}`, configForm),
        {
          loading: `Updating ${editing.poNumber} costing config...`,
          success: 'Job costing rates & program link updated.',
          error: (err) => err.response?.data?.message || 'Failed to update costing config.',
        }
      );
      setEditing(null);
      fetchSummary();
    } catch {} finally { setSaving(false); }
  };

  const filteredOrders = (summary?.orders || []).filter(o => {
    const matchesStatus = !statusFilter || o.status === statusFilter;
    const q = search.trim().toLowerCase();
    const matchesSearch = !q
      || o.poNumber.toLowerCase().includes(q)
      || o.productName.toLowerCase().includes(q)
      || (o.programCode || '').toLowerCase().includes(q)
      || (o.contractNumber || '').toLowerCase().includes(q);
    return matchesStatus && matchesSearch;
  });

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      {/* Header */}
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-indigo-600 rounded-2xl text-white">
            <Calculator size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Job & Program Costing + WIP Valuation</h1>
            <p className="text-slate-500 text-sm font-medium">
              Standard vs actual material, labour, overhead, tooling amortisation & live WIP valuation per order.
            </p>
          </div>
        </div>
        <button onClick={fetchSummary}
          className="flex items-center gap-2 px-4 py-2.5 bg-slate-900 text-white text-sm font-black rounded-xl hover:bg-slate-800 transition">
          <RefreshCw size={15} /> Refresh Valuation
        </button>
      </div>

      {/* KPI Row */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4">
        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="flex items-center justify-between text-xs font-black text-slate-400 uppercase">
            <span>Active WIP Value</span><Factory size={15} className="text-indigo-500" />
          </div>
          <div className="text-2xl font-black text-indigo-700 mt-1">{fmtMoney(summary?.totalWipValue)}</div>
          <div className="text-[11px] font-bold text-slate-400 mt-0.5">{summary?.activeWipOrderCount ?? 0} open jobs</div>
        </div>

        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="flex items-center justify-between text-xs font-black text-slate-400 uppercase">
            <span>Total Standard Cost</span><DollarSign size={15} className="text-slate-500" />
          </div>
          <div className="text-2xl font-black text-slate-900 mt-1">{fmtMoney(summary?.totalStandardCost)}</div>
          <div className="text-[11px] font-bold text-slate-400 mt-0.5">BOM + Planned Routing + Tooling</div>
        </div>

        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="flex items-center justify-between text-xs font-black text-slate-400 uppercase">
            <span>Total Actual Cost</span><DollarSign size={15} className="text-blue-600" />
          </div>
          <div className="text-2xl font-black text-blue-700 mt-1">{fmtMoney(summary?.totalActualCost)}</div>
          <div className="text-[11px] font-bold text-slate-400 mt-0.5">Issued + Time + Tooling</div>
        </div>

        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="flex items-center justify-between text-xs font-black text-slate-400 uppercase">
            <span>Cost Variance</span>
            {(summary?.totalVariance ?? 0) > 0 ? <TrendingUp size={15} className="text-red-500" /> : <TrendingDown size={15} className="text-emerald-500" />}
          </div>
          <div className={`text-2xl font-black mt-1 ${(summary?.totalVariance ?? 0) > 0 ? 'text-red-600' : 'text-emerald-600'}`}>
            {(summary?.totalVariance ?? 0) > 0 ? '+' : ''}{fmtMoney(summary?.totalVariance)}
          </div>
          <div className="text-[11px] font-bold text-slate-400 mt-0.5">
            {(summary?.totalVariance ?? 0) > 0 ? 'Over standard' : 'Under / on standard'}
          </div>
        </div>

        <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
          <div className="flex items-center justify-between text-xs font-black text-slate-400 uppercase">
            <span>Scrap & Tool Amort</span><Wrench size={15} className="text-amber-500" />
          </div>
          <div className="text-2xl font-black text-slate-900 mt-1">{fmtMoney(summary?.totalToolingAmortization)}</div>
          <div className="text-[11px] font-bold text-red-500 mt-0.5 flex items-center gap-1">
            <ShieldAlert size={11} /> Scrap: {fmtMoney(summary?.totalScrapCost)}
          </div>
        </div>
      </div>

      {/* Filters + Cost Breakdown Table */}
      <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
        <div className="p-5 border-b border-slate-100 flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Production Order Cost Ledger</h2>
          <div className="flex flex-wrap gap-2">
            <input
              value={search}
              onChange={e => setSearch(e.target.value)}
              placeholder="Search PO #, part, program, contract..."
              className="px-3.5 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-medium w-64"
            />
            <select value={statusFilter} onChange={e => setStatusFilter(e.target.value)}
              className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold text-slate-700">
              <option value="">All Statuses</option>
              <option value="PLANNED">PLANNED</option>
              <option value="RELEASED">RELEASED</option>
              <option value="IN_PRODUCTION">IN_PRODUCTION</option>
              <option value="QUALITY_CHECK">QUALITY_CHECK</option>
              <option value="COMPLETED">COMPLETED</option>
              <option value="ON_HOLD">ON_HOLD</option>
            </select>
          </div>
        </div>

        {loading ? (
          <div className="p-16 text-center"><Loader2 className="animate-spin text-indigo-500 mx-auto" size={28} /></div>
        ) : filteredOrders.length === 0 ? (
          <div className="p-16 text-center text-slate-400 text-sm font-bold">No matching production orders found.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 text-[10px] font-black uppercase text-slate-400 border-b border-slate-100">
                <tr>
                  <th className="px-4 py-3">Order / Program</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3 text-right">Material (Std / Act)</th>
                  <th className="px-4 py-3 text-right">Labour + OH (Act)</th>
                  <th className="px-4 py-3 text-right">Tool Amort / Scrap</th>
                  <th className="px-4 py-3 text-right">Total Std</th>
                  <th className="px-4 py-3 text-right">Total Actual</th>
                  <th className="px-4 py-3 text-right">Variance</th>
                  <th className="px-4 py-3 text-right">WIP Value</th>
                  {canEdit && <th className="px-4 py-3 text-center">Config</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-50">
                {filteredOrders.map(row => (
                  <tr key={row.orderId} className="hover:bg-slate-50/70">
                    <td className="px-4 py-3.5">
                      <div className="font-black text-slate-900">{row.poNumber}</div>
                      <div className="text-[11px] text-slate-500 font-semibold">{row.productName} ({row.plannedQuantity ?? 0} EA)</div>
                      {(row.programCode || row.contractNumber) && (
                        <div className="flex flex-wrap gap-1 mt-1">
                          {row.programCode && (
                            <span className="text-[9px] font-black px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700">
                              PRG: {row.programCode}
                            </span>
                          )}
                          {row.contractNumber && (
                            <span className="text-[9px] font-black px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700">
                              CTR: {row.contractNumber}
                            </span>
                          )}
                        </div>
                      )}
                    </td>
                    <td className="px-4 py-3.5">
                      <span className={`text-[10px] font-black px-2.5 py-1 rounded-full ${
                        row.status === 'COMPLETED' ? 'bg-emerald-50 text-emerald-700' :
                        row.status === 'CANCELLED' ? 'bg-slate-100 text-slate-500' :
                        'bg-amber-50 text-amber-700'
                      }`}>{row.status}</span>
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="font-bold text-slate-800">{fmtMoney(row.actualMaterialCost)}</div>
                      <div className="text-[10px] text-slate-400">Std: {fmtMoney(row.standardMaterialCost)}</div>
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="font-bold text-slate-800">{fmtMoney(row.actualLabourCost + row.actualOverheadCost)}</div>
                      <div className="text-[10px] text-slate-400">
                        {row.actualMinutes}m act vs {row.plannedMinutes}m std
                      </div>
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="font-bold text-slate-800">{fmtMoney(row.toolingAmortizationCost)}</div>
                      <div className="text-[10px] text-slate-400">Std: {fmtMoney(row.standardToolingCost ?? 0)}</div>
                      {row.scrapCost > 0 && (
                        <div className="text-[10px] font-black text-red-600">Scrap: {fmtMoney(row.scrapCost)}</div>
                      )}
                    </td>
                    <td className="px-4 py-3.5 text-right font-bold text-slate-600">{fmtMoney(row.totalStandardCost)}</td>
                    <td className="px-4 py-3.5 text-right font-black text-slate-900">
                      <div>{fmtMoney(row.totalActualCost)}</div>
                      <div className="text-[10px] font-semibold text-slate-400">{fmtMoney(row.unitActualCost)}/ea</div>
                    </td>
                    <td className={`px-4 py-3.5 text-right font-black ${
                      row.costVariance > 0 ? 'text-red-600' : row.costVariance < 0 ? 'text-emerald-600' : 'text-slate-500'
                    }`}>
                      {row.costVariance > 0 ? '+' : ''}{fmtMoney(row.costVariance)}
                    </td>
                    <td className="px-4 py-3.5 text-right font-black text-indigo-700">{fmtMoney(row.wipValuation)}</td>
                    {canEdit && (
                      <td className="px-4 py-3.5 text-center">
                        <button onClick={() => openEdit(row)}
                          className="p-2 rounded-xl text-slate-500 hover:text-indigo-600 hover:bg-indigo-50 transition"
                          title="Link Program / Contract & Edit Hourly Rates">
                          <Pencil size={14} />
                        </button>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Edit Costing Config Modal */}
      {editing && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4">
          <form onSubmit={handleSaveConfig} className="bg-white rounded-3xl shadow-2xl w-full max-w-md p-6 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-lg font-black text-slate-900">Costing & Contract Link</h3>
                <p className="text-xs font-semibold text-slate-500">{editing.poNumber} · {editing.productName}</p>
              </div>
              <button type="button" onClick={() => setEditing(null)} className="text-slate-400 hover:text-slate-600">
                <X size={18} />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Program Code</label>
                <input
                  value={configForm.programCode ?? ''}
                  onChange={e => setConfigForm({ ...configForm, programCode: e.target.value })}
                  placeholder="e.g. AERO-X1"
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Contract Number</label>
                <input
                  value={configForm.contractNumber ?? ''}
                  onChange={e => setConfigForm({ ...configForm, contractNumber: e.target.value })}
                  placeholder="e.g. CTR-2026-000001"
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                />
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Labour Rate ($/hr)</label>
                <input
                  type="number" min={0} step="0.01"
                  value={configForm.standardLabourRate ?? ''}
                  onChange={e => setConfigForm({ ...configForm, standardLabourRate: e.target.value === '' ? undefined : Number(e.target.value) })}
                  placeholder="45.00"
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                />
              </div>
              <div>
                <label className="text-xs font-black text-slate-500 uppercase block mb-1">Overhead Rate ($/hr)</label>
                <input
                  type="number" min={0} step="0.01"
                  value={configForm.standardOverheadRate ?? ''}
                  onChange={e => setConfigForm({ ...configForm, standardOverheadRate: e.target.value === '' ? undefined : Number(e.target.value) })}
                  placeholder="60.00"
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm"
                />
              </div>
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setEditing(null)}
                className="px-4 py-2 text-xs font-black text-slate-500 hover:text-slate-700">Cancel</button>
              <button type="submit" disabled={saving}
                className="px-5 py-2.5 bg-indigo-600 text-white text-xs font-black rounded-xl hover:bg-indigo-700 disabled:opacity-60">
                {saving ? 'Saving...' : 'Save Configuration'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};

export default JobCostingPage;
