import React, { useEffect, useState, useCallback } from 'react';
import { ShieldCheck, RefreshCw, ChevronDown, ChevronRight, Search } from 'lucide-react';
import api from '../api/axios';
import procurementApi from '../api/procurementAxios';
import { AuditLogEntry, AuditLogRow, AuditServiceKey } from '../types/audit';
import toast from 'react-hot-toast';
import qaApi from '../api/qaAxios';
import workOrderApi from '../api/workOrderAxios';
import productionApi from '../api/productionAxios';
import productionResourceApi from '../api/productionResourceAxios';
import salesApi from '../api/salesAxios';
import financeApi from '../api/financeAxios';

const ENTITY_TYPES: Record<AuditServiceKey, string[]> = {
  inventory: ['Part', 'NCR', 'MaterialReceipt'],
  procurement: ['PurchaseOrder', 'PurchaseRequisition'],
  qa: ['Inspection', 'Equipment', 'CalibrationRecord', 'Fail', 'Coc'],
  order: ['WorkOrder'],
  production: ['RoutingTemplate', 'ProductionOrder', 'ShopFloorNcr'],
  productionResource: ['Employee', 'Machine', 'Tooling', 'Shift'],
  sales: ['Customer', 'Quotation', 'SalesOrder', 'Dispatch', 'ReturnAuthorization'],
  finance: ['JournalEntry', 'Account', 'PostingRule', 'AccountingPeriod', 'FiscalYear', 'CostCenter', 'ProfitCenter',
    'Currency', 'ExchangeRate', 'TaxRate', 'TaxCategory', 'TaxJurisdiction', 'InvoiceMatch', 'SupplierPayment',
    'CollectionActivity', 'Organization', 'Plant'],
};

const actionColor = (action: string) => {
  if (action.includes('REJECT')) return 'bg-rose-100 text-rose-700';
  if (action.includes('APPROVE')) return 'bg-emerald-100 text-emerald-700';
  if (action === 'CREATE') return 'bg-indigo-100 text-indigo-700';
  if (action === 'UPDATE') return 'bg-amber-100 text-amber-700';
  return 'bg-slate-100 text-slate-700';
};

const AuditTrail: React.FC = () => {
  const [rows, setRows] = useState<AuditLogRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [serviceFilter, setServiceFilter] = useState<'all' | AuditServiceKey>('all');
  const [entityTypeFilter, setEntityTypeFilter] = useState<string>('all');
  const [search, setSearch] = useState('');
  const [expanded, setExpanded] = useState<number | null>(null);

  const fetchAll = useCallback(async () => {
    setLoading(true);
    try {
      const [invRes, procRes, qaRes, orderRes, productionRes, productionResourceRes, salesRes, financeRes] = await Promise.allSettled([
        // Each service has its own gateway address (all services serve /api/audit-log,
        // which one gateway can't route by path alone — see api-gateway application.yaml)
        api.get<AuditLogEntry[]>('/audit/inventory'),
        procurementApi.get<AuditLogEntry[]>('/v1/audit/procurement'),
        qaApi.get<AuditLogEntry[]>('/audit/qa'),
        workOrderApi.get<AuditLogEntry[]>('/audit/work-orders'),
        productionApi.get<AuditLogEntry[]>('/audit/production'),
        productionResourceApi.get<AuditLogEntry[]>('/audit/production-resource'),
        salesApi.get<AuditLogEntry[]>('/audit/sales'),
        financeApi.get<AuditLogEntry[]>('/audit/finance'),
      ]);

      const invRows: AuditLogRow[] =
        invRes.status === 'fulfilled' ? invRes.value.data.map(r => ({ ...r, service: 'inventory' as const })) : [];
      const procRows: AuditLogRow[] =
        procRes.status === 'fulfilled' ? procRes.value.data.map(r => ({ ...r, service: 'procurement' as const })) : [];
      const qaRows: AuditLogRow[] =
        qaRes.status === 'fulfilled' ? qaRes.value.data.map(r => ({ ...r, service: 'qa' as const })) : [];
      const orderRows: AuditLogRow[] =
        orderRes.status === 'fulfilled' ? orderRes.value.data.map(r => ({ ...r, service: 'order' as const })) : [];
      const productionRows: AuditLogRow[] =
        productionRes.status === 'fulfilled' ? productionRes.value.data.map(r => ({ ...r, service: 'production' as const })) : [];
      const productionResourceRows: AuditLogRow[] =
        productionResourceRes.status === 'fulfilled' ? productionResourceRes.value.data.map(r => ({ ...r, service: 'productionResource' as const })) : [];
      const salesRows: AuditLogRow[] =
        salesRes.status === 'fulfilled' ? salesRes.value.data.map(r => ({ ...r, service: 'sales' as const })) : [];
      const financeRows: AuditLogRow[] =
        financeRes.status === 'fulfilled' ? financeRes.value.data.map(r => ({ ...r, service: 'finance' as const })) : [];

      // One message listing every service whose log couldn't be loaded (usually: not running)
      const unavailable = [
        [invRes, 'Inventory'], [procRes, 'Procurement'], [qaRes, 'QA'],
        [orderRes, 'Work Order'], [productionRes, 'Production'], [productionResourceRes, 'Production Resource'],
        [salesRes, 'Sales'], [financeRes, 'Finance'],
      ].filter(([res]) => (res as PromiseSettledResult<unknown>).status === 'rejected').map(([, name]) => name as string);
      if (unavailable.length === 8) {
        toast.error('No audit logs could be loaded — are the services running?');
      } else if (unavailable.length > 0) {
        toast(`Audit log not available from: ${unavailable.join(', ')} (service not running?)`, { icon: 'ℹ️' });
      }

      setRows([...invRows, ...procRows, ...qaRows, ...orderRows, ...productionRows, ...productionResourceRows,
        ...salesRows, ...financeRows]
        .sort((a, b) => b.timestamp.localeCompare(a.timestamp)));
    } catch {
      toast.error('Failed to load audit trail');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { fetchAll(); }, [fetchAll]);

  const filtered = rows.filter(r => {
    if (serviceFilter !== 'all' && r.service !== serviceFilter) return false;
    if (entityTypeFilter !== 'all' && r.entityType !== entityTypeFilter) return false;
    if (search && !`${r.actor} ${r.entityType} ${r.entityId} ${r.action}`.toLowerCase().includes(search.toLowerCase())) return false;
    return true;
  });

  const availableEntityTypes = serviceFilter === 'all'
    ? [...ENTITY_TYPES.inventory, ...ENTITY_TYPES.procurement, ...ENTITY_TYPES.qa, ...ENTITY_TYPES.order, ...ENTITY_TYPES.production, ...ENTITY_TYPES.productionResource]
    : ENTITY_TYPES[serviceFilter];

  return (
    <div className="p-6 space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-black flex items-center gap-2"><ShieldCheck className="text-indigo-600" /> Audit Trail</h1>
          <p className="text-sm text-slate-500">Who did what, when — every CREATE/UPDATE/APPROVE/REJECT across Inventory & Procurement</p>
        </div>
        <button onClick={fetchAll} className="flex items-center gap-2 px-4 py-2 rounded-xl bg-indigo-600 text-white text-sm font-bold hover:bg-indigo-700">
          <RefreshCw size={16} className={loading ? 'animate-spin' : ''} /> Refresh
        </button>
      </div>

      <div className="flex flex-wrap gap-3">
        <select value={serviceFilter} onChange={e => { setServiceFilter(e.target.value as any); setEntityTypeFilter('all'); }}
          className="px-3 py-2 rounded-lg border border-slate-200 text-sm">
          <option value="all">All Services</option>
          <option value="inventory">Inventory</option>
          <option value="procurement">Procurement</option>
          <option value="qa">QA</option>
          <option value="order">Work Order</option>
          <option value="production">Production</option>
          <option value="productionResource">Production Resources</option>
          <option value="sales">Sales</option>
          <option value="finance">Finance</option>
        </select>
        <select value={entityTypeFilter} onChange={e => setEntityTypeFilter(e.target.value)}
          className="px-3 py-2 rounded-lg border border-slate-200 text-sm">
          <option value="all">All Entity Types</option>
          {availableEntityTypes.map(t => <option key={t} value={t}>{t}</option>)}
        </select>
        <div className="relative flex-1 min-w-[200px]">
          <Search size={16} className="absolute left-3 top-2.5 text-slate-400" />
          <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search actor, entity, action..."
            className="w-full pl-9 pr-3 py-2 rounded-lg border border-slate-200 text-sm" />
        </div>
      </div>

      <div className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
        <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="bg-slate-50 border-b border-slate-200">
            <tr className="text-xs uppercase tracking-wider text-slate-500">
              <th className="text-left px-4 py-3 w-8"></th>
              <th className="text-left px-4 py-3">Timestamp</th>
              <th className="text-left px-4 py-3">Service</th>
              <th className="text-left px-4 py-3">Entity</th>
              <th className="text-left px-4 py-3">Action</th>
              <th className="text-left px-4 py-3">Actor</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {filtered.map(row => (
              <React.Fragment key={`${row.service}-${row.id}`}>
                <tr className="hover:bg-slate-50/50 cursor-pointer" onClick={() => setExpanded(expanded === row.id ? null : row.id)}>
                  <td className="px-4 py-3">{expanded === row.id ? <ChevronDown size={14} /> : <ChevronRight size={14} />}</td>
                  <td className="px-4 py-3 text-slate-600">{new Date(row.timestamp).toLocaleString()}</td>
                  <td className="px-4 py-3 capitalize">{row.service}</td>
                  <td className="px-4 py-3 font-semibold">{row.entityType} #{row.entityId}</td>
                  <td className="px-4 py-3">
                    <span className={`px-2.5 py-1 text-[11px] font-black uppercase rounded-full ${actionColor(row.action)}`}>{row.action}</span>
                  </td>
                  <td className="px-4 py-3">{row.actor}</td>
                </tr>
                {expanded === row.id && (
                  <tr>
                    <td colSpan={6} className="px-4 py-4 bg-slate-50">
                      <div className="grid grid-cols-2 gap-4">
                        <div>
                          <div className="text-xs font-bold text-slate-500 mb-1">PREVIOUS VALUE</div>
                          <pre className="text-xs bg-white border border-slate-200 rounded-lg p-3 overflow-auto max-h-64">{row.previousValue ? JSON.stringify(JSON.parse(row.previousValue), null, 2) : '—'}</pre>
                        </div>
                        <div>
                          <div className="text-xs font-bold text-slate-500 mb-1">NEW VALUE</div>
                          <pre className="text-xs bg-white border border-slate-200 rounded-lg p-3 overflow-auto max-h-64">{row.newValue ? JSON.stringify(JSON.parse(row.newValue), null, 2) : '—'}</pre>
                        </div>
                      </div>
                    </td>
                  </tr>
                )}
              </React.Fragment>
            ))}
            {!loading && filtered.length === 0 && (
              <tr><td colSpan={6} className="text-center py-10 text-slate-400">No audit records match these filters.</td></tr>
            )}
          </tbody>
        </table>
        </div>
      </div>
    </div>
  );
};

export default AuditTrail;

