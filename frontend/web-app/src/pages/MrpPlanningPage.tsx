import React, { useEffect, useState } from 'react';
import {
  Play, RefreshCw, Plus, Trash2, AlertTriangle, CheckCircle2,
  Calendar, ArrowRightCircle, Layers, TrendingUp, XCircle
} from 'lucide-react';
import toast from 'react-hot-toast';
import api from '../api/axios';
import { ApiResponse, Part, DemandForecast, MrpRun, MrpPlannedOrder } from '../types/inventory';
import { apiErrorMessage } from '../utils/apiError';

const MrpPlanningPage: React.FC = () => {
  const [tab, setTab] = useState<'workbench' | 'forecasts'>('workbench');
  const [parts, setParts] = useState<Part[]>([]);
  const [runs, setRuns] = useState<MrpRun[]>([]);
  const [selectedRun, setSelectedRun] = useState<MrpRun | null>(null);
  const [forecasts, setForecasts] = useState<DemandForecast[]>([]);
  const [running, setRunning] = useState(false);
  const [busyOrderId, setBusyOrderId] = useState<number | null>(null);

  // Run options
  const [horizonDays, setHorizonDays] = useState(90);
  const [bomType, setBomType] = useState<'MBOM' | 'EBOM'>('MBOM');
  const [includeForecasts, setIncludeForecasts] = useState(true);
  const [includeDraftSalesOrders, setIncludeDraftSalesOrders] = useState(false);

  // Forecast create form
  const [forecastForm, setForecastForm] = useState({
    partId: '' as number | '',
    periodDate: new Date().toISOString().slice(0, 10),
    forecastQuantity: 10,
    notes: '',
  });
  const [savingForecast, setSavingForecast] = useState(false);

  const fetchAll = async () => {
    try {
      const [partsRes, runsRes, fRes] = await Promise.all([
        api.get<ApiResponse<Part[]>>('/inventory'),
        api.get<ApiResponse<MrpRun[]>>('/inventory/mrp/runs'),
        api.get<ApiResponse<DemandForecast[]>>('/inventory/mrp/forecasts'),
      ]);
      setParts(partsRes.data.data || []);
      const rList = runsRes.data.data || [];
      setRuns(rList);
      if (rList.length > 0 && !selectedRun) {
        setSelectedRun(rList[0]);
      } else if (selectedRun) {
        const refreshed = rList.find(r => r.id === selectedRun.id);
        if (refreshed) setSelectedRun(refreshed);
      }
      setForecasts(fRes.data.data || []);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to load MRP data.'));
    }
  };

  useEffect(() => {
    fetchAll();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleRunMrp = async () => {
    setRunning(true);
    try {
      const res = await api.post<ApiResponse<MrpRun>>('/inventory/mrp/run', {
        horizonDays,
        bomType,
        includeForecasts,
        includeDraftSalesOrders,
      });
      const newRun = res.data.data;
      setSelectedRun(newRun);
      setRuns(prev => [newRun, ...prev.filter(r => r.id !== newRun.id)]);
      toast.success(`${newRun.runNumber} completed: ${newRun.totalShortages} planned action(s) generated.`);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to run MRP explosion.'));
    } finally {
      setRunning(false);
    }
  };

  const handleConvert = async (order: MrpPlannedOrder) => {
    setBusyOrderId(order.id);
    try {
      const res = await api.post<ApiResponse<MrpPlannedOrder>>(`/inventory/mrp/planned-orders/${order.id}/convert`);
      const updated = res.data.data;
      toast.success(`Converted ${order.plannedOrderNumber} → ${updated.convertedRef}`);
      setSelectedRun(prev => prev ? {
        ...prev,
        plannedOrders: prev.plannedOrders.map(p => p.id === updated.id ? updated : p),
      } : prev);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to convert planned order.'));
    } finally {
      setBusyOrderId(null);
    }
  };

  const handleDismiss = async (order: MrpPlannedOrder) => {
    setBusyOrderId(order.id);
    try {
      const res = await api.post<ApiResponse<MrpPlannedOrder>>(`/inventory/mrp/planned-orders/${order.id}/dismiss`);
      const updated = res.data.data;
      setSelectedRun(prev => prev ? {
        ...prev,
        plannedOrders: prev.plannedOrders.map(p => p.id === updated.id ? updated : p),
      } : prev);
      toast.success(`${order.plannedOrderNumber} dismissed.`);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to dismiss planned order.'));
    } finally {
      setBusyOrderId(null);
    }
  };

  const handleCreateForecast = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!forecastForm.partId) {
      toast.error('Select a part.');
      return;
    }
    setSavingForecast(true);
    try {
      await api.post('/inventory/mrp/forecasts', {
        partId: Number(forecastForm.partId),
        periodDate: forecastForm.periodDate,
        forecastQuantity: Number(forecastForm.forecastQuantity),
        notes: forecastForm.notes.trim() || undefined,
      });
      toast.success('Demand forecast added.');
      setForecastForm({ ...forecastForm, partId: '', notes: '' });
      fetchAll();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to add forecast.'));
    } finally {
      setSavingForecast(false);
    }
  };

  const handleCancelForecast = async (id: number) => {
    try {
      await api.delete(`/inventory/mrp/forecasts/${id}`);
      toast.success('Forecast cancelled.');
      fetchAll();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to cancel forecast.'));
    }
  };

  const planned = selectedRun?.plannedOrders || [];
  const buyCount = planned.filter(p => p.actionType === 'PURCHASE_REQUISITION').length;
  const makeCount = planned.filter(p => p.actionType === 'PRODUCTION_ORDER').length;
  const lateCount = planned.filter(p => p.lateFlag && p.status === 'PLANNED').length;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap justify-between items-center gap-4">
        <div>
          <h1 className="text-2xl font-black text-slate-900 tracking-tight flex items-center gap-2">
            <Layers className="text-indigo-600" size={24} /> MRP Explosion &amp; Demand Planning
          </h1>
          <p className="text-sm text-slate-500 font-medium mt-0.5">
            Gross-to-net material requirements across Sales Orders, Forecasts, Safety Stock, On-Hand, Open POs, WIP &amp; BOM Lead Times
          </p>
        </div>
        <div className="flex gap-2 items-center">
          <div className="flex bg-slate-100 p-1 rounded-xl">
            <button onClick={() => setTab('workbench')}
              className={`px-3 py-1.5 text-xs font-black rounded-lg transition-all ${tab === 'workbench' ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-500'}`}>
              MRP Workbench
            </button>
            <button onClick={() => setTab('forecasts')}
              className={`px-3 py-1.5 text-xs font-black rounded-lg transition-all flex items-center gap-1.5 ${tab === 'forecasts' ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-500'}`}>
              <TrendingUp size={13} /> Demand Forecasts ({forecasts.filter(f => f.status === 'ACTIVE').length})
            </button>
          </div>
          <button onClick={fetchAll} className="p-2 text-slate-400 hover:text-slate-700 hover:bg-slate-100 rounded-xl">
            <RefreshCw size={18} />
          </button>
        </div>
      </div>

      {tab === 'workbench' ? (
        <div className="space-y-5">
          {/* Controls bar */}
          <div className="bg-white rounded-2xl border border-slate-200 p-5 shadow-sm flex flex-wrap items-end justify-between gap-4">
            <div className="flex flex-wrap items-end gap-4">
              <div>
                <label className="text-[10px] font-black text-slate-500 uppercase block mb-1">Planning Horizon</label>
                <select value={horizonDays} onChange={e => setHorizonDays(Number(e.target.value))}
                  className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                  <option value={30}>Next 30 Days</option>
                  <option value={60}>Next 60 Days</option>
                  <option value={90}>Next 90 Days</option>
                  <option value={180}>Next 180 Days</option>
                  <option value={365}>Next 365 Days</option>
                </select>
              </div>
              <div>
                <label className="text-[10px] font-black text-slate-500 uppercase block mb-1">Preferred BOM</label>
                <select value={bomType} onChange={e => setBomType(e.target.value as any)}
                  className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                  <option value="MBOM">mBOM (Manufacturing)</option>
                  <option value="EBOM">eBOM (Engineering)</option>
                </select>
              </div>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-700 pb-2 cursor-pointer">
                <input type="checkbox" checked={includeForecasts} onChange={e => setIncludeForecasts(e.target.checked)} />
                Include Forecasts
              </label>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-700 pb-2 cursor-pointer">
                <input type="checkbox" checked={includeDraftSalesOrders} onChange={e => setIncludeDraftSalesOrders(e.target.checked)} />
                Include Draft Sales Orders
              </label>
            </div>
            <div className="flex items-center gap-3">
              {runs.length > 0 && (
                <select value={selectedRun?.id || ''} onChange={e => setSelectedRun(runs.find(r => r.id === Number(e.target.value)) || null)}
                  className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-mono font-bold">
                  {runs.map(r => (
                    <option key={r.id} value={r.id}>
                      {r.runNumber} · {new Date(r.executedAt).toLocaleString()} ({r.totalShortages} shortages)
                    </option>
                  ))}
                </select>
              )}
              <button onClick={handleRunMrp} disabled={running}
                className="flex items-center gap-2 px-5 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-black rounded-xl shadow-lg shadow-indigo-600/20 disabled:opacity-50">
                <Play size={14} /> {running ? 'Running MRP...' : 'Run MRP Explosion'}
              </button>
            </div>
          </div>

          {selectedRun && (
            <>
              {selectedRun.warnings && (
                <div className="p-3 bg-amber-50 border border-amber-200 rounded-xl text-xs text-amber-800 flex items-center gap-2">
                  <AlertTriangle size={15} className="shrink-0" />
                  <span><b>Partial feed warning:</b> {selectedRun.warnings}</span>
                </div>
              )}

              {/* Summary KPIs */}
              <div className="grid grid-cols-2 md:grid-cols-5 gap-4">
                <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Parts Evaluated</p>
                  <p className="text-2xl font-black text-slate-900 mt-1">{selectedRun.totalPartsEvaluated}</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Planned Orders</p>
                  <p className="text-2xl font-black text-indigo-600 mt-1">{selectedRun.totalShortages}</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Buy Suggestions (PR)</p>
                  <p className="text-2xl font-black text-blue-600 mt-1">{buyCount}</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Make Suggestions (Prod)</p>
                  <p className="text-2xl font-black text-emerald-600 mt-1">{makeCount}</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Expedite / Past Due</p>
                  <p className={`text-2xl font-black mt-1 ${lateCount > 0 ? 'text-red-600' : 'text-slate-400'}`}>{lateCount}</p>
                </div>
              </div>

              {/* Planned Orders table */}
              <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 font-bold uppercase tracking-wider text-[10px]">
                      <tr>
                        <th className="px-4 py-3">Planned Order</th>
                        <th className="px-4 py-3">Part / BOM Level</th>
                        <th className="px-4 py-3 text-right">Gross</th>
                        <th className="px-4 py-3 text-right">Safety</th>
                        <th className="px-4 py-3 text-right">On Hand</th>
                        <th className="px-4 py-3 text-right">Open PO / WIP</th>
                        <th className="px-4 py-3 text-right">Net Shortage</th>
                        <th className="px-4 py-3">Schedule (Release → Need)</th>
                        <th className="px-4 py-3 text-right">Action</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {planned.map(o => (
                        <tr key={o.id} className={`hover:bg-slate-50/70 ${o.lateFlag && o.status === 'PLANNED' ? 'bg-red-50/30' : ''}`}>
                          <td className="px-4 py-3">
                            <div className="font-mono font-black text-slate-900">{o.plannedOrderNumber}</div>
                            <span className={`inline-block mt-0.5 px-1.5 py-0.5 rounded text-[9px] font-black border ${
                              o.actionType === 'PURCHASE_REQUISITION'
                                ? 'bg-blue-50 text-blue-700 border-blue-200'
                                : 'bg-emerald-50 text-emerald-700 border-emerald-200'
                            }`}>
                              {o.actionType === 'PURCHASE_REQUISITION' ? 'BUY · PR' : 'MAKE · PROD'}
                            </span>
                          </td>
                          <td className="px-4 py-3">
                            <div className="flex items-center gap-1.5 font-bold text-slate-900">
                              <span className="px-1.5 py-0.5 rounded bg-slate-100 font-mono text-[10px] text-slate-600">L{o.bomLevel}</span>
                              <span>{o.skuCode}</span>
                            </div>
                            <div className="text-slate-600">{o.partName}</div>
                            {o.demandSources && (
                              <div className="text-[10px] text-slate-400 truncate max-w-xs" title={o.demandSources}>{o.demandSources}</div>
                            )}
                          </td>
                          <td className="px-4 py-3 text-right font-mono">{o.grossRequirement}</td>
                          <td className="px-4 py-3 text-right font-mono text-slate-500">{o.safetyStock}</td>
                          <td className="px-4 py-3 text-right font-mono text-emerald-700 font-bold">{o.onHandStock}</td>
                          <td className="px-4 py-3 text-right font-mono text-slate-600">
                            {o.openPoSupply} / {o.openProductionSupply}
                          </td>
                          <td className="px-4 py-3 text-right font-mono font-black text-indigo-700 text-sm">{o.netRequirement}</td>
                          <td className="px-4 py-3">
                            <div className="flex items-center gap-1 font-mono">
                              <Calendar size={11} className="text-slate-400" />
                              <span className={o.lateFlag ? 'text-red-600 font-black' : 'text-slate-700 font-bold'}>
                                {o.suggestedReleaseDate}
                              </span>
                              <span className="text-slate-400">→</span>
                              <span>{o.requiredDate}</span>
                            </div>
                            <div className="text-[10px] text-slate-400">
                              Lead {o.leadTimeDays}d
                              {o.lateFlag && o.status === 'PLANNED' && (
                                <span className="ml-1.5 px-1.5 py-0.5 rounded bg-red-600 text-white font-black text-[9px]">EXPEDITE</span>
                              )}
                            </div>
                          </td>
                          <td className="px-4 py-3 text-right">
                            {o.status === 'CONVERTED' ? (
                              <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200 font-mono font-bold text-[10px]">
                                <CheckCircle2 size={11} /> {o.convertedRef}
                              </span>
                            ) : o.status === 'DISMISSED' ? (
                              <span className="text-[10px] font-bold text-slate-400 uppercase">Dismissed</span>
                            ) : (
                              <div className="flex justify-end gap-1.5">
                                <button disabled={busyOrderId === o.id} onClick={() => handleConvert(o)}
                                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-indigo-600 hover:bg-indigo-700 text-white font-bold rounded-lg text-[10px] disabled:opacity-50">
                                  <ArrowRightCircle size={12} />
                                  {o.actionType === 'PURCHASE_REQUISITION' ? 'Create PR' : 'Create Prod Order'}
                                </button>
                                <button disabled={busyOrderId === o.id} onClick={() => handleDismiss(o)} title="Dismiss"
                                  className="p-1.5 text-slate-400 hover:text-red-600 rounded-lg">
                                  <XCircle size={14} />
                                </button>
                              </div>
                            )}
                          </td>
                        </tr>
                      ))}
                      {planned.length === 0 && (
                        <tr>
                          <td colSpan={9} className="px-6 py-10 text-center text-emerald-700 font-bold">
                            No net material shortages detected in the {selectedRun.horizonDays}-day horizon.
                          </td>
                        </tr>
                      )}
                    </tbody>
                  </table>
                </div>
              </div>
            </>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <form onSubmit={handleCreateForecast} className="bg-white rounded-2xl border border-slate-200 p-5 shadow-sm space-y-4 h-fit">
            <h2 className="text-sm font-black text-slate-900 uppercase tracking-wider flex items-center gap-2">
              <Plus size={16} className="text-indigo-600" /> Add Demand Forecast
            </h2>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Part *</label>
              <select required value={forecastForm.partId}
                onChange={e => setForecastForm({ ...forecastForm, partId: e.target.value ? Number(e.target.value) : '' })}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                <option value="">Select part...</option>
                {parts.map(p => (
                  <option key={p.id} value={p.id}>{p.serialNumber} · {p.name}</option>
                ))}
              </select>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Need By Date *</label>
                <input required type="date" value={forecastForm.periodDate}
                  onChange={e => setForecastForm({ ...forecastForm, periodDate: e.target.value })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Quantity *</label>
                <input required type="number" min={1} value={forecastForm.forecastQuantity}
                  onChange={e => setForecastForm({ ...forecastForm, forecastQuantity: Number(e.target.value) || 1 })}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold" />
              </div>
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase block mb-1">Program / Notes</label>
              <input value={forecastForm.notes} placeholder="e.g. Q1 Flight Test Spares"
                onChange={e => setForecastForm({ ...forecastForm, notes: e.target.value })}
                className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs" />
            </div>
            <button type="submit" disabled={savingForecast}
              className="w-full py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white font-black text-xs rounded-xl disabled:opacity-50">
              {savingForecast ? 'Saving...' : 'Save Demand Forecast'}
            </button>
          </form>

          <div className="lg:col-span-2 bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 font-bold uppercase text-[10px]">
                <tr>
                  <th className="px-4 py-3">Part</th>
                  <th className="px-4 py-3">Period Date</th>
                  <th className="px-4 py-3 text-right">Qty</th>
                  <th className="px-4 py-3">Notes</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {forecasts.map(f => (
                  <tr key={f.id}>
                    <td className="px-4 py-3 font-bold text-slate-800">{f.skuCode} · {f.partName}</td>
                    <td className="px-4 py-3 font-mono">{f.periodDate}</td>
                    <td className="px-4 py-3 text-right font-mono font-bold">{f.forecastQuantity}</td>
                    <td className="px-4 py-3 text-slate-500">{f.notes || '—'}</td>
                    <td className="px-4 py-3">
                      <span className={`px-2 py-0.5 rounded-full text-[10px] font-black border ${
                        f.status === 'ACTIVE' ? 'bg-emerald-50 text-emerald-700 border-emerald-200' : 'bg-slate-100 text-slate-400 border-slate-200'
                      }`}>{f.status}</span>
                    </td>
                    <td className="px-4 py-3 text-right">
                      {f.status === 'ACTIVE' && (
                        <button onClick={() => handleCancelForecast(f.id)} title="Cancel forecast"
                          className="p-1.5 text-slate-400 hover:text-red-600 rounded-lg">
                          <Trash2 size={14} />
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
                {forecasts.length === 0 && (
                  <tr>
                    <td colSpan={6} className="px-6 py-8 text-center text-slate-400">No demand forecasts entered yet.</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};

export default MrpPlanningPage;
