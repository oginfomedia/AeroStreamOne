import React, { useEffect, useMemo, useState } from 'react';
import { FileClock, Download, Lock, RefreshCw, Search, Loader2, Info } from 'lucide-react';
import toast from 'react-hot-toast';
import api from '../api/axios';
import { apiErrorMessage } from '../utils/apiError';
import { useAuth } from '../context/AuthContext';
import { ControlledDocument } from '../types/inventory';

// Fired whenever a document is uploaded or released, so the sidebar badge refreshes at once.
export const PENDING_DOCS_CHANGED = 'pending-docs-changed';
export const notifyPendingDocsChanged = () => window.dispatchEvent(new Event(PENDING_DOCS_CHANGED));

const formatSize = (bytes: number) =>
  bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB`
    : bytes >= 1024 ? `${(bytes / 1024).toFixed(0)} KB` : `${bytes} B`;

const DocumentsAwaitingRelease: React.FC = () => {
  const { user } = useAuth();
  const [docs, setDocs] = useState<ControlledDocument[]>([]);
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [filter, setFilter] = useState('');

  const load = async () => {
    setLoading(true);
    try {
      const res = await api.get('/inventory/documents/pending-release');
      setDocs(res.data.data || []);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Could not load documents awaiting release.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { load(); }, []);

  const isMine = (d: ControlledDocument) =>
    !!d.uploadedBy && !!user?.username && d.uploadedBy.toLowerCase() === user.username.toLowerCase();

  const handleRelease = async (d: ControlledDocument) => {
    if (!window.confirm(`Release ${d.docNumber} "${d.title}" for ${d.partSkuCode ?? 'this part'}?\n\n`
      + 'Once released the document is locked, and any earlier released version with the same title becomes OBSOLETE.')) return;
    setBusyId(d.id);
    try {
      await api.post(`/inventory/documents/${d.id}/release`);
      toast.success(`${d.docNumber} released & locked.`);
      notifyPendingDocsChanged();
      await load();
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Release failed.'));
    } finally {
      setBusyId(null);
    }
  };

  const handleDownload = async (d: ControlledDocument) => {
    try {
      const res = await api.get(`/inventory/documents/${d.id}/download`, { responseType: 'blob' });
      const url = window.URL.createObjectURL(res.data);
      const a = document.createElement('a');
      a.href = url;
      a.download = d.fileName;
      a.click();
      window.URL.revokeObjectURL(url);
    } catch (err) {
      toast.error(apiErrorMessage(err, 'Failed to download file.'));
    }
  };

  const shown = useMemo(() => {
    const q = filter.trim().toLowerCase();
    if (!q) return docs;
    return docs.filter(d => [d.docNumber, d.title, d.fileName, d.partSkuCode, d.partName, d.uploadedBy, d.docType]
      .some(v => v && v.toLowerCase().includes(q)));
  }, [docs, filter]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-amber-100 text-amber-700 rounded-2xl"><FileClock size={24} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-800">Documents Awaiting Release</h1>
            <p className="text-sm text-slate-500">
              Controlled drawings, specs and CNC programs uploaded but not yet released for use.
            </p>
          </div>
        </div>
        <button onClick={load}
          className="flex items-center gap-2 px-4 py-2 rounded-xl border border-slate-200 bg-white hover:bg-slate-50 font-bold text-sm text-slate-600">
          <RefreshCw size={16} className={loading ? 'animate-spin' : ''} /> Refresh
        </button>
      </div>

      <div className="flex items-start gap-2 p-3 rounded-xl bg-blue-50 border border-blue-100 text-xs text-blue-800">
        <Info size={16} className="shrink-0 mt-0.5" />
        <span>
          Download and review each document before releasing it. The person who uploaded a document
          cannot release it (separation of duties); those rows show "Uploaded by you".
        </span>
      </div>

      <div className="bg-white rounded-3xl shadow-sm border border-slate-100 overflow-hidden">
        <div className="p-4 border-b border-slate-100 flex items-center justify-between gap-4">
          <div className="relative w-full md:w-96">
            <Search className="absolute left-3 top-2.5 text-slate-400 w-4 h-4" />
            <input value={filter} onChange={e => setFilter(e.target.value)}
              placeholder="Filter by part, title, document no. or uploader..."
              className="w-full pl-9 pr-3 py-2 bg-slate-50 rounded-xl text-sm outline-none focus:ring-2 focus:ring-blue-500" />
          </div>
          <span className="text-xs font-bold text-slate-500 whitespace-nowrap">
            {docs.length} awaiting release
          </span>
        </div>

        {loading ? (
          <div className="p-12 flex justify-center text-slate-400"><Loader2 className="animate-spin" /></div>
        ) : shown.length === 0 ? (
          <div className="p-12 text-center text-sm text-slate-500">
            {docs.length === 0 ? 'Nothing is waiting for release.' : 'No documents match the filter.'}
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-[11px] uppercase text-slate-500">
                <tr>
                  <th className="text-left px-4 py-3">Document</th>
                  <th className="text-left px-4 py-3">Part</th>
                  <th className="text-left px-4 py-3">Type</th>
                  <th className="text-left px-4 py-3">File</th>
                  <th className="text-left px-4 py-3">Uploaded</th>
                  <th className="text-right px-4 py-3">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {shown.map(d => (
                  <tr key={d.id} className="hover:bg-slate-50/60">
                    <td className="px-4 py-3">
                      <div className="font-bold text-slate-800">{d.title}</div>
                      <div className="text-xs text-slate-500">{d.docNumber} · Doc rev {d.docRevision}</div>
                    </td>
                    <td className="px-4 py-3">
                      <div className="font-semibold text-slate-700">{d.partSkuCode ?? `#${d.partId}`}</div>
                      <div className="text-xs text-slate-500">{d.partName ?? ''} · Rev {d.partRevision}</div>
                    </td>
                    <td className="px-4 py-3">
                      <span className="px-2 py-0.5 rounded-md bg-slate-100 text-slate-600 text-[11px] font-bold">{d.docType}</span>
                    </td>
                    <td className="px-4 py-3">
                      <div className="text-slate-700 truncate max-w-[220px]" title={d.fileName}>{d.fileName}</div>
                      <div className="text-xs text-slate-500" title={d.sha256Checksum}>
                        {formatSize(d.fileSizeBytes)} · SHA256 {d.sha256Checksum.slice(0, 12)}…
                      </div>
                    </td>
                    <td className="px-4 py-3">
                      <div className="text-slate-700">{d.uploadedBy ?? '—'}</div>
                      <div className="text-xs text-slate-500">{new Date(d.createdAt).toLocaleString()}</div>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex justify-end items-center gap-2">
                        <button onClick={() => handleDownload(d)} title="Download to review"
                          className="flex items-center gap-1 px-3 py-1.5 rounded-lg border border-slate-200 text-slate-600 hover:bg-slate-100 text-xs font-bold">
                          <Download size={14} /> Download
                        </button>
                        {isMine(d) ? (
                          <span className="px-3 py-1.5 rounded-lg bg-slate-100 text-slate-400 text-xs font-bold"
                            title="Separation of duties: someone else must release your upload">
                            Uploaded by you
                          </span>
                        ) : (
                          <button onClick={() => handleRelease(d)} disabled={busyId === d.id}
                            className="flex items-center gap-1 px-3 py-1.5 rounded-lg bg-emerald-600 text-white hover:bg-emerald-700 text-xs font-bold disabled:opacity-50">
                            {busyId === d.id ? <Loader2 size={14} className="animate-spin" /> : <Lock size={14} />} Release
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};

export default DocumentsAwaitingRelease;
