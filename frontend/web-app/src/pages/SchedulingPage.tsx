import React, { useEffect, useState } from 'react';
import productionResourceApi from '../api/productionResourceAxios';
import productionApi from '../api/productionAxios';
import toast from 'react-hot-toast';
import { CalendarClock, Loader2, CheckCircle2, Plus, X, RefreshCw, Link2, BarChart3, Play, AlertTriangle, Trash2 } from 'lucide-react';
import { ApiResponse } from '../types/inventory';
import {
  Machine, Employee, Skill, MachineReservation, MachineReservationRequest,
  EmployeeReservation, EmployeeReservationRequest,
} from '../types/productionResource';
import { ProductionOrder, RoutingTemplate, GanttScheduleResponse, GanttTask } from '../types/production';
import { apiErrorMessage } from '../utils/apiError';
import { useAuth } from '../context/AuthContext';
import { hasAnyRole } from '../utils/permissions';

// No calendar/date library exists anywhere in this frontend today (checked
// package.json). Pulling one in (FullCalendar, react-big-calendar, etc.) is a bigger
// dependency decision than this pass should make unilaterally, and a real drag/drop
// grid isn't needed to satisfy the actual requirement: see existing reservations for
// a resource, create a new one, see conflicts, cancel one. A chronological list
// grouped by day does that with zero new dependencies — same "reuse what's here"
// principle applied to Machine/Employee/Tooling's own list+detail pages.
const CAN_WRITE = ['PRODUCTION_SUPERVISOR', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];

type ResourceType = 'MACHINE' | 'EMPLOYEE';

const emptyMachineForm = (createdBy: string): MachineReservationRequest => ({
  machineId: 0, reservedFrom: '', reservedTo: '', productionOrderId: undefined, createdBy,
});
const emptyEmployeeForm = (createdBy: string): EmployeeReservationRequest => ({
  employeeId: 0, reservedFrom: '', reservedTo: '', productionOrderId: undefined, createdBy,
});

const statusStyle = (status: string) =>
  status === 'ACTIVE' ? 'bg-emerald-50 text-emerald-700 border-emerald-200' : 'bg-slate-100 text-slate-400 border-slate-200';

const fmt = (iso: string) => new Date(iso).toLocaleString(undefined, {
  weekday: 'short', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
});

const SchedulingPage = () => {
  const { user } = useAuth();
  const canWrite = hasAnyRole(user?.roles, CAN_WRITE);
  const createdBy = user?.username || user?.email || 'unknown';

  const [resourceType, setResourceType] = useState<ResourceType>('MACHINE');
  const [machines, setMachines] = useState<Machine[]>([]);
  const [employees, setEmployees] = useState<Employee[]>([]);
  const [skills, setSkills] = useState<Skill[]>([]);
  const [selectedResourceId, setSelectedResourceId] = useState<number>(0);

  const [machineReservations, setMachineReservations] = useState<MachineReservation[]>([]);
  const [employeeReservations, setEmployeeReservations] = useState<EmployeeReservation[]>([]);
  const [loading, setLoading] = useState(false);
  const [showForm, setShowForm] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  const [machineForm, setMachineForm] = useState<MachineReservationRequest>(emptyMachineForm(createdBy));
  const [employeeForm, setEmployeeForm] = useState<EmployeeReservationRequest>(emptyEmployeeForm(createdBy));

  // Employee-reservation-only: linking to a real Production Order + one of its PENDING
  // stages auto-fills requiredSkillId/minimumSkillLevel from that stage's routing
  // operation, instead of leaving the planner to type the skill in manually (which was
  // the flagged gap — the qualification check itself lives entirely in
  // EmployeeReservationServiceImpl.validateEmployeeEligible and is unchanged by this).
  const [linkOrderInput, setLinkOrderInput] = useState('');
  const [linkedOrder, setLinkedOrder] = useState<ProductionOrder | null>(null);
  const [loadingOrder, setLoadingOrder] = useState(false);
  const [selectedStageId, setSelectedStageId] = useState<number>(0);
  const [resolvingStage, setResolvingStage] = useState(false);

  // Step 6B: Work-Centre Gantt & Finite-Capacity Auto-Scheduler
  const [viewMode, setViewMode] = useState<'gantt' | 'manual'>('gantt');
  const [ganttDays, setGanttDays] = useState<number>(14);
  const [reserveMachines, setReserveMachines] = useState<boolean>(true);
  const [respectHours, setRespectHours] = useState<boolean>(true);
  const [gantt, setGantt] = useState<GanttScheduleResponse | null>(null);
  const [ganttLoading, setGanttLoading] = useState(false);
  const [autoScheduling, setAutoScheduling] = useState(false);
  const [selectedTask, setSelectedTask] = useState<GanttTask | null>(null);

  const fetchGantt = async (days = ganttDays) => {
    setGanttLoading(true);
    try {
      const from = new Date().toISOString().slice(0, 10);
      const toDate = new Date();
      toDate.setDate(toDate.getDate() + days - 1);
      const to = toDate.toISOString().slice(0, 10);
      const res = await productionApi.get<ApiResponse<GanttScheduleResponse>>('/production/schedule/gantt', {
        params: { from, to },
      });
      setGantt(res.data.data);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to load Gantt schedule.'));
    } finally {
      setGanttLoading(false);
    }
  };

  useEffect(() => {
    fetchGantt(ganttDays);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ganttDays]);

  const handleAutoSchedule = async () => {
    setAutoScheduling(true);
    try {
      const res = await productionApi.post<ApiResponse<GanttScheduleResponse>>('/production/schedule/auto', {
        respectWorkingHours: respectHours,
        reserveMachines,
      });
      setGantt(res.data.data);
      toast.success(`Finite schedule computed: ${res.data.data.totalScheduledStages} operation stage(s) scheduled.`);
      fetchReservations();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Auto-scheduling failed.'));
    } finally {
      setAutoScheduling(false);
    }
  };

  const handleClearOrderSchedule = async (orderId: number, poNumber: string) => {
    if (!window.confirm(`Clear scheduled time slots and machine reservations for ${poNumber}?`)) return;
    try {
      await productionApi.post(`/production/schedule/clear/${orderId}`);
      toast.success(`Cleared schedule for ${poNumber}.`);
      setSelectedTask(null);
      fetchGantt(ganttDays);
      fetchReservations();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to clear schedule.'));
    }
  };

  useEffect(() => {
    productionResourceApi.get<ApiResponse<Machine[]>>('/resources/machines')
      .then(res => setMachines(res.data.data.filter(m => m.status === 'ACTIVE'))).catch(() => {});
    productionResourceApi.get<ApiResponse<Employee[]>>('/resources/employees')
      .then(res => setEmployees(res.data.data.filter(e => e.status === 'ACTIVE'))).catch(() => {});
    productionResourceApi.get<ApiResponse<Skill[]>>('/resources/skills')
      .then(res => setSkills(res.data.data)).catch(() => {});
  }, []);

  const fetchReservations = async () => {
    if (!selectedResourceId) { setMachineReservations([]); setEmployeeReservations([]); return; }
    setLoading(true);
    try {
      if (resourceType === 'MACHINE') {
        const res = await productionResourceApi.get<ApiResponse<MachineReservation[]>>('/resources/machine-reservations', {
          params: { machineId: selectedResourceId },
        });
        setMachineReservations(res.data.data);
      } else {
        const res = await productionResourceApi.get<ApiResponse<EmployeeReservation[]>>('/resources/employee-reservations', {
          params: { employeeId: selectedResourceId },
        });
        setEmployeeReservations(res.data.data);
      }
    } catch {
      toast.error('Failed to fetch reservations.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchReservations(); }, [resourceType, selectedResourceId]); // eslint-disable-line react-hooks/exhaustive-deps

  const fetchLinkedOrder = async () => {
    if (!linkOrderInput.trim()) return;
    setLoadingOrder(true);
    setLinkedOrder(null);
    setSelectedStageId(0);
    try {
      const res = await productionApi.get<ApiResponse<ProductionOrder>>(`/production/${linkOrderInput.trim()}`);
      setLinkedOrder(res.data.data);
    } catch {
      toast.error('Could not find that production order.');
    } finally {
      setLoadingOrder(false);
    }
  };

  // Resolves the chosen stage's routing operation (via the part's routing template)
  // and auto-fills the reservation's skill requirement — the planner can still see
  // and override the result before submitting, this is just a convenience default.
  const handleStageSelect = async (stageId: number) => {
    setSelectedStageId(stageId);
    if (!linkedOrder || !stageId) return;
    const stage = linkedOrder.stageLogs.find(s => s.id === stageId);
    const material = stage ? linkedOrder.materials.find(m => m.id === stage.productionMaterialId) : null;
    if (!stage?.routingOperationId || !material?.partNumber) {
      setEmployeeForm(prev => ({ ...prev, productionOrderId: linkedOrder.id }));
      return;
    }
    setResolvingStage(true);
    try {
      const res = await productionApi.get<ApiResponse<RoutingTemplate[]>>('/production/routing-templates', {
        params: { partNumber: material.partNumber },
      });
      const template = res.data.data[0];
      const op = template?.operations.find(o => o.id === stage.routingOperationId);
      setEmployeeForm(prev => ({
        ...prev,
        productionOrderId: linkedOrder.id,
        requiredSkillId: op?.requiredSkillId ?? undefined,
        minimumSkillLevel: op?.minimumSkillLevel ?? undefined,
      }));
      if (op?.requiredSkillId) {
        toast.success(`Auto-filled required skill (${op.requiredSkillName}, level ${op.minimumSkillLevel ?? 1}+) from "${stage.stageName}".`);
      }
    } catch {
      toast.error('Could not resolve this stage\'s routing requirement — you can still enter it manually below.');
    } finally {
      setResolvingStage(false);
    }
  };

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    try {
      if (resourceType === 'MACHINE') {
        if (!machineForm.machineId || !machineForm.reservedFrom || !machineForm.reservedTo) {
          toast.error('Machine, start, and end are required.'); setSubmitting(false); return;
        }
        await toast.promise(
          productionResourceApi.post('/resources/machine-reservations', { ...machineForm, createdBy }),
          {
            loading: 'Creating reservation...',
            success: 'Machine reserved.',
            error: (err) => err.response?.data?.message || 'Failed to create reservation.',
          }
        );
        setMachineForm(emptyMachineForm(createdBy));
      } else {
        if (!employeeForm.employeeId || !employeeForm.reservedFrom || !employeeForm.reservedTo) {
          toast.error('Employee, start, and end are required.'); setSubmitting(false); return;
        }
        await toast.promise(
          productionResourceApi.post('/resources/employee-reservations', { ...employeeForm, createdBy }),
          {
            loading: 'Creating reservation...',
            success: 'Employee reserved.',
            error: (err) => err.response?.data?.message || 'Failed to create reservation.',
          }
        );
        setEmployeeForm(emptyEmployeeForm(createdBy));
        setLinkOrderInput(''); setLinkedOrder(null); setSelectedStageId(0);
      }
      setShowForm(false);
      await fetchReservations();
    } catch {
      // toast.promise handles display — conflicts surface here with the exact
      // overlapping window, straight from MachineReservationServiceImpl/
      // EmployeeReservationServiceImpl's rejectIfOverlapping message.
    } finally {
      setSubmitting(false);
    }
  };

  const handleCancel = async (id: number) => {
    const path = resourceType === 'MACHINE' ? '/resources/machine-reservations' : '/resources/employee-reservations';
    try {
      await toast.promise(
        productionResourceApi.delete(`${path}/${id}`),
        { loading: 'Cancelling...', success: 'Reservation cancelled', error: (err) => err.response?.data?.message || 'Failed to cancel' }
      );
      await fetchReservations();
    } catch {}
  };

  const reservations = resourceType === 'MACHINE' ? machineReservations : employeeReservations;

  return (
    <div className="space-y-6 animate-in fade-in duration-500">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-blue-600 rounded-2xl text-white">
            <CalendarClock size={24} />
          </div>
          <div>
            <h1 className="text-2xl font-black text-slate-900 tracking-tight">Finite-Capacity Scheduling &amp; Gantt</h1>
            <p className="text-slate-500 text-sm font-medium">
              Routing-driven Work-Centre Gantt chart, zero-overlap machine slot locking, and manual reservations.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <div className="flex bg-slate-100 p-1 rounded-xl">
            <button onClick={() => setViewMode('gantt')}
              className={`px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center gap-1.5 ${
                viewMode === 'gantt' ? 'bg-white shadow-sm text-blue-600' : 'text-slate-500'
              }`}>
              <BarChart3 size={14} /> Work-Centre Gantt
            </button>
            <button onClick={() => setViewMode('manual')}
              className={`px-3 py-1.5 rounded-lg text-xs font-black transition ${
                viewMode === 'manual' ? 'bg-white shadow-sm text-blue-600' : 'text-slate-500'
              }`}>
              Manual Reservations
            </button>
          </div>
          <button onClick={() => viewMode === 'gantt' ? fetchGantt(ganttDays) : fetchReservations()}
            className="flex items-center gap-2 px-3 py-2 text-slate-500 hover:bg-slate-100 rounded-xl text-sm font-bold">
            <RefreshCw size={14} /> Refresh
          </button>
        </div>
      </div>

      {viewMode === 'gantt' ? (
        <div className="space-y-5">
          {/* Auto-schedule toolbar */}
          <div className="bg-white rounded-3xl shadow-sm border border-slate-100 p-5 flex flex-wrap items-center justify-between gap-4">
            <div className="flex flex-wrap items-center gap-4">
              <div>
                <label className="text-[10px] font-black text-slate-400 uppercase block mb-1">Gantt Window</label>
                <select value={ganttDays} onChange={e => setGanttDays(Number(e.target.value))}
                  className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-bold">
                  <option value={7}>Next 7 Days</option>
                  <option value={14}>Next 14 Days</option>
                  <option value={30}>Next 30 Days</option>
                </select>
              </div>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer pt-3">
                <input type="checkbox" checked={respectHours} onChange={e => setRespectHours(e.target.checked)} />
                Shift Hours (08:00–17:00, Mon–Sat)
              </label>
              <label className="flex items-center gap-2 text-xs font-bold text-slate-700 cursor-pointer pt-3">
                <input type="checkbox" checked={reserveMachines} onChange={e => setReserveMachines(e.target.checked)} />
                Lock Machine Reservations
              </label>
            </div>
            {canWrite && (
              <button onClick={handleAutoSchedule} disabled={autoScheduling}
                className="flex items-center gap-2 px-5 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-black rounded-xl shadow-lg shadow-indigo-600/20 disabled:opacity-50">
                {autoScheduling ? <Loader2 size={14} className="animate-spin" /> : <Play size={14} />}
                {autoScheduling ? 'Scheduling...' : 'Auto-Schedule Open Orders'}
              </button>
            )}
          </div>

          {gantt?.warnings && gantt.warnings.length > 0 && (
            <div className="p-3 bg-amber-50 border border-amber-200 rounded-2xl text-xs text-amber-800 space-y-1">
              {gantt.warnings.map((w, idx) => (
                <div key={idx} className="flex items-center gap-2">
                  <AlertTriangle size={13} className="shrink-0" /> <span>{w}</span>
                </div>
              ))}
            </div>
          )}

          {gantt && (
            <>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
                <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Scheduled Stages</p>
                  <p className="text-2xl font-black text-slate-900 mt-1">{gantt.totalScheduledStages}</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Work Centres</p>
                  <p className="text-2xl font-black text-blue-600 mt-1">{gantt.machineLanes.length}</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Peak Utilization</p>
                  <p className="text-2xl font-black text-indigo-600 mt-1">{gantt.peakUtilizationPercent}%</p>
                </div>
                <div className="bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
                  <p className="text-[10px] font-black text-slate-400 uppercase">Late vs Order Due</p>
                  <p className={`text-2xl font-black mt-1 ${gantt.lateStagesCount > 0 ? 'text-red-600' : 'text-emerald-600'}`}>
                    {gantt.lateStagesCount}
                  </p>
                </div>
              </div>

              {/* Timeline Gantt Board */}
              {(() => {
                const startMs = new Date(`${gantt.windowStart}T00:00:00`).getTime();
                const endMs = new Date(`${gantt.windowEnd}T23:59:59`).getTime();
                const totalSpan = Math.max(1, endMs - startMs);
                const dayHeaders: string[] = [];
                for (let d = new Date(`${gantt.windowStart}T00:00:00`); d.getTime() <= endMs; d.setDate(d.getDate() + 1)) {
                  dayHeaders.push(d.toLocaleDateString(undefined, { month: 'short', day: 'numeric' }));
                }
                const nowPct = ((Date.now() - startMs) / totalSpan) * 100;

                return (
                  <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
                    <div className="p-5 border-b border-slate-100 flex items-center justify-between">
                      <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">
                        Work-Centre Gantt Timeline ({gantt.windowStart} → {gantt.windowEnd})
                      </h2>
                      <div className="flex items-center gap-3 text-[10px] font-bold">
                        <span className="flex items-center gap-1"><span className="w-2.5 h-2.5 rounded bg-indigo-600 inline-block" /> Reserved / Locked</span>
                        <span className="flex items-center gap-1"><span className="w-2.5 h-2.5 rounded bg-red-600 inline-block" /> Past Due Date</span>
                        <span className="flex items-center gap-1"><span className="w-2.5 h-2.5 rounded bg-emerald-600 inline-block" /> Completed</span>
                      </div>
                    </div>
                    {ganttLoading ? (
                      <div className="p-16 text-center"><Loader2 className="animate-spin text-blue-500 mx-auto" size={28} /></div>
                    ) : gantt.machineLanes.length === 0 ? (
                      <div className="p-12 text-center text-slate-400 text-xs font-bold">No active machines registered.</div>
                    ) : (
                      <div className="overflow-x-auto">
                        <div className="min-w-[900px]">
                          {/* Header row */}
                          <div className="flex border-b border-slate-200 bg-slate-50 text-[10px] font-black text-slate-500 uppercase">
                            <div className="w-60 shrink-0 px-4 py-2.5 border-r border-slate-200">Work Centre / Load</div>
                            <div className="flex-1 grid" style={{ gridTemplateColumns: `repeat(${dayHeaders.length}, minmax(0, 1fr))` }}>
                              {dayHeaders.map((label, idx) => (
                                <div key={idx} className="px-1 py-2.5 text-center border-r border-slate-100 truncate">{label}</div>
                              ))}
                            </div>
                          </div>

                          {/* Machine Lanes */}
                          {gantt.machineLanes.map(lane => (
                            <div key={lane.machineId} className="flex border-b border-slate-100 hover:bg-slate-50/40">
                              <div className="w-60 shrink-0 px-4 py-3 border-r border-slate-200 space-y-1">
                                <div className="font-mono font-black text-xs text-slate-900">{lane.machineCode}</div>
                                <div className="text-[11px] text-slate-600 truncate">{lane.machineName}</div>
                                <div className="flex items-center gap-2">
                                  <div className="flex-1 h-1.5 bg-slate-100 rounded-full overflow-hidden">
                                    <div className={`h-full ${
                                      lane.utilizationPercent >= 95 ? 'bg-red-500' :
                                      lane.utilizationPercent >= 75 ? 'bg-amber-500' : 'bg-emerald-500'
                                    }`} style={{ width: `${Math.min(100, lane.utilizationPercent)}%` }} />
                                  </div>
                                  <span className="text-[10px] font-mono font-bold text-slate-500">{lane.utilizationPercent}%</span>
                                </div>
                              </div>
                              <div className="flex-1 relative min-h-[60px]">
                                {/* Day gridlines */}
                                <div className="absolute inset-0 grid pointer-events-none"
                                  style={{ gridTemplateColumns: `repeat(${dayHeaders.length}, minmax(0, 1fr))` }}>
                                  {dayHeaders.map((_, idx) => (
                                    <div key={idx} className="border-r border-slate-100 h-full" />
                                  ))}
                                </div>
                                {nowPct >= 0 && nowPct <= 100 && (
                                  <div className="absolute top-0 bottom-0 w-0.5 bg-rose-400/70 z-10 pointer-events-none"
                                    style={{ left: `${nowPct}%` }} />
                                )}
                                {/* Bars */}
                                {lane.tasks.map(t => {
                                  const tStart = Math.max(startMs, new Date(t.start).getTime());
                                  const tEnd = Math.min(endMs, new Date(t.end).getTime());
                                  if (tEnd <= tStart) return null;
                                  const leftPct = ((tStart - startMs) / totalSpan) * 100;
                                  const widthPct = Math.max(2.2, ((tEnd - tStart) / totalSpan) * 100);
                                  const colorClass = t.stageStatus === 'COMPLETED'
                                    ? 'bg-emerald-600 text-white border-emerald-700'
                                    : t.lateFlag
                                      ? 'bg-red-600 text-white border-red-800'
                                      : 'bg-indigo-600 text-white border-indigo-700';

                                  return (
                                    <button key={t.stageLogId} type="button"
                                      onClick={() => setSelectedTask(t)}
                                      title={`${t.poNumber} · ${t.stageName} (${t.durationMinutes}m)\n${fmt(t.start)} → ${fmt(t.end)}`}
                                      style={{ left: `${leftPct}%`, width: `${widthPct}%` }}
                                      className={`absolute top-2.5 h-9 rounded-lg border px-2 text-left shadow-sm hover:opacity-95 z-20 overflow-hidden ${colorClass}`}>
                                      <div className="text-[10px] font-black font-mono truncate">{t.poNumber}</div>
                                      <div className="text-[9px] truncate opacity-90">{t.stageName} ({t.durationMinutes}m)</div>
                                    </button>
                                  );
                                })}
                              </div>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}
                  </div>
                );
              })()}

              {/* Selected Gantt Bar Inspector */}
              {selectedTask && (
                <div className="bg-slate-900 text-white rounded-2xl p-5 flex flex-wrap items-center justify-between gap-4">
                  <div className="space-y-1">
                    <div className="flex items-center gap-2">
                      <span className="font-mono font-black text-sm">{selectedTask.poNumber}</span>
                      <span className="px-2 py-0.5 rounded bg-indigo-600 text-[10px] font-black">{selectedTask.stageName}</span>
                      <span className="px-2 py-0.5 rounded bg-slate-700 text-[10px] font-bold">{selectedTask.priority}</span>
                      {selectedTask.lateFlag && <span className="px-2 py-0.5 rounded bg-red-600 text-[10px] font-black">LATE VS DUE DATE</span>}
                    </div>
                    <div className="text-xs text-slate-300">
                      {selectedTask.productName}{selectedTask.partNumber ? ` (${selectedTask.partNumber})` : ''} · {fmt(selectedTask.start)} → {fmt(selectedTask.end)} ({selectedTask.durationMinutes} mins)
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    {canWrite && (
                      <button onClick={() => handleClearOrderSchedule(selectedTask.productionOrderId, selectedTask.poNumber)}
                        className="flex items-center gap-1.5 px-3 py-1.5 bg-red-600 hover:bg-red-700 text-white text-xs font-bold rounded-xl">
                        <Trash2 size={13} /> Clear Order Schedule
                      </button>
                    )}
                    <button onClick={() => setSelectedTask(null)} className="p-1.5 text-slate-400 hover:text-white"><X size={16} /></button>
                  </div>
                </div>
              )}

              {gantt.unassignedTasks.length > 0 && (
                <div className="bg-white rounded-2xl border border-slate-100 p-4 space-y-2">
                  <p className="text-xs font-black text-slate-500 uppercase">Non-Machine / QA Inspection Operations ({gantt.unassignedTasks.length})</p>
                  <div className="flex flex-wrap gap-2">
                    {gantt.unassignedTasks.map(t => (
                      <div key={t.stageLogId} className="px-3 py-1.5 rounded-xl bg-slate-50 border border-slate-200 text-xs">
                        <span className="font-mono font-bold">{t.poNumber}</span> · {t.stageName} ({fmt(t.start)} → {fmt(t.end)})
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </>
          )}
        </div>
      ) : (
      <>
      <div className="bg-white rounded-3xl shadow-sm border border-slate-100 p-5 space-y-4">
        <div className="flex items-center gap-3">
          <div className="flex bg-slate-100 rounded-xl p-1">
            {(['MACHINE', 'EMPLOYEE'] as ResourceType[]).map(t => (
              <button key={t} onClick={() => {
                setResourceType(t); setSelectedResourceId(0); setShowForm(false);
                setLinkOrderInput(''); setLinkedOrder(null); setSelectedStageId(0);
              }}
                className={`px-4 py-2 rounded-lg text-xs font-black transition-all ${
                  resourceType === t ? 'bg-white shadow text-blue-600' : 'text-slate-500'
                }`}>
                {t === 'MACHINE' ? 'Machines' : 'Employees'}
              </button>
            ))}
          </div>

          <select value={selectedResourceId} onChange={e => setSelectedResourceId(Number(e.target.value))}
            className="flex-1 px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm">
            <option value={0}>— Select a {resourceType === 'MACHINE' ? 'machine' : 'employee'} —</option>
            {resourceType === 'MACHINE'
              ? machines.map(m => <option key={m.id} value={m.id}>{m.machineCode} — {m.name}</option>)
              : employees.map(e => <option key={e.id} value={e.id}>{e.employeeCode} — {e.name}</option>)}
          </select>

          {canWrite && selectedResourceId > 0 && (
            <button onClick={() => setShowForm(!showForm)}
              className="flex items-center gap-2 px-4 py-2.5 bg-blue-600 text-white text-sm font-black rounded-xl hover:bg-blue-700 transition">
              {showForm ? <X size={16} /> : <Plus size={16} />} {showForm ? 'Cancel' : 'New Reservation'}
            </button>
          )}
        </div>

        {showForm && selectedResourceId > 0 && (
          <form onSubmit={handleCreate} className="p-4 bg-slate-50 rounded-2xl border border-slate-200 grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">From</label>
              <input type="datetime-local" required
                value={resourceType === 'MACHINE' ? machineForm.reservedFrom : employeeForm.reservedFrom}
                onChange={e => resourceType === 'MACHINE'
                  ? setMachineForm({ ...machineForm, machineId: selectedResourceId, reservedFrom: e.target.value })
                  : setEmployeeForm({ ...employeeForm, employeeId: selectedResourceId, reservedFrom: e.target.value })}
                className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-sm" />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">To</label>
              <input type="datetime-local" required
                value={resourceType === 'MACHINE' ? machineForm.reservedTo : employeeForm.reservedTo}
                onChange={e => resourceType === 'MACHINE'
                  ? setMachineForm({ ...machineForm, machineId: selectedResourceId, reservedTo: e.target.value })
                  : setEmployeeForm({ ...employeeForm, employeeId: selectedResourceId, reservedTo: e.target.value })}
                className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-sm" />
            </div>
            {resourceType === 'EMPLOYEE' && (
              <div className="col-span-2 p-3 bg-white rounded-xl border border-slate-200 space-y-2">
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 flex items-center gap-1.5 tracking-wider">
                  <Link2 size={12} /> Link to Production Order (optional)
                </label>
                <div className="flex gap-2">
                  <input placeholder="Production Order ID" value={linkOrderInput}
                    onChange={e => setLinkOrderInput(e.target.value)} onBlur={fetchLinkedOrder}
                    className="flex-1 px-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs" />
                  {loadingOrder && <Loader2 size={16} className="animate-spin text-slate-400 self-center" />}
                </div>
                {linkedOrder && (
                  <select value={selectedStageId} onChange={e => handleStageSelect(Number(e.target.value))}
                    className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs">
                    <option value={0}>— Select a pending stage — ({linkedOrder.poNumber})</option>
                    {linkedOrder.stageLogs.filter(s => s.status === 'PENDING').map(s => (
                      <option key={s.id} value={s.id}>{s.stageName} (seq {s.sequenceNumber})</option>
                    ))}
                  </select>
                )}
                {resolvingStage && <div className="text-[10px] text-slate-400 font-bold">Resolving skill requirement...</div>}

                <div className="grid grid-cols-2 gap-2 pt-1">
                  <select value={employeeForm.requiredSkillId ?? ''}
                    onChange={e => setEmployeeForm({ ...employeeForm, requiredSkillId: e.target.value ? Number(e.target.value) : undefined })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs">
                    <option value="">— No required skill —</option>
                    {skills.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
                  </select>
                  <input type="number" min={1} max={5} placeholder="Min level" value={employeeForm.minimumSkillLevel ?? ''}
                    onChange={e => setEmployeeForm({ ...employeeForm, minimumSkillLevel: e.target.value ? Number(e.target.value) : undefined })}
                    className="px-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs" />
                </div>
                <p className="text-[10px] text-slate-400 font-medium">
                  Picking a pending stage above auto-fills the required skill/level from its routing operation — you can still edit or clear them here.
                </p>
              </div>
            )}
            <div className="col-span-2">
              <label className="text-xs font-bold text-slate-500 uppercase mb-1.5 block tracking-wider">Production Order ID (optional)</label>
              <input type="number" min={1} placeholder="Production order ID"
                value={(resourceType === 'MACHINE' ? machineForm.productionOrderId : employeeForm.productionOrderId) ?? ''}
                onChange={e => resourceType === 'MACHINE'
                  ? setMachineForm({ ...machineForm, productionOrderId: e.target.value ? Number(e.target.value) : undefined })
                  : setEmployeeForm({ ...employeeForm, productionOrderId: e.target.value ? Number(e.target.value) : undefined })}
                className="w-full px-3 py-2 bg-white border border-slate-200 rounded-xl text-sm" />
            </div>
            <button type="submit" disabled={submitting}
              className="col-span-2 py-2.5 rounded-xl font-black text-white bg-blue-600 hover:bg-blue-700 transition-all flex items-center justify-center gap-2 disabled:opacity-60">
              {submitting ? <Loader2 size={16} className="animate-spin" /> : <CheckCircle2 size={16} />}
              Reserve
            </button>
          </form>
        )}
      </div>

      <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
        <div className="p-5 border-b border-slate-100">
          <h2 className="font-black text-slate-800 uppercase tracking-wider text-sm">Reservations</h2>
        </div>
        {!selectedResourceId ? (
          <div className="p-16 text-center text-slate-300">
            <CalendarClock size={48} className="mx-auto mb-3 opacity-20" />
            <p className="font-bold uppercase tracking-widest text-xs">Select a resource to view its schedule</p>
          </div>
        ) : loading ? (
          <div className="p-16 text-center"><Loader2 className="animate-spin text-blue-500 mx-auto" size={28} /></div>
        ) : reservations.length === 0 ? (
          <div className="p-16 text-center text-slate-300">
            <CheckCircle2 size={48} className="mx-auto mb-3 opacity-30" />
            <p className="font-bold uppercase tracking-widest text-xs">No reservations for this resource</p>
          </div>
        ) : (
          <div className="divide-y divide-slate-50">
            {reservations.map(r => (
              <div key={r.id} className="p-5 flex items-center justify-between">
                <div>
                  <div className="font-black text-slate-900 text-sm">{fmt(r.reservedFrom)} → {fmt(r.reservedTo)}</div>
                  <div className="text-[10px] text-slate-400 font-bold uppercase mt-0.5">
                    By {r.createdBy}{r.productionOrderId ? ` · PO #${r.productionOrderId}` : ''}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <span className={`text-[10px] font-black px-2.5 py-1 rounded-full border ${statusStyle(r.status)}`}>{r.status}</span>
                  {r.status === 'ACTIVE' && canWrite && (
                    <button onClick={() => handleCancel(r.id)}
                      className="text-[10px] font-black px-2.5 py-1 rounded-full bg-red-500 text-white hover:bg-red-600">
                      Cancel
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
      </>
      )}
    </div>
  );
};

export default SchedulingPage;
