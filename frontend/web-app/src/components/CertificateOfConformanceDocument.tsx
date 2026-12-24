import React, { useEffect, useState } from 'react';
import procurementApi from '../api/procurementAxios';
import qaApi from '../api/qaAxios';
import { OrganizationProfile } from '../types/procurement';
import { CertificateOfConformance } from '../types/qa';
import { personLabel } from '../utils/personLabel';

interface Props {
  coc: CertificateOfConformance;
}

export const CertificateOfConformanceDocument: React.FC<Props> = ({ coc }) => {
  const [org, setOrg] = useState<OrganizationProfile | null>(null);
  // null = not checked yet / can't verify; true/false = server recomputed the hash
  const [sigValid, setSigValid] = useState<boolean | null>(null);
  const version = coc.signatureVersion ?? 1;

  useEffect(() => {
    procurementApi.get('/organization-profile', { silentError: true }).then(res => setOrg(res.data)).catch(() => {});
  }, []);

  useEffect(() => {
    setSigValid(null);
    if (version < 2) return; // legacy certificates can't be re-verified
    qaApi.get(`/qa/coc/${coc.id}/verify-signature`)
      .then(res => setSigValid(res.data.data.signatureValid ?? null))
      .catch(() => setSigValid(null));
  }, [coc.id, version]);

  return (
    <div className="text-black font-sans">
      <div className="text-center mb-2">
        <h1 className="text-xl font-bold">{org?.companyName}</h1>
        <p className="text-xs">{[org?.addressLine, org?.city].filter(Boolean).join(', ')}</p>
      </div>
      <hr className="border-t border-black" />
      <h2 className="text-center text-lg font-bold my-3">Certificate of Conformance</h2>

      <div className="grid grid-cols-2 gap-4 border-b border-black pb-2 mb-3 text-[11px]">
        <div>
          <p>Certificate No: <b>{coc.cocNumber}</b></p>
          <p>Part: <b>{coc.partName}</b> ({coc.skuCode})</p>
          <p>Batch: {coc.batchNumber}</p>
        </div>
        <div>
          <p>PO Reference: {coc.poNumber || '—'}</p>
          <p>Quantity Certified: <b>{coc.quantityCertified}</b></p>
          <p>Standard: {coc.certifyingStandard || '—'}</p>
        </div>
      </div>

      <p className="text-[11px] leading-relaxed mb-6">
        We hereby certify that the above-referenced material/parts were manufactured, inspected and
        tested in accordance with the applicable specifications and drawings, and conform to all
        requirements of the purchase order{coc.poNumber ? ` ${coc.poNumber}` : ''}
        {coc.certifyingStandard ? ` under ${coc.certifyingStandard}` : ''}.
      </p>

      <div className="flex justify-between text-[10px] mt-10">
        <div>
          <p>Issued By: <b>{personLabel(coc.issuedBy, coc.issuedByUsername)}</b></p>
          <p>Issued At: {new Date(coc.issuedAt).toLocaleString()}</p>
        </div>
        <div className="text-right">
          <p>Digital Signature (SHA-256, v{version}):</p>
          <p className="font-mono break-all max-w-[240px]">{coc.signatureHash}</p>
          {version < 2 && (
            <p className="font-bold text-slate-500">Legacy signature (v1) — cannot be re-verified</p>
          )}
          {version >= 2 && sigValid !== null && (
            <p className={`font-bold ${sigValid ? 'text-emerald-700' : 'text-red-700'}`}>
              {sigValid ? '✔ Signature VALID — certificate unchanged since issue' : '✖ Signature INVALID — certificate altered after issue'}
            </p>
          )}
        </div>
      </div>
    </div>
  );
};
