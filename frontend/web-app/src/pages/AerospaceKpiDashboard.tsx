import React, { useCallback, useEffect, useState } from 'react';
import {
  Activity, AlertTriangle, BarChart3, CheckCircle2, Clock, Cog,
  DollarSign, Filter, Gauge, HardHat, Loader2, RefreshCw, ShieldAlert, TrendingUp
} from 'lucide-react';
import reportingApi from '../api/reportingAxios';

interface SupplierQualityTrendItem {
  supplierId: number;
  supplierName: string;
  vendorCode: string;
  totalPosEvaluated: number;
  onTimeDeliveries: number;
  otdPercent: number;
  totalUnitsReceived: number;
  totalUnitsRejected: number;
  defectPpm: number;
  openScars: number;
  aslRiskLevel: string;
  aslSuspended: boolean;
}

interface MachineUtilItem {
  machineId: number;
  machineCode: string;
  machineName: string;
  location: string;
  status: string;
  occupancy: string;
  utilizationPercent: number;
  scheduledMinutes: number;
  capacityMinutes: number;
  overdueMaintenance: boolean;
}

interface SkillUtilItem {
  skillName: string;
  certifiedEmployees: number;
  busyEmployees: number;
  utilizationPercent: number;
}

interface ProgramKpiItem {
  programCode: string;
  contractNumber?: string | null;
  orderCount: number;
  wipValue: number;
  actualCost: number;
  costVariance: number;
  contractValue: number;
  backlogValue: number;
  cpi: number;
  spi: number;
}

interface AerospaceKpiDashboardData {
  fromDate: string;
  toDate: string;
  programFilter: string;
  plantFilter: string;
  availablePrograms: string[];
  availablePlants: string[];
  reportingCurrency?: string;
  currencyWarnings?: string[];

  otifPercent: number;
  totalSalesOrders: number;
  openSalesOrders: number;
  backorderedOrders: number;
  dispatchedOrders: number;
  bookingsValue: number;
  billingsValue: number;
  bookToBillRatio: number;
  backlogValue: number;

  firstPassYieldPercent: number;
  totalProducedUnits: number;
  totalRejectedUnits: number;
  scrapCost: number;
  reworkEstimateCost: number;
  costOfPoorQuality: number;
  toolingAmortizationCost: number;
  totalWipValue: number;
  totalCostVariance: number;
  openNcrsCount: number;
  totalNcrsCount: number;
  mroTurnaroundDays: number;
  completedWorkOrdersCount: number;

  avgSupplierOtdPercent: number;
  avgSupplierDefectPpm: number;
  atRiskSuppliersCount: number;
  suspendedSuppliersCount: number;
  supplierTrends: SupplierQualityTrendItem[];

  machineUtilizationPercent: number;
  totalMachinesCount: number;
  machinesBusyCount: number;
  machinesOverdueMaintCount: number;
  machineUtilisation: MachineUtilItem[];

  skillUtilizationPercent: number;
  activeEmployeesCount: number;
  busyEmployeesCount: number;
  skillUtilisation: SkillUtilItem[];

  programBreakdown: ProgramKpiItem[];
}

// Amounts arrive already converted to the organisation's reporting currency.
const formatMoney = (n?: number | null, currency?: string | null) => {
  const value = Number(n ?? 0);
  try {
    return value.toLocaleString(undefined, {
      style: 'currency', currency: currency || 'INR', minimumFractionDigits: 2, maximumFractionDigits: 2,
    });
  } catch {
    return `${currency ?? ''} ${value.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`.trim();
  }
};

const AerospaceKpiDashboard: React.FC = () => {
  const todayStr = new Date().toISOString().slice(0, 10);
  const ninetyAgo = new Date(Date.now() - 90 * 86400000).toISOString().slice(0, 10);

  const [fromDate, setFromDate] = useState(ninetyAgo);
  const [toDate, setToDate] = useState(todayStr);
  const [programCode, setProgramCode] = useState('ALL');
  const [plant, setPlant] = useState('ALL');
  const [loading, setLoading] = useState(true);
  const [data, setData] = useState<AerospaceKpiDashboardData | null>(null);
  const fmtMoney = (n?: number | null) => formatMoney(n, data?.reportingCurrency);

  const fetchDashboard = useCallback(async () => {
    setLoading(true);
    try {
      const res = await reportingApi.get<{ data: AerospaceKpiDashboardData }>('/aerospace-kpis', {
        params: {
          fromDate,
          toDate,
          programCode: programCode === 'ALL' ? undefined : programCode,
          plant: plant === 'ALL' ? undefined : plant,
        },
      });
      setData(res.data.data);
    } catch {
      // reportingAxios toast handles errors
    } finally {
      setLoading(false);
    }
  }, [fromDate, toDate, programCode, plant]);

  useEffect(() => {
    fetchDashboard();
  }, [fetchDashboard]);

  const applyPreset = (days: number) => {
    const end = new Date();
    const start = new Date(end.getTime() - days * 86400000);
    setToDate(end.toISOString().slice(0, 10));
    setFromDate(start.toISOString().slice(0, 10));
  };

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      {/* Header + Filter Controls */}
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="p-3 bg-slate-900 rounded-2xl text-white">
              <Gauge size={24} />
            </div>
            <div>
              <h1 className="text-2xl font-black text-slate-900 tracking-tight">Aerospace Executive KPI Dashboard</h1>
              <p className="text-slate-500 text-sm font-medium">
                Delivery (OTIF), Quality (FPY & COPQ), Supplier OTD/PPM trends, Book-to-Bill, Backlog & Capacity Utilisation.
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            {[30, 90, 180, 365].map(d => (
              <button key={d} onClick={() => applyPreset(d)}
                className="px-3 py-1.5 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-700 text-xs font-black transition">
                {d}D
              </button>
            ))}
            <button onClick={fetchDashboard} disabled={loading}
              className="flex items-center gap-1.5 px-4 py-2 bg-indigo-600 text-white text-xs font-black rounded-xl hover:bg-indigo-700 disabled:opacity-60">
              <RefreshCw size={14} className={loading ? 'animate-spin' : ''} /> Refresh
            </button>
          </div>
        </div>

        {/* Date, Program & Plant Filter Bar */}
        <div className="pt-3 border-t border-slate-100 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
          <div>
            <label className="text-[10px] font-black text-slate-400 uppercase block mb-1">From Date</label>
            <input type="date" value={fromDate} onChange={e => setFromDate(e.target.value)}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-semibold" />
          </div>
          <div>
            <label className="text-[10px] font-black text-slate-400 uppercase block mb-1">To Date</label>
            <input type="date" value={toDate} onChange={e => setToDate(e.target.value)}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-semibold" />
          </div>
          <div>
            <label className="text-[10px] font-black text-slate-400 uppercase flex items-center gap-1 mb-1">
              <Filter size={10} /> Program Filter
            </label>
            <select value={programCode} onChange={e => setProgramCode(e.target.value)}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold text-slate-800">
              <option value="ALL">All Programs</option>
              {(data?.availablePrograms || []).map(p => <option key={p} value={p}>{p}</option>)}
            </select>
          </div>
          <div>
            <label className="text-[10px] font-black text-slate-400 uppercase flex items-center gap-1 mb-1">
              <Filter size={10} /> Plant / Line Filter
            </label>
            <select value={plant} onChange={e => setPlant(e.target.value)}
              className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold text-slate-800">
              <option value="ALL">All Plants / Lines</option>
              {(data?.availablePlants || []).map(p => <option key={p} value={p}>{p}</option>)}
            </select>
          </div>
        </div>
      </div>

      {loading && !data ? (
        <div className="bg-white rounded-3xl p-20 text-center border border-slate-100">
          <Loader2 className="animate-spin text-indigo-600 mx-auto" size={32} />
          <p className="text-xs font-black text-slate-400 uppercase mt-3">Aggregating cross-service aerospace KPIs...</p>
        </div>
      ) : data && (
        <>
          {(data.currencyWarnings?.length ?? 0) > 0 && (
            <div className="bg-amber-50 border border-amber-200 rounded-2xl p-4 text-xs text-amber-800">
              <div className="font-black uppercase mb-1">
                Amounts excluded — no exchange rate to {data.reportingCurrency}
              </div>
              <ul className="list-disc pl-5 space-y-0.5">
                {(data.currencyWarnings ?? []).map((w) => <li key={w}>{w}</li>)}
              </ul>
            </div>
          )}
          {/* 6 Top Executive Scorecards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6 gap-4">
            <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
              <div className="flex justify-between text-[10px] font-black uppercase text-slate-400">
                <span>Customer OTIF</span><CheckCircle2 size={14} className="text-emerald-500" />
              </div>
              <div className={`text-2xl font-black mt-1 ${data.otifPercent >= 95 ? 'text-emerald-600' : data.otifPercent >= 85 ? 'text-amber-600' : 'text-red-600'}`}>
                {data.otifPercent.toFixed(1)}%
              </div>
              <div className="text-[11px] font-semibold text-slate-500 mt-0.5">
                {data.dispatchedOrders} shipped · {data.backorderedOrders} backordered
              </div>
            </div>

            <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
              <div className="flex justify-between text-[10px] font-black uppercase text-slate-400">
                <span>First-Pass Yield</span><Activity size={14} className="text-indigo-500" />
              </div>
              <div className={`text-2xl font-black mt-1 ${data.firstPassYieldPercent >= 97 ? 'text-emerald-600' : 'text-amber-600'}`}>
                {data.firstPassYieldPercent.toFixed(1)}%
              </div>
              <div className="text-[11px] font-semibold text-slate-500 mt-0.5">
                {data.totalProducedUnits} good · {data.totalRejectedUnits} rejected
              </div>
            </div>

            <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
              <div className="flex justify-between text-[10px] font-black uppercase text-slate-400">
                <span>Cost of Poor Quality</span><ShieldAlert size={14} className="text-red-500" />
              </div>
              <div className="text-2xl font-black text-red-600 mt-1">{fmtMoney(data.costOfPoorQuality)}</div>
              <div className="text-[11px] font-semibold text-slate-500 mt-0.5">
                Scrap {fmtMoney(data.scrapCost)} · {data.openNcrsCount} open NCRs
              </div>
            </div>

            <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
              <div className="flex justify-between text-[10px] font-black uppercase text-slate-400">
                <span>Book-to-Bill & Backlog</span><TrendingUp size={14} className="text-blue-500" />
              </div>
              <div className={`text-2xl font-black mt-1 ${data.bookToBillRatio >= 1 ? 'text-blue-700' : 'text-amber-600'}`}>
                {data.bookToBillRatio.toFixed(2)}x
              </div>
              <div className="text-[11px] font-semibold text-slate-500 mt-0.5">
                Backlog: {fmtMoney(data.backlogValue)}
              </div>
            </div>

            <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
              <div className="flex justify-between text-[10px] font-black uppercase text-slate-400">
                <span>Supplier OTD & PPM</span><AlertTriangle size={14} className="text-amber-500" />
              </div>
              <div className="text-2xl font-black text-slate-900 mt-1">{data.avgSupplierOtdPercent.toFixed(1)}%</div>
              <div className="text-[11px] font-semibold text-slate-500 mt-0.5">
                Avg {Math.round(data.avgSupplierDefectPpm)} PPM · {data.atRiskSuppliersCount + data.suspendedSuppliersCount} flagged
              </div>
            </div>

            <div className="bg-white rounded-2xl p-5 border border-slate-100 shadow-sm">
              <div className="flex justify-between text-[10px] font-black uppercase text-slate-400">
                <span>Resource Utilisation</span><Cog size={14} className="text-violet-500" />
              </div>
              <div className="text-2xl font-black text-violet-700 mt-1">{data.machineUtilizationPercent.toFixed(1)}%</div>
              <div className="text-[11px] font-semibold text-slate-500 mt-0.5">
                Skill util: {data.skillUtilizationPercent.toFixed(1)}% ({data.busyEmployeesCount}/{data.activeEmployeesCount})
              </div>
            </div>
          </div>

          {/* Secondary Operational Strip: Bookings/Billings, WIP, Tooling Amort, MRO TAT */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="bg-slate-900 text-white rounded-2xl p-4 flex items-center justify-between">
              <div>
                <div className="text-[10px] font-black uppercase text-slate-400">Bookings vs Billings</div>
                <div className="text-sm font-black mt-1">{fmtMoney(data.bookingsValue)} / {fmtMoney(data.billingsValue)}</div>
              </div>
              <DollarSign size={20} className="text-emerald-400" />
            </div>
            <div className="bg-white rounded-2xl p-4 border border-slate-100 flex items-center justify-between">
              <div>
                <div className="text-[10px] font-black uppercase text-slate-400">Active Shop-Floor WIP</div>
                <div className="text-lg font-black text-indigo-700 mt-0.5">{fmtMoney(data.totalWipValue)}</div>
              </div>
              <span className={`text-xs font-black px-2 py-1 rounded-lg ${data.totalCostVariance > 0 ? 'bg-red-50 text-red-600' : 'bg-emerald-50 text-emerald-600'}`}>
                Var: {data.totalCostVariance > 0 ? '+' : ''}{fmtMoney(data.totalCostVariance)}
              </span>
            </div>
            <div className="bg-white rounded-2xl p-4 border border-slate-100 flex items-center justify-between">
              <div>
                <div className="text-[10px] font-black uppercase text-slate-400">Tooling Amortisation</div>
                <div className="text-lg font-black text-slate-900 mt-0.5">{fmtMoney(data.toolingAmortizationCost)}</div>
              </div>
              <span className="text-[11px] font-bold text-slate-400">{data.totalNcrsCount} total NCRs</span>
            </div>
            <div className="bg-white rounded-2xl p-4 border border-slate-100 flex items-center justify-between">
              <div>
                <div className="text-[10px] font-black uppercase text-slate-400">MRO / WO Avg Turnaround</div>
                <div className="text-lg font-black text-slate-900 mt-0.5">{data.mroTurnaroundDays.toFixed(1)} days</div>
              </div>
              <Clock size={18} className="text-slate-400" />
            </div>
          </div>

          {/* Row: Supplier OTD & Defect PPM + Machine & Skill Utilisation */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Supplier Scorecard Trends */}
            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-5 border-b border-slate-100 flex items-center justify-between">
                <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm flex items-center gap-2">
                  <BarChart3 size={16} className="text-amber-500" /> Supplier OTD & Defect PPM Trends
                </h2>
                <span className="text-[11px] font-bold text-slate-400">{data.supplierTrends.length} suppliers evaluated</span>
              </div>
              {data.supplierTrends.length === 0 ? (
                <div className="p-12 text-center text-xs font-bold text-slate-400 uppercase">No supplier scorecard data yet</div>
              ) : (
                <div className="divide-y divide-slate-50 max-h-96 overflow-y-auto">
                  {data.supplierTrends.map(s => (
                    <div key={s.supplierId} className="p-4 space-y-2">
                      <div className="flex items-center justify-between gap-2 text-xs">
                        <div>
                          <span className="font-black text-slate-900">{s.supplierName}</span>
                          <span className="ml-2 text-[10px] font-bold text-slate-400">{s.vendorCode} · {s.totalPosEvaluated} POs</span>
                        </div>
                        <div className="flex items-center gap-2">
                          <span className="text-[11px] font-black text-slate-700">{s.defectPpm} PPM</span>
                          <span className={`text-[10px] font-black px-2 py-0.5 rounded-full ${
                            s.aslSuspended ? 'bg-red-100 text-red-700' :
                            s.aslRiskLevel === 'AT_RISK' ? 'bg-amber-100 text-amber-700' :
                            'bg-emerald-50 text-emerald-700'
                          }`}>
                            {s.aslSuspended ? 'SUSPENDED' : s.aslRiskLevel}
                          </span>
                        </div>
                      </div>
                      <div className="flex items-center gap-2 text-[11px]">
                        <span className="w-16 font-bold text-slate-500">OTD {Number(s.otdPercent).toFixed(0)}%</span>
                        <div className="flex-1 h-2 bg-slate-100 rounded-full overflow-hidden">
                          <div className={`h-full ${Number(s.otdPercent) >= 95 ? 'bg-emerald-500' : Number(s.otdPercent) >= 80 ? 'bg-amber-500' : 'bg-red-500'}`}
                            style={{ width: `${Math.min(100, Number(s.otdPercent))}%` }} />
                        </div>
                        {s.openScars > 0 && <span className="text-[10px] font-black text-red-600">{s.openScars} SCAR</span>}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Machine & Skill Utilisation */}
            <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
              <div className="p-5 border-b border-slate-100 flex items-center justify-between">
                <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm flex items-center gap-2">
                  <HardHat size={16} className="text-violet-600" /> Machine & Skill Utilisation
                </h2>
                <span className="text-[11px] font-bold text-slate-400">
                  {data.machinesBusyCount}/{data.totalMachinesCount} machines busy · {data.machinesOverdueMaintCount} maint overdue
                </span>
              </div>
              <div className="p-5 space-y-5 max-h-96 overflow-y-auto">
                <div className="space-y-2">
                  <div className="text-[10px] font-black uppercase text-slate-400">Machine Capacity Utilisation</div>
                  {data.machineUtilisation.length === 0 ? (
                    <p className="text-xs text-slate-400">No machines matching filter.</p>
                  ) : data.machineUtilisation.map(m => (
                    <div key={m.machineId} className="space-y-1 text-xs">
                      <div className="flex justify-between font-bold">
                        <span className="text-slate-800">{m.machineCode} · {m.machineName} <span className="text-slate-400 font-normal">({m.location || 'Unassigned'})</span></span>
                        <span className="text-violet-700 font-black">{m.utilizationPercent.toFixed(1)}%</span>
                      </div>
                      <div className="w-full h-2 bg-slate-100 rounded-full overflow-hidden">
                        <div className={`h-full ${m.utilizationPercent >= 85 ? 'bg-red-500' : 'bg-violet-600'}`}
                          style={{ width: `${Math.min(100, m.utilizationPercent)}%` }} />
                      </div>
                    </div>
                  ))}
                </div>

                <div className="pt-3 border-t border-slate-100 space-y-2">
                  <div className="text-[10px] font-black uppercase text-slate-400">Certified Skill Coverage & Utilisation</div>
                  {data.skillUtilisation.length === 0 ? (
                    <p className="text-xs text-slate-400">No active employee skill records.</p>
                  ) : data.skillUtilisation.map(sk => (
                    <div key={sk.skillName} className="space-y-1 text-xs">
                      <div className="flex justify-between font-bold">
                        <span className="text-slate-800">{sk.skillName} ({sk.busyEmployees}/{sk.certifiedEmployees} active)</span>
                        <span className="text-indigo-700 font-black">{sk.utilizationPercent.toFixed(1)}%</span>
                      </div>
                      <div className="w-full h-1.5 bg-slate-100 rounded-full overflow-hidden">
                        <div className="h-full bg-indigo-500" style={{ width: `${Math.min(100, sk.utilizationPercent)}%` }} />
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>

          {/* Program Cost, WIP & EVM Performance Table */}
          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
            <div className="p-5 border-b border-slate-100">
              <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Program Delivery, Cost Variance & EVM Rollup</h2>
            </div>
            {data.programBreakdown.length === 0 ? (
              <div className="p-12 text-center text-xs font-bold text-slate-400 uppercase">No program-linked contracts or production orders yet</div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 text-[10px] font-black uppercase text-slate-400 border-b border-slate-100">
                    <tr>
                      <th className="px-4 py-3">Program Code</th>
                      <th className="px-4 py-3">Contract #</th>
                      <th className="px-4 py-3 text-right">Jobs</th>
                      <th className="px-4 py-3 text-right">Contract Value</th>
                      <th className="px-4 py-3 text-right">Backlog</th>
                      <th className="px-4 py-3 text-right">WIP Value</th>
                      <th className="px-4 py-3 text-right">Actual Cost</th>
                      <th className="px-4 py-3 text-right">Variance</th>
                      <th className="px-4 py-3 text-right">CPI / SPI</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-50">
                    {data.programBreakdown.map(p => (
                      <tr key={p.programCode} className="hover:bg-slate-50/70">
                        <td className="px-4 py-3 font-black text-indigo-700">{p.programCode}</td>
                        <td className="px-4 py-3 font-bold text-slate-700">{p.contractNumber || '—'}</td>
                        <td className="px-4 py-3 text-right font-bold">{p.orderCount}</td>
                        <td className="px-4 py-3 text-right font-bold">{fmtMoney(p.contractValue)}</td>
                        <td className="px-4 py-3 text-right font-bold text-blue-700">{fmtMoney(p.backlogValue)}</td>
                        <td className="px-4 py-3 text-right font-bold text-indigo-700">{fmtMoney(p.wipValue)}</td>
                        <td className="px-4 py-3 text-right font-black text-slate-900">{fmtMoney(p.actualCost)}</td>
                        <td className={`px-4 py-3 text-right font-black ${p.costVariance > 0 ? 'text-red-600' : 'text-emerald-600'}`}>
                          {p.costVariance > 0 ? '+' : ''}{fmtMoney(p.costVariance)}
                        </td>
                        <td className="px-4 py-3 text-right font-black">
                          {Number(p.cpi).toFixed(2)} / {Number(p.spi).toFixed(2)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
};

export default AerospaceKpiDashboard;
