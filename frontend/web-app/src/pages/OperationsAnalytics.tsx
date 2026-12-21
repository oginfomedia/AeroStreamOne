import React, { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { BarChart3, Gauge, RefreshCw } from 'lucide-react';
import reportingApi from '../api/reportingAxios';

// Wires reporting-service's ReportController into the UI (no page called it before).
// Each endpoint is loaded independently so one failing report does not blank the page.

interface DashboardSummary {
  inventoryValue: number; totalWorkOrders: number; completionRate: number;
  openProductionOrders: number; pendingQAItems: number; lowStockCount: number;
}
interface InventoryValue { partName: string; value: number; }
interface QATrend { decision: string; count: number; }
interface ProductionYield { poNumber: string; planned: number; produced: number; rejected: number; }
interface WorkOrderCycle { woNumber: string; daysToComplete: number; }
interface SalesSummary {
  periodDays: number; orderIntakeCount: number; openOrdersCount: number;
  backorderedOrdersCount: number; onTimeDeliveryPercent: number; dispatchedCount: number;
}

const fmt = (n: number | undefined, digits = 0) =>
  n === undefined || n === null || Number.isNaN(n) ? '—'
    : n.toLocaleString(undefined, { minimumFractionDigits: digits, maximumFractionDigits: digits });

const Tile: React.FC<{ label: string; value: string; hint?: string }> = ({ label, value, hint }) => (
  <div className="bg-white rounded-xl border border-slate-200 p-4">
    <p className="text-xs font-bold uppercase tracking-wide text-slate-500">{label}</p>
    <p className="text-2xl font-bold text-slate-900 mt-1 tabular-nums">{value}</p>
    {hint && <p className="text-xs text-slate-400 mt-1">{hint}</p>}
  </div>
);

const Section: React.FC<{ title: string; children: React.ReactNode }> = ({ title, children }) => (
  <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
    <h2 className="px-4 py-3 border-b border-slate-100 text-sm font-bold text-slate-700">{title}</h2>
    <div className="overflow-x-auto">{children}</div>
  </div>
);

const Empty = () => <p className="px-4 py-6 text-sm text-slate-400">No data yet.</p>;

const OperationsAnalytics: React.FC = () => {
  const [days, setDays] = useState(30);
  const [loading, setLoading] = useState(false);
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [inventory, setInventory] = useState<InventoryValue[]>([]);
  const [qa, setQa] = useState<QATrend[]>([]);
  const [yields, setYields] = useState<ProductionYield[]>([]);
  const [cycles, setCycles] = useState<WorkOrderCycle[]>([]);
  const [sales, setSales] = useState<SalesSummary | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    const [s, inv, q, y, c, sl] = await Promise.allSettled([
      reportingApi.get('/dashboard/summary'),
      reportingApi.get('/inventory/value'),
      reportingApi.get('/qa/trends'),
      reportingApi.get('/production/yield'),
      reportingApi.get('/work-orders/cycle-times'),
      reportingApi.get('/sales/summary', { params: { days } }),
    ]);
    if (s.status === 'fulfilled') setSummary(s.value.data.data);
    if (inv.status === 'fulfilled') setInventory(inv.value.data.data ?? []);
    if (q.status === 'fulfilled') setQa(q.value.data.data ?? []);
    if (y.status === 'fulfilled') setYields(y.value.data.data ?? []);
    if (c.status === 'fulfilled') setCycles(c.value.data.data ?? []);
    if (sl.status === 'fulfilled') setSales(sl.value.data.data);
    setLoading(false);
  }, [days]);

  useEffect(() => { load(); }, [load]);

  const qaTotal = qa.reduce((sum, t) => sum + (t.count || 0), 0);
  const fpyRows = yields.filter(y => y.produced + y.rejected > 0);
  const firstPassYield = fpyRows.length === 0 ? undefined
    : 100 * fpyRows.reduce((s, y) => s + y.produced, 0)
      / fpyRows.reduce((s, y) => s + y.produced + y.rejected, 0);

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between flex-wrap gap-3">
        <div className="flex items-center gap-2">
          <BarChart3 className="text-indigo-600" size={22} />
          <h1 className="text-xl font-bold text-slate-900">Operations Analytics</h1>
        </div>
        <div className="flex items-center gap-2">
          <label className="text-sm text-slate-600">Sales period</label>
          <select value={days} onChange={e => setDays(Number(e.target.value))}
                  className="border border-slate-300 rounded-lg px-2 py-1.5 text-sm">
            {[7, 30, 90, 180, 365].map(d => <option key={d} value={d}>Last {d} days</option>)}
          </select>
          <button onClick={load} disabled={loading}
                  className="flex items-center gap-1 px-3 py-1.5 rounded-lg border border-slate-300 text-sm hover:bg-slate-50">
            <RefreshCw size={14} className={loading ? 'animate-spin' : ''} /> Refresh
          </button>
          <Link to="/aerospace-kpis"
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-900 text-white text-sm font-bold hover:bg-slate-800">
            <Gauge size={14} /> Executive Aerospace KPIs
          </Link>
        </div>
      </div>

      <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-6 gap-3">
        <Tile label="Inventory value" value={fmt(summary?.inventoryValue, 2)} />
        <Tile label="Pending QA items" value={fmt(summary?.pendingQAItems)} />
        <Tile label="Low-stock parts" value={fmt(summary?.lowStockCount)} />
        <Tile label="Open production orders" value={fmt(summary?.openProductionOrders)} />
        <Tile label="Work-order completion" value={`${fmt(summary?.completionRate, 1)}%`}
              hint={`${fmt(summary?.totalWorkOrders)} work orders`} />
        <Tile label="First pass yield" value={firstPassYield === undefined ? '—' : `${fmt(firstPassYield, 1)}%`}
              hint="produced / (produced + rejected)" />
      </div>

      <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-5 gap-3">
        <Tile label="Order intake" value={fmt(sales?.orderIntakeCount)} hint={`last ${sales?.periodDays ?? days} days`} />
        <Tile label="Open orders" value={fmt(sales?.openOrdersCount)} />
        <Tile label="Backordered" value={fmt(sales?.backorderedOrdersCount)} />
        <Tile label="Dispatched" value={fmt(sales?.dispatchedCount)} />
        <Tile label="On-time delivery" value={`${fmt(sales?.onTimeDeliveryPercent, 1)}%`} />
      </div>

      <div className="grid grid-cols-1 xl:grid-cols-2 gap-4">
        <Section title="Inventory value by part">
          {inventory.length === 0 ? <Empty /> : (
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
                <tr><th className="text-left px-4 py-2">Part</th><th className="text-right px-4 py-2">Value</th></tr>
              </thead>
              <tbody>
                {[...inventory].sort((a, b) => b.value - a.value).map(r => (
                  <tr key={r.partName} className="border-t border-slate-100">
                    <td className="px-4 py-2">{r.partName}</td>
                    <td className="px-4 py-2 text-right tabular-nums">{fmt(r.value, 2)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </Section>

        <Section title="QA decisions">
          {qa.length === 0 ? <Empty /> : (
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
                <tr><th className="text-left px-4 py-2">Decision</th><th className="text-right px-4 py-2">Count</th>
                  <th className="text-right px-4 py-2">Share</th></tr>
              </thead>
              <tbody>
                {qa.map(r => (
                  <tr key={r.decision} className="border-t border-slate-100">
                    <td className="px-4 py-2">{r.decision}</td>
                    <td className="px-4 py-2 text-right tabular-nums">{fmt(r.count)}</td>
                    <td className="px-4 py-2 text-right tabular-nums">{qaTotal ? `${fmt(100 * r.count / qaTotal, 1)}%` : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </Section>

        <Section title="Production yield by order">
          {yields.length === 0 ? <Empty /> : (
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
                <tr><th className="text-left px-4 py-2">Production order</th><th className="text-right px-4 py-2">Planned</th>
                  <th className="text-right px-4 py-2">Produced</th><th className="text-right px-4 py-2">Rejected</th>
                  <th className="text-right px-4 py-2">Yield</th></tr>
              </thead>
              <tbody>
                {yields.map(r => {
                  const out = r.produced + r.rejected;
                  return (
                    <tr key={r.poNumber} className="border-t border-slate-100">
                      <td className="px-4 py-2 font-mono text-xs">{r.poNumber}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{fmt(r.planned)}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{fmt(r.produced)}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{fmt(r.rejected)}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{out ? `${fmt(100 * r.produced / out, 1)}%` : '—'}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </Section>

        <Section title="Work-order cycle time">
          {cycles.length === 0 ? <Empty /> : (
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
                <tr><th className="text-left px-4 py-2">Work order</th><th className="text-right px-4 py-2">Days to complete</th></tr>
              </thead>
              <tbody>
                {cycles.map(r => (
                  <tr key={r.woNumber} className="border-t border-slate-100">
                    <td className="px-4 py-2 font-mono text-xs">{r.woNumber}</td>
                    <td className="px-4 py-2 text-right tabular-nums">{fmt(r.daysToComplete)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </Section>
      </div>
    </div>
  );
};

export default OperationsAnalytics;
