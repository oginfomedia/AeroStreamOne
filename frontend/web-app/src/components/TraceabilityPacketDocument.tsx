import React, { useEffect, useState } from 'react';
import procurementApi from '../api/procurementAxios';
import { OrganizationProfile } from '../types/procurement';
import { TraceabilityPacket } from '../types/sales';
import { personLabel } from '../utils/personLabel';

interface Props {
  packet: TraceabilityPacket;
}

// Printable customer traceability packet for one dispatch: every shipped batch with
// its source PO, Certificate of Conformance and AS9102 FAI. Printed via ReceiptModal.
export const TraceabilityPacketDocument: React.FC<Props> = ({ packet }) => {
  const [org, setOrg] = useState<OrganizationProfile | null>(null);

  useEffect(() => {
    procurementApi.get('/organization-profile', { silentError: true }).then(res => setOrg(res.data)).catch(() => {});
  }, []);

  return (
    <div className="text-black font-sans text-[11px] space-y-5">
      <div className="flex justify-between items-start border-b-2 border-black pb-2">
        <div>
          <h1 className="text-base font-bold uppercase">{org?.companyName || 'AEROSPACE ERP'}</h1>
          <p className="text-[10px]">{[org?.addressLine, org?.city].filter(Boolean).join(', ')}</p>
        </div>
        <div className="text-right">
          <p className="text-xs font-bold uppercase">Customer Traceability Packet</p>
          <p className="text-[10px] font-mono">Dispatch: <b>{packet.dispatchNumber}</b></p>
          <p className="text-[10px]">Generated: {new Date(packet.generatedAt).toLocaleString()}</p>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-3 border border-black p-2.5 text-[10px]">
        <div>
          <p>Customer: <b>{packet.customerName}</b></p>
          <p>Sales Order: <b className="font-mono">{packet.orderNumber}</b></p>
          <p>Dispatch Status: <b>{packet.dispatchStatus}</b></p>
        </div>
        <div>
          <p>Carrier / Tracking: <b>{packet.carrierName || '—'}</b> {packet.trackingNumber ? `(${packet.trackingNumber})` : ''}</p>
          <p>Packed By: {packet.packedBy || '—'} {packet.packedAt ? `· ${new Date(packet.packedAt).toLocaleString()}` : ''}</p>
          <p>Dispatched By: {packet.dispatchedBy || '—'} {packet.dispatchedAt ? `· ${new Date(packet.dispatchedAt).toLocaleString()}` : ''}</p>
        </div>
      </div>

      <div>
        <h2 className="font-bold uppercase text-xs mb-1.5">1. Shipped Batch Summary (CoC, FAI &amp; Source Traceability)</h2>
        <table className="w-full border-collapse border border-black text-[10px]">
          <thead>
            <tr className="bg-slate-100">
              <th className="border border-black p-1.5 text-left">Part</th>
              <th className="border border-black p-1.5 text-left">Batch / Lot</th>
              <th className="border border-black p-1.5 text-right">Qty</th>
              <th className="border border-black p-1.5 text-left">Source PO</th>
              <th className="border border-black p-1.5 text-left">CoC No.</th>
              <th className="border border-black p-1.5 text-left">FAI No.</th>
            </tr>
          </thead>
          <tbody>
            {packet.items.length === 0 ? (
              <tr>
                <td colSpan={6} className="border border-black p-1.5 text-center">No allocated batches found for this dispatch.</td>
              </tr>
            ) : packet.items.map((item, idx) => (
              <tr key={idx}>
                <td className="border border-black p-1.5"><b>{item.partNumber}</b> — {item.partName || '—'}</td>
                <td className="border border-black p-1.5 font-mono">{item.batchNumber}</td>
                <td className="border border-black p-1.5 text-right font-bold">{item.quantity}</td>
                <td className="border border-black p-1.5">{item.sourcePoNumber || '—'}</td>
                <td className="border border-black p-1.5 font-mono">{item.coc?.cocNumber || 'Missing'}</td>
                <td className="border border-black p-1.5 font-mono">{item.fai?.faiNumber || 'N/A'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {packet.items.map((item, idx) => (
        <div key={idx} className="border border-black p-3 space-y-2 print:break-inside-avoid">
          <p className="font-bold uppercase text-[11px] border-b border-black pb-1">
            {item.partNumber} · Batch {item.batchNumber} ({item.quantity} units)
          </p>
          <div className="grid grid-cols-2 gap-3 text-[10px]">
            <div>
              <p className="font-bold uppercase">Certificate of Conformance (CoC)</p>
              {item.coc ? (
                <>
                  <p>CoC No: <b className="font-mono">{item.coc.cocNumber}</b> · Standard: {item.coc.certifyingStandard || '—'}</p>
                  <p>Qty Certified: {item.coc.quantityCertified} · PO Ref: {item.coc.poNumber || '—'}</p>
                  <p>Issued By: {personLabel(item.coc.issuedBy, item.coc.issuedByUsername)} ({new Date(item.coc.issuedAt).toLocaleString()})</p>
                  <p className="font-mono break-all text-[9px]">SHA-256 (v{item.coc.signatureVersion ?? 1}): {item.coc.signatureHash}</p>
                </>
              ) : (
                <p className="text-red-700 font-bold">No CoC issued for this batch</p>
              )}
            </div>
            <div>
              <p className="font-bold uppercase">AS9102 First Article Inspection (FAI)</p>
              {item.fai ? (
                <>
                  <p>FAI No: <b className="font-mono">{item.fai.faiNumber}</b> ({item.fai.faiType || 'FULL'}) · Result: <b>{item.fai.overallResult}</b></p>
                  <p>Drawing: {item.fai.drawingNumber || '—'} (Rev {item.fai.partRevision || '—'})</p>
                  <p>Raw Mat: {item.fai.rawMaterialSpec || '—'} · MTR: {item.fai.materialCertRef || '—'}</p>
                  <p>Special Proc: {item.fai.specialProcessRef || '—'} (Cert: {item.fai.specialProcessCertRef || '—'})</p>
                  <p>Inspector: {personLabel(item.fai.inspectorName, item.fai.inspectorUsername)}</p>
                  <p className="font-mono break-all text-[9px]">SHA-256 (v{item.fai.signatureVersion ?? 1}): {item.fai.signatureHash}</p>
                </>
              ) : (
                <p className="text-slate-500">No FAI recorded</p>
              )}
            </div>
          </div>
        </div>
      ))}
    </div>
  );
};
