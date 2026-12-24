import React, { useEffect, useState } from 'react';
import procurementApi from '../api/procurementAxios';
import qaApi from '../api/qaAxios';
import { OrganizationProfile } from '../types/procurement';
import { FaiRecord, FAI_REASON_LABELS } from '../types/qa';
import { personLabel } from '../utils/personLabel';

interface Props {
  record: FaiRecord;
}

type FormTab = 'ALL' | 'FORM1' | 'FORM2' | 'FORM3';

export const FaiReportDocument: React.FC<Props> = ({ record }) => {
  const [org, setOrg] = useState<OrganizationProfile | null>(null);
  const [activeTab, setActiveTab] = useState<FormTab>('ALL');
  const [sigValid, setSigValid] = useState<boolean | null>(null);

  useEffect(() => {
    if (record.status !== 'COMPLETE') return;
    qaApi.get(`/qa/fai/${record.id}/verify-signature`)
      .then(res => setSigValid(res.data.data.signatureValid))
      .catch(() => setSigValid(null));
  }, [record.id, record.status]);

  useEffect(() => {
    procurementApi.get('/organization-profile', { silentError: true }).then(res => setOrg(res.data)).catch(() => {});
  }, []);

  const showSection = (form: 'FORM1' | 'FORM2' | 'FORM3') =>
    activeTab === 'ALL' || activeTab === form;

  // When printing/saving PDF, always include all 3 AS9102 forms regardless of preview tab
  const sectionClass = (form: 'FORM1' | 'FORM2' | 'FORM3', breakPage: boolean) =>
    `${showSection(form) ? 'block' : 'hidden print:block'} ${breakPage ? 'print:break-before-page' : ''} mb-6`;

  const renderHeader = (formTitle: string) => (
    <div className="mb-3">
      <div className="flex justify-between items-start border-b-2 border-black pb-2">
        <div>
          <h1 className="text-base font-bold uppercase">{org?.companyName || 'AEROSPACE ERP'}</h1>
          <p className="text-[10px]">{[org?.addressLine, org?.city].filter(Boolean).join(', ')}</p>
        </div>
        <div className="text-right">
          <p className="text-xs font-bold uppercase">{formTitle}</p>
          <p className="text-[10px] font-mono">FAI Report No: <b>{record.faiNumber}</b></p>
        </div>
      </div>
    </div>
  );

  return (
    <div className="text-black font-sans">
      {/* Screen-only quick filter tabs (hidden in PDF print) */}
      <div className="flex gap-2 mb-4 no-print">
        {([
          { id: 'ALL', label: 'All Forms (1-3)' },
          { id: 'FORM1', label: 'Form 1: Part' },
          { id: 'FORM2', label: 'Form 2: Process' },
          { id: 'FORM3', label: 'Form 3: Characteristics' },
        ] as const).map(tab => (
          <button
            key={tab.id}
            type="button"
            onClick={() => setActiveTab(tab.id)}
            className={`px-3 py-1.5 rounded-lg text-xs font-bold border ${
              activeTab === tab.id
                ? 'bg-indigo-600 text-white border-indigo-600'
                : 'bg-slate-50 text-slate-600 border-slate-200'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* ================= AS9102 FORM 1: PART NUMBER ACCOUNTABILITY ================= */}
      <section className={sectionClass('FORM1', false)}>
        {renderHeader('AS9102 Form 1 — Part Number Accountability')}
        <table className="w-full text-[11px] border-collapse border border-black mb-3">
          <tbody>
            <tr>
              <td className="border border-black p-2 w-1/2">1. Part Number (SKU): <b>{record.skuCode || '—'}</b></td>
              <td className="border border-black p-2 w-1/2">2. Part Name: <b>{record.partName || '—'}</b></td>
            </tr>
            <tr>
              <td className="border border-black p-2">3. Serial / Batch Number: <b>{record.batchNumber || '—'}</b></td>
              <td className="border border-black p-2">4. FAI Report Number: <b>{record.faiNumber}</b></td>
            </tr>
            <tr>
              <td className="border border-black p-2">5. Part Revision Level: <b>{record.partRevision || '—'}</b></td>
              <td className="border border-black p-2">6. Drawing Number: <b>{record.drawingNumber || '—'}</b></td>
            </tr>
            <tr>
              <td className="border border-black p-2">7. Parent Assembly Part No.: <b>{record.parentAssemblyPartNo || 'N/A (Detail Part)'}</b></td>
              <td className="border border-black p-2">8. FAI Type: <b>{record.faiType || 'FULL'}</b></td>
            </tr>
            <tr>
              <td className="border border-black p-2">9. Purchase Order No.: <b>{record.poNumber || '—'}</b></td>
              <td className="border border-black p-2">10. Reason for FAI: <b>{record.faiReason ? FAI_REASON_LABELS[record.faiReason] : '—'}</b></td>
            </tr>
            <tr>
              <td className="border border-black p-2" colSpan={2}>
                11. Overall FAI Disposition: <b>{record.overallResult || record.status}</b>
                {record.remarks ? ` — ${record.remarks}` : ''}
              </td>
            </tr>
          </tbody>
        </table>
      </section>

      {/* ================= AS9102 FORM 2: PRODUCT ACCOUNTABILITY ================= */}
      <section className={sectionClass('FORM2', true)}>
        {renderHeader('AS9102 Form 2 — Product Accountability (Raw Material & Special Processes)')}
        <table className="w-full text-[10px] border-collapse border border-black mb-3">
          <thead>
            <tr className="bg-slate-100">
              <th className="border border-black p-1.5 text-left">Item / Category</th>
              <th className="border border-black p-1.5 text-left">Specification / Process Name</th>
              <th className="border border-black p-1.5 text-left">Certificate / Lot / Traceability Ref</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td className="border border-black p-2 font-semibold">1. Raw Material</td>
              <td className="border border-black p-2">{record.rawMaterialSpec || '—'}</td>
              <td className="border border-black p-2">MTR / Cert: {record.materialCertRef || '—'} (Lot: {record.batchNumber || '—'})</td>
            </tr>
            <tr>
              <td className="border border-black p-2 font-semibold">2. Special Processes (Heat Treat / NDT / Plating)</td>
              <td className="border border-black p-2">{record.specialProcessRef || 'None Specified'}</td>
              <td className="border border-black p-2">Cert No: {record.specialProcessCertRef || '—'}</td>
            </tr>
            <tr>
              <td className="border border-black p-2 font-semibold">3. Functional Test Procedure</td>
              <td className="border border-black p-2">{record.functionalTestRef || 'None Specified'}</td>
              <td className="border border-black p-2">Calibrated Asset: {record.equipmentAssetTag || '—'}</td>
            </tr>
          </tbody>
        </table>
      </section>

      {/* ================= AS9102 FORM 3: CHARACTERISTIC ACCOUNTABILITY ================= */}
      <section className={sectionClass('FORM3', true)}>
        {renderHeader('AS9102 Form 3 — Characteristic Accountability, Verification & Compatibility')}
        <table className="w-full text-[10px] border-collapse border border-black mb-3">
          <thead>
            <tr className="bg-slate-100">
              <th className="border border-black p-1 text-left">Char #</th>
              <th className="border border-black p-1 text-left">Ref Location</th>
              <th className="border border-black p-1 text-left">Characteristic Designator / Description</th>
              <th className="border border-black p-1 text-left">Requirement</th>
              <th className="border border-black p-1 text-left">Measured Result</th>
              <th className="border border-black p-1 text-left">Designed / CMM Tool</th>
              <th className="border border-black p-1 text-left">Pass/Fail</th>
              <th className="border border-black p-1 text-left">Remarks</th>
            </tr>
          </thead>
          <tbody>
            {record.characteristics.map((c, i) => (
              <tr key={i}>
                <td className="border border-black p-1">{c.charNo}</td>
                <td className="border border-black p-1">{c.balloonLocation || '—'}</td>
                <td className="border border-black p-1">{c.description}</td>
                <td className="border border-black p-1">{c.requirement}</td>
                <td className="border border-black p-1 font-semibold">{c.measuredResult}</td>
                <td className="border border-black p-1">{c.cmmToolUsed || record.equipmentAssetTag || '—'}</td>
                <td className="border border-black p-1 font-bold">{c.result}</td>
                <td className="border border-black p-1">{c.remarks || '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <div className="flex justify-between text-[10px] mt-6 border-t border-black pt-2">
          <div>
            <p>Prepared / Inspected By: <b>{personLabel(record.inspectorName, record.inspectorUsername)}</b></p>
            <p>Date: {record.performedAt ? new Date(record.performedAt).toLocaleString() : '—'}</p>
          </div>
          <div className="text-right">
            <p>Digital Signature (SHA-256, v{record.signatureVersion ?? 1}):</p>
            <p className="font-mono break-all max-w-[240px]">{record.signatureHash}</p>
            {(record.signatureVersion ?? 1) < 2 && (
              <p className="font-bold text-slate-500">Legacy signature (v1) — cannot be re-verified</p>
            )}
            {(record.signatureVersion ?? 1) >= 2 && sigValid !== null && (
              <p className={`font-bold ${sigValid ? 'text-emerald-700' : 'text-red-700'}`}>
                {sigValid ? '✔ Signature VALID — record unchanged since sign-off' : '✖ Signature INVALID — record altered after sign-off'}
              </p>
            )}
          </div>
        </div>
      </section>
    </div>
  );
};
