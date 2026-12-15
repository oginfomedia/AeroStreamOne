import React, { useEffect, useState } from 'react';
import { GitBranch, Plus, Trash2, Copy, Layers, Save, RefreshCw } from 'lucide-react';
import api from '../api/axios';
import toast from 'react-hot-toast';
import { useAuth } from '../context/AuthContext';
import { hasAnyRole } from '../utils/permissions';
import { apiErrorMessage } from '../utils/apiError';
import {
  ApiResponse, Part, BomType, BomStatus, BomLine, BomHeader, BomExplodedNode,
} from '../types/inventory';

const emptyLine = (lineNumber: number): BomLine => ({
  lineNumber,
  componentPartId: 0,
  quantityPer: 1,
  scrapFactorPercent: 0,
  yieldPercent: 100,
  phantom: false,
  referenceDesignator: '',
  notes: '',
});

const ExplodedTreeRows: React.FC<{ nodes: BomExplodedNode[] }> = ({ nodes }) => (
  <>
    {nodes.map((n, idx) => (
      <React.Fragment key={`${n.level}-${n.partId}-${idx}`}>
        <tr className="hover:bg-slate-50/70">
          <td className="px-4 py-2.5 font-mono text-xs" style={{ paddingLeft: `${n.level * 18}px` }}>
            <span className="text-slate-400 mr-1.5">L{n.level}</span>
            <span className="font-bold text-slate-800">{n.skuCode}</span> · {n.partName}
            <span className="ml-2 px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 text-[10px] font-bold">
              REV {n.revision || 'A'}
            </span>
            {n.phantom && (
              <span className="ml-1.5 px-1.5 py-0.5 rounded bg-amber-100 text-amber-800 text-[10px] font-bold">
                PHANTOM
              </span>
            )}
          </td>
          <td className="px-4 py-2.5 text-xs">{n.quantityPer} {n.uom || ''}</td>
          <td className="px-4 py-2.5 text-xs">{n.scrapFactorPercent}% / {n.yieldPercent}%</td>
          <td className="px-4 py-2.5 text-xs font-black text-blue-700">{n.extendedQuantity} {n.uom || ''}</td>
          <td className="px-4 py-2.5 text-xs text-slate-500">
            {n.alternates.length > 0 ? n.alternates.map(a => `${a.alternateSkuCode} (${a.alternateType})`).join(', ') : '—'}
          </td>
        </tr>
        {n.children?.length > 0 && <ExplodedTreeRows nodes={n.children} />}
      </React.Fragment>
    ))}
  </>
);

// Mirrors BomController's @PreAuthorize on save / clone / delete.
const CAN_EDIT_BOM = ['PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];

const BomManagementPage: React.FC = () => {
  const { user } = useAuth();
  const canEdit = hasAnyRole(user?.roles, CAN_EDIT_BOM);
  const [parts, setParts] = useState<Part[]>([]);
  const [parentPartId, setParentPartId] = useState<number | ''>('');
  const [bomType, setBomType] = useState<BomType>('EBOM');
  const [bomRevision, setBomRevision] = useState('A');
  // New BOMs start as DRAFT (as on the server): going live is a deliberate choice.
  const [status, setStatus] = useState<BomStatus>('DRAFT');
  const [effectiveFrom, setEffectiveFrom] = useState('');
  const [lines, setLines] = useState<BomLine[]>([emptyLine(10)]);
  const [savedBoms, setSavedBoms] = useState<BomHeader[]>([]);
  const [exploded, setExploded] = useState<BomExplodedNode[]>([]);
  const [explodeQty, setExplodeQty] = useState(1);
  const [flattenPhantoms, setFlattenPhantoms] = useState(false);

  useEffect(() => {
    api.get<ApiResponse<Part[]>>('/inventory').then(res => setParts(res.data.data || [])).catch(() => {});
  }, []);

  const loadBoms = async (pid: number) => {
    try {
      const res = await api.get<ApiResponse<BomHeader[]>>(`/inventory/bom/part/${pid}`);
      const list = res.data.data || [];
      setSavedBoms(list);
      const match = list.find(b => b.bomType === bomType) || list[0];
      if (match) {
        setBomType(match.bomType);
        setBomRevision(match.bomRevision);
        setStatus(match.status);
        setEffectiveFrom(match.effectiveFrom || '');
        setLines(match.lines.length > 0 ? match.lines : [emptyLine(10)]);
      } else {
        setStatus('DRAFT');
        setEffectiveFrom('');
        setLines([emptyLine(10)]);
      }
    } catch {
      setSavedBoms([]);
    }
  };

  useEffect(() => {
    if (parentPartId) {
      const p = parts.find(x => x.id === parentPartId);
      if (p?.revision) setBomRevision(p.revision);
      loadBoms(Number(parentPartId));
      setExploded([]);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [parentPartId]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!parentPartId) { toast.error('Select a parent assembly part.'); return; }
    if (lines.some(l => !l.componentPartId)) { toast.error('Pick component for every BOM line.'); return; }

    try {
      await toast.promise(
        api.post('/inventory/bom', {
          parentPartId: Number(parentPartId),
          bomType,
          bomRevision,
          status,
          effectiveFrom: effectiveFrom || undefined,
          lines: lines.map(l => ({
            lineNumber: l.lineNumber,
            componentPartId: l.componentPartId,
            quantityPer: Number(l.quantityPer),
            scrapFactorPercent: Number(l.scrapFactorPercent || 0),
            yieldPercent: Number(l.yieldPercent || 100),
            phantom: l.phantom,
            referenceDesignator: l.referenceDesignator || undefined,
          })),
        }),
        { loading: 'Saving BOM...', success: `${bomType} Rev ${bomRevision} saved`, error: (err) => apiErrorMessage(err, 'Save failed') }
      );
      loadBoms(Number(parentPartId));
    } catch {}
  };

  const handleExplode = async () => {
    if (!parentPartId) return;
    try {
      const res = await api.get<ApiResponse<BomExplodedNode[]>>(`/inventory/bom/part/${parentPartId}/explode`, {
        params: { bomType, qty: explodeQty || 1, flattenPhantoms },
      });
      setExploded(res.data.data || []);
    } catch (err: any) {
      toast.error(apiErrorMessage(err, 'No active BOM found to explode.'));
      setExploded([]);
    }
  };

  const handleCloneToMbom = async (ebomId: number) => {
    try {
      await toast.promise(
        api.post(`/inventory/bom/${ebomId}/clone-to-mbom`),
        { loading: 'Cloning EBOM -> MBOM...', success: 'MBOM draft created', error: (err) => apiErrorMessage(err, 'Clone failed') }
      );
      if (parentPartId) loadBoms(Number(parentPartId));
    } catch {}
  };

  const handleDeleteBom = async (b: BomHeader) => {
    if (!window.confirm(`Delete ${b.bomType} Rev ${b.bomRevision} (${b.status})? This cannot be undone.`)) return;
    try {
      await toast.promise(
        api.delete(`/inventory/bom/${b.id}`),
        { loading: 'Deleting BOM...', success: 'BOM deleted', error: (err) => apiErrorMessage(err, 'Delete failed') }
      );
      if (parentPartId) loadBoms(Number(parentPartId));
    } catch {}
  };

  return (
    <div className="space-y-6">
      <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 bg-indigo-600 rounded-2xl text-white"><GitBranch size={22} /></div>
          <div>
            <h1 className="text-2xl font-black text-slate-900">Multi-Level BOM (eBOM / mBOM)</h1>
            <p className="text-sm text-slate-500">Indented assemblies, scrap/yield factors, phantom flattening & alternates</p>
          </div>
        </div>
        <div className="flex items-center gap-3">
          <select value={parentPartId} onChange={e => setParentPartId(e.target.value ? Number(e.target.value) : '')}
            className="px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold min-w-[260px]">
            <option value="">Select Parent Assembly Part...</option>
            {parts.map(p => (
              <option key={p.id} value={p.id}>{p.serialNumber} · {p.name} (Rev {p.revision || 'A'})</option>
            ))}
          </select>
        </div>
      </div>

      {parentPartId && (
        <>
          {savedBoms.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {savedBoms.map(b => (
                <div key={b.id} className="flex items-center gap-2 bg-white px-3 py-2 rounded-xl border border-slate-200 text-xs font-bold">
                  <button type="button" onClick={() => { setBomType(b.bomType); setBomRevision(b.bomRevision); setStatus(b.status); setEffectiveFrom(b.effectiveFrom || ''); setLines(b.lines); }}
                    className="text-indigo-700 hover:underline">
                    {b.bomType} · Rev {b.bomRevision} ({b.status})
                  </button>
                  {canEdit && b.bomType === 'EBOM' && (
                    <button type="button" onClick={() => handleCloneToMbom(b.id)}
                      className="flex items-center gap-1 px-2 py-0.5 bg-emerald-50 text-emerald-700 rounded border border-emerald-200">
                      <Copy size={12} /> Clone to mBOM
                    </button>
                  )}
                  {canEdit && b.status !== 'ACTIVE' && (
                    <button type="button" onClick={() => handleDeleteBom(b)} title="Delete this (non-active) BOM"
                      className="flex items-center gap-1 px-2 py-0.5 bg-rose-50 text-rose-700 rounded border border-rose-200">
                      <Trash2 size={12} /> Delete
                    </button>
                  )}
                </div>
              ))}
            </div>
          )}

          <form onSubmit={handleSave} className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 space-y-4">
            <div className="grid grid-cols-1 md:grid-cols-5 gap-4">
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 block">BOM Type</label>
                <select value={bomType} onChange={e => setBomType(e.target.value as BomType)}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                  <option value="EBOM">EBOM (Engineering)</option>
                  <option value="MBOM">MBOM (Manufacturing)</option>
                </select>
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 block">Revision</label>
                <input value={bomRevision} onChange={e => setBomRevision(e.target.value.toUpperCase())}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-mono uppercase" />
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 block">Status</label>
                <select value={status} onChange={e => setStatus(e.target.value as BomStatus)}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm font-bold">
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="DRAFT">DRAFT</option>
                  <option value="OBSOLETE">OBSOLETE</option>
                </select>
              </div>
              <div>
                <label className="text-xs font-bold text-slate-500 uppercase mb-1 block">Effective From</label>
                <input type="date" value={effectiveFrom} onChange={e => setEffectiveFrom(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-sm" />
              </div>
              {canEdit ? (
              <div className="flex items-end gap-2">
                <button type="button" onClick={() => setLines([...lines, emptyLine((lines[lines.length - 1]?.lineNumber || 0) + 10)])}
                  className="px-3 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-bold flex items-center gap-1">
                  <Plus size={14} /> Add Line
                </button>
                <button type="submit"
                  className="px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-bold flex items-center gap-1.5">
                  <Save size={14} /> Save BOM
                </button>
              </div>
              ) : (
                <div className="flex items-end text-[11px] font-bold text-slate-400">Read-only: your role can view BOMs only.</div>
              )}
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                  <tr>
                    <th className="px-3 py-2 text-left">Line</th>
                    <th className="px-3 py-2 text-left">Component Part</th>
                    <th className="px-3 py-2 text-left">Qty Per</th>
                    <th className="px-3 py-2 text-left">Scrap %</th>
                    <th className="px-3 py-2 text-left">Yield %</th>
                    <th className="px-3 py-2 text-left">Ref / Find #</th>
                    <th className="px-3 py-2 text-center">Phantom</th>
                    <th className="px-3 py-2"></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {lines.map((line, idx) => (
                    <tr key={idx}>
                      <td className="px-2 py-2 w-20">
                        <input type="number" value={line.lineNumber} min={1}
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, lineNumber: Number(e.target.value) } : x))}
                          className="w-full px-2 py-1.5 bg-slate-50 border rounded-lg text-xs" />
                      </td>
                      <td className="px-2 py-2 min-w-[220px]">
                        <select value={line.componentPartId || ''}
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, componentPartId: Number(e.target.value) } : x))}
                          className="w-full px-2 py-1.5 bg-slate-50 border rounded-lg text-xs font-semibold">
                          <option value="">Select component...</option>
                          {parts.filter(p => p.id !== Number(parentPartId)).map(p => (
                            <option key={p.id} value={p.id}>{p.serialNumber} · {p.name} (Rev {p.revision || 'A'})</option>
                          ))}
                        </select>
                      </td>
                      <td className="px-2 py-2 w-24">
                        <input type="number" step="0.0001" min="0.0001" value={line.quantityPer}
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, quantityPer: Number(e.target.value) } : x))}
                          className="w-full px-2 py-1.5 bg-slate-50 border rounded-lg text-xs" />
                      </td>
                      <td className="px-2 py-2 w-24">
                        <input type="number" step="0.01" min="0" value={line.scrapFactorPercent}
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, scrapFactorPercent: Number(e.target.value) } : x))}
                          className="w-full px-2 py-1.5 bg-slate-50 border rounded-lg text-xs" />
                      </td>
                      <td className="px-2 py-2 w-24">
                        <input type="number" step="0.01" min="0.01" max="100" value={line.yieldPercent}
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, yieldPercent: Number(e.target.value) } : x))}
                          className="w-full px-2 py-1.5 bg-slate-50 border rounded-lg text-xs" />
                      </td>
                      <td className="px-2 py-2 w-32">
                        <input type="text" value={line.referenceDesignator || ''} placeholder="Item 10 / J1"
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, referenceDesignator: e.target.value } : x))}
                          className="w-full px-2 py-1.5 bg-slate-50 border rounded-lg text-xs" />
                      </td>
                      <td className="px-2 py-2 text-center">
                        <input type="checkbox" checked={line.phantom}
                          onChange={e => setLines(lines.map((x, i) => i === idx ? { ...x, phantom: e.target.checked } : x))} />
                      </td>
                      <td className="px-2 py-2 text-right">
                        <button type="button" onClick={() => setLines(lines.filter((_, i) => i !== idx))}
                          className="text-slate-300 hover:text-red-600"><Trash2 size={15} /></button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </form>

          {/* Multi-Level BOM Explosion */}
          <div className="bg-white rounded-3xl p-6 shadow-sm border border-slate-100 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2 font-black text-slate-800">
                <Layers size={18} className="text-blue-600" /> Indented BOM Explosion
              </div>
              <div className="flex items-center gap-3">
                <input type="number" min={1} value={explodeQty} onChange={e => setExplodeQty(Number(e.target.value) || 1)}
                  className="w-24 px-3 py-1.5 bg-slate-50 border rounded-lg text-xs font-bold" placeholder="Parent Qty" />
                <label className="flex items-center gap-1.5 text-xs font-bold text-slate-600">
                  <input type="checkbox" checked={flattenPhantoms} onChange={e => setFlattenPhantoms(e.target.checked)} />
                  Flatten Phantoms
                </label>
                <button type="button" onClick={handleExplode}
                  className="px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-bold flex items-center gap-1.5">
                  <RefreshCw size={14} /> Explode BOM
                </button>
              </div>
            </div>
            {exploded.length > 0 && (
              <div className="overflow-x-auto">
                <table className="w-full text-sm border-t border-slate-100">
                  <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                    <tr>
                      <th className="px-4 py-2 text-left">Level / Component</th>
                      <th className="px-4 py-2 text-left">Qty Per</th>
                      <th className="px-4 py-2 text-left">Scrap / Yield</th>
                      <th className="px-4 py-2 text-left">Extended Qty</th>
                      <th className="px-4 py-2 text-left">Approved Alternates</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    <ExplodedTreeRows nodes={exploded} />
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

export default BomManagementPage;
