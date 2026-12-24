import React, { useEffect, useState } from 'react';
import procurementApi from '../api/procurementAxios';
import { OrganizationProfile } from '../types/procurement';
import { AsBuiltGenealogy } from '../types/production';
import { Machine, Employee } from '../types/productionResource';

interface Props {
  genealogy: AsBuiltGenealogy;
  // Optional lookups so the trace shows machine/employee codes instead of raw ids.
  machines?: Machine[];
  employees?: Employee[];
}

const fmt = (v?: string | null) => (v ? new Date(v).toLocaleString() : '—');

// Printable as-built record / Digital Traveler (eDHR) for one production order:
// serials built, raw-material lots consumed (batch + stores issue no.), and every
// routing operation with who signed it off and which calibrated tool was used.
// Printed via ReceiptModal (plain — this renders its own letterhead).
export const DigitalTravelerDocument: React.FC<Props> = ({ genealogy: g, machines = [], employees = [] }) => {
  const [org, setOrg] = useState<OrganizationProfile | null>(null);

  useEffect(() => {
    procurementApi.get('/organization-profile', { silentError: true }).then(res => setOrg(res.data)).catch(() => {});
  }, []);

  const machineLabel = (id?: number | null) =>
    id == null ? '—' : machines.find(m => m.id === id)?.machineCode || `#${id}`;
  const employeeLabel = (id?: number | null) =>
    id == null ? null : employees.find(e => e.id === id)?.employeeCode || `#${id}`;

  return (
    <div className="text-black font-sans text-[11px] space-y-5">
      <div className="flex justify-between items-start border-b-2 border-black pb-2">
        <div>
          <h1 className="text-base font-bold uppercase">{org?.companyName || 'AEROSPACE ERP'}</h1>
          <p className="text-[10px]">{[org?.addressLine, org?.city].filter(Boolean).join(', ')}</p>
        </div>
        <div className="text-right">
          <p className="text-xs font-bold uppercase">Digital Traveler / As-Built Record (eDHR)</p>
          <p className="text-[10px] font-mono">Production Order: <b>{g.poNumber}</b></p>
          <p className="text-[10px]">Printed: {new Date().toLocaleString()}</p>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-3 border border-black p-2.5 text-[10px]">
        <div>
          <p>Product: <b>{g.productName || '—'}</b> {g.productCode ? `(${g.productCode})` : ''}</p>
          <p>Output Part: <b className="font-mono">{g.outputPartNumber || '—'}</b></p>
          <p>Output Batch: <b className="font-mono">{g.outputBatchNumber || '—'}</b></p>
          <p>Work Order: <b className="font-mono">{g.woNumber || '—'}</b></p>
        </div>
        <div>
          <p>Status: <b>{g.status || '—'}</b> · Quality Standard: <b>{g.qualityStandard || '—'}</b></p>
          <p>Planned / Produced / Rejected: <b>{g.plannedQuantity ?? 0} / {g.producedQuantity ?? 0} / {g.rejectedQuantity ?? 0}</b></p>
          <p>QA Result: <b>{g.qualityPassed == null ? 'Pending' : g.qualityPassed ? 'PASSED' : 'FAILED'}</b></p>
          <p>Started: {fmt(g.startedAt)} · Completed: {fmt(g.completedAt)}</p>
        </div>
      </div>

      <div>
        <h2 className="font-bold uppercase text-xs mb-1.5">1. Serialized Units</h2>
        <table className="w-full border-collapse border border-black text-[10px]">
          <thead>
            <tr className="bg-slate-100">
              <th className="border border-black p-1.5 text-left">Serial No.</th>
              <th className="border border-black p-1.5 text-left">Status</th>
              <th className="border border-black p-1.5 text-left">Built By</th>
              <th className="border border-black p-1.5 text-left">Built At</th>
            </tr>
          </thead>
          <tbody>
            {g.serializedUnits.length === 0 ? (
              <tr>
                <td colSpan={4} className="border border-black p-1.5 text-center">
                  No serial numbers yet — assigned when the order is completed with QA passed.
                </td>
              </tr>
            ) : g.serializedUnits.map(u => (
              <tr key={u.id}>
                <td className="border border-black p-1.5 font-mono font-bold">{u.serialNumber}</td>
                <td className="border border-black p-1.5">{u.status}</td>
                <td className="border border-black p-1.5">{u.builtBy || '—'}</td>
                <td className="border border-black p-1.5">{fmt(u.builtAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div>
        <h2 className="font-bold uppercase text-xs mb-1.5">2. Consumed Raw Material Lots</h2>
        <table className="w-full border-collapse border border-black text-[10px]">
          <thead>
            <tr className="bg-slate-100">
              <th className="border border-black p-1.5 text-left">Part</th>
              <th className="border border-black p-1.5 text-left">Batch / Lot</th>
              <th className="border border-black p-1.5 text-left">Child Serial(s)</th>
              <th className="border border-black p-1.5 text-left">Heat / Lot No.</th>
              <th className="border border-black p-1.5 text-left">Material Issue No.</th>
              <th className="border border-black p-1.5 text-right">Req.</th>
              <th className="border border-black p-1.5 text-right">Consumed</th>
              <th className="border border-black p-1.5 text-right">Wasted</th>
            </tr>
          </thead>
          <tbody>
            {g.consumedMaterials.length === 0 ? (
              <tr><td colSpan={8} className="border border-black p-1.5 text-center">No BOM materials on this order.</td></tr>
            ) : g.consumedMaterials.map(m => (
              <tr key={m.materialId}>
                <td className="border border-black p-1.5"><b>{m.partNumber || '—'}</b> — {m.partName || '—'}</td>
                <td className="border border-black p-1.5 font-mono">{m.batchNumber || '—'}</td>
                <td className="border border-black p-1.5 font-mono text-[9px]">{m.serialNumbers || '—'}</td>
                <td className="border border-black p-1.5 font-mono text-[9px]">{m.heatLotNumber || '—'}</td>
                <td className="border border-black p-1.5 font-mono">{m.materialIssueNumber || '—'}</td>
                <td className="border border-black p-1.5 text-right">{m.quantityRequired ?? 0}</td>
                <td className="border border-black p-1.5 text-right font-bold">{m.quantityConsumed ?? 0}</td>
                <td className="border border-black p-1.5 text-right">{m.quantityWasted ?? 0}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {g.genealogyLinks && g.genealogyLinks.length > 0 && (
        <div>
          <h2 className="font-bold uppercase text-xs mb-1.5">2B. Parent → Child Serial / Lot Genealogy</h2>
          <table className="w-full border-collapse border border-black text-[10px]">
            <thead>
              <tr className="bg-slate-100">
                <th className="border border-black p-1.5 text-left">Parent Serial</th>
                <th className="border border-black p-1.5 text-left">Child Part</th>
                <th className="border border-black p-1.5 text-left">Child Serial</th>
                <th className="border border-black p-1.5 text-left">Batch / Lot</th>
                <th className="border border-black p-1.5 text-left">Heat / Lot</th>
                <th className="border border-black p-1.5 text-left">Issue No.</th>
                <th className="border border-black p-1.5 text-right">Qty</th>
              </tr>
            </thead>
            <tbody>
              {g.genealogyLinks.map(l => (
                <tr key={l.id}>
                  <td className="border border-black p-1.5 font-mono font-bold">{l.parentSerialNumber}</td>
                  <td className="border border-black p-1.5">{l.childPartNumber ? `${l.childPartNumber} — ` : ''}{l.childPartName || '—'}</td>
                  <td className="border border-black p-1.5 font-mono">{l.childSerialNumber || '—'}</td>
                  <td className="border border-black p-1.5 font-mono">{l.childBatchNumber || '—'}</td>
                  <td className="border border-black p-1.5 font-mono">{l.heatLotNumber || '—'}</td>
                  <td className="border border-black p-1.5 font-mono">{l.materialIssueNumber || '—'}</td>
                  <td className="border border-black p-1.5 text-right">{l.quantityUsed ?? 1}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <div>
        <h2 className="font-bold uppercase text-xs mb-1.5">3. Routing Operations Trace</h2>
        <table className="w-full border-collapse border border-black text-[10px]">
          <thead>
            <tr className="bg-slate-100">
              <th className="border border-black p-1.5 text-left">BOM Line</th>
              <th className="border border-black p-1.5 text-left">Seq</th>
              <th className="border border-black p-1.5 text-left">Operation</th>
              <th className="border border-black p-1.5 text-left">Status</th>
              <th className="border border-black p-1.5 text-right">In / Out / Scrap</th>
              <th className="border border-black p-1.5 text-left">Machine</th>
              <th className="border border-black p-1.5 text-left">Operator (Sign-off)</th>
              <th className="border border-black p-1.5 text-left">Calibrated Tool</th>
              <th className="border border-black p-1.5 text-left">Started / Completed</th>
            </tr>
          </thead>
          <tbody>
            {g.operations.length === 0 ? (
              <tr><td colSpan={9} className="border border-black p-1.5 text-center">No operations recorded.</td></tr>
            ) : g.operations.map(op => (
              <tr key={op.stageId} className="print:break-inside-avoid">
                <td className="border border-black p-1.5 font-mono">{op.materialPartNumber || 'Order-level'}</td>
                <td className="border border-black p-1.5">
                  {op.sequenceNumber ?? '—'}{(op.attemptNumber ?? 1) > 1 ? ` (attempt ${op.attemptNumber})` : ''}
                </td>
                <td className="border border-black p-1.5">
                  <b>{op.stageName}</b>
                  {op.operationType === 'QA_INSPECTION' ? ' [QA]' : op.operationType === 'SPECIAL_PROCESS' ? ' [SPECIAL PROCESS]' : ''}
                  {op.riiRequired ? ' [RII]' : ''}
                  {op.remarks && <div className="text-[9px] italic">{op.remarks}</div>}
                  {op.riiRemarks && <div className="text-[9px] text-rose-700">RII Note: {op.riiRemarks}</div>}
                  {op.operationType === 'SPECIAL_PROCESS' && (
                    <div className="text-[9px] font-mono text-slate-800 mt-0.5 space-y-0.5">
                      <div>
                        {op.specialProcessType || 'SPECIAL_PROCESS'}
                        {op.acceptanceSpec ? ` · Spec: ${op.acceptanceSpec}` : ''}
                        {op.runBatchRef ? ` · Run: ${op.runBatchRef}` : ''}
                      </div>
                      {(op.temperatureC != null || op.pressureBar != null || op.soakDurationMinutes != null || op.ndtMethod) && (
                        <div>
                          {op.temperatureC != null ? `Temp: ${op.temperatureC}°C ` : ''}
                          {op.pressureBar != null ? `Press: ${op.pressureBar} bar ` : ''}
                          {op.soakDurationMinutes != null ? `Soak: ${op.soakDurationMinutes} min ` : ''}
                          {op.ndtMethod ? `NDT: ${op.ndtMethod}` : ''}
                        </div>
                      )}
                      {(op.witnessCouponRef || op.witnessCouponResult || op.nadcapCertSnapshot) && (
                        <div>
                          {op.witnessCouponResult ? `Coupon${op.witnessCouponRef ? ` #${op.witnessCouponRef}` : ''}: [${op.witnessCouponResult}] ` : ''}
                          {op.nadcapCertSnapshot ? `· ${op.nadcapCertSnapshot}` : ''}
                        </div>
                      )}
                    </div>
                  )}
                  {(op.drawingNumber || op.cncProgramRef) && (
                    <div className="text-[9px] font-mono text-slate-700">
                      {op.drawingNumber ? `DWG: ${op.drawingNumber} ` : ''}
                      {op.cncProgramRef ? `CNC: ${op.cncProgramRef}${op.cncProgramRevision ? ` rev ${op.cncProgramRevision}` : ''}` : ''}
                    </div>
                  )}
                  {op.measurements && op.measurements.length > 0 && (
                    <div className="mt-1 space-y-0.5 border-t border-slate-300 pt-0.5">
                      {op.measurements.map(m => (
                        <div key={m.id} className="text-[9px] font-mono">
                          {m.critical ? '[C] ' : ''}{m.paramName}: {m.nominalValue} (+{m.tolerancePlus}/-{m.toleranceMinus}) {m.unit || ''} →{' '}
                          <b>{m.actualValue ?? '—'}</b>{' '}
                          {m.inTolerance != null && (
                            <span>[{m.inTolerance ? 'PASS' : 'FAIL'}]</span>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </td>
                <td className="border border-black p-1.5">{op.status}</td>
                <td className="border border-black p-1.5 text-right">
                  {op.quantityIn ?? '—'} / {op.quantityOut ?? '—'} / {op.scrapCount ?? 0}
                </td>
                <td className="border border-black p-1.5 font-mono">{machineLabel(op.machineId)}</td>
                <td className="border border-black p-1.5">
                  {op.operatorName || '—'}
                  {employeeLabel(op.employeeId) && <span className="font-mono"> ({employeeLabel(op.employeeId)})</span>}
                  {op.operatorUsername && <div className="text-[9px] font-mono">@{op.operatorUsername}</div>}
                  {op.riiRequired && (
                    <div className="text-[9px] font-mono text-rose-700 mt-0.5">
                      RII 2nd: {op.riiInspectorUsername
                        ? `${op.riiInspectorFullName || op.riiInspectorUsername} (@${op.riiInspectorUsername}${op.riiInspectorBadge ? ` · ${op.riiInspectorBadge}` : ''})`
                        : 'PENDING'}
                    </div>
                  )}
                </td>
                <td className="border border-black p-1.5 font-mono">{op.calibratedToolTag || '—'}</td>
                <td className="border border-black p-1.5 whitespace-nowrap">
                  {fmt(op.startedAt)}<br />{fmt(op.completedAt)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="text-[9px] mt-1">
          Operator sign-off is the authenticated login (@username) recorded by the system, not a typed name.
          Calibrated tool tags were verified against the QA calibration register at the time of entry.
        </p>
      </div>
    </div>
  );
};
