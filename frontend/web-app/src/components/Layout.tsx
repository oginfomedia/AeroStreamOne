import React, { useState, useRef, useEffect } from 'react';
import { NavLink, useLocation, Outlet, useNavigate } from 'react-router-dom';
import {
  LayoutDashboard, Package, ShieldCheck, Menu, X,
  Plane, ChevronRight, Bell, LogOut, FileMinus,
  Wrench, Factory, ShoppingCart, Users, Truck, ShieldAlert, MapPin, Building2, Receipt, Route, Send, Gauge,
  FileCheck2, ClipboardList, Database, UserCog, History, Clock, Archive, Cog, HardHat, Hammer, CalendarClock,
  UserCheck, FileText, ShoppingBag, RotateCcw, BookOpen, ListTree, Workflow, Layers,
  Landmark, Coins, Percent, HandCoins, BarChart3, Banknote, Search, UserCircle, GitBranch, FileDiff, FileClock,
  Calculator, Briefcase
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useGlobalNotificationToasts } from '../hooks/useGlobalNotificationToasts';
import { UserProfileModal } from './UserProfileModal';
import api from '../api/axios';
import { PENDING_DOCS_CHANGED } from '../pages/DocumentsAwaitingRelease';

// Roles allowed to release controlled documents (matches the inventory-service endpoint).
const DOC_RELEASER_ROLES = ['PRODUCTION_ENGINEER', 'QA_INSPECTOR', 'MANAGER', 'ADMIN'];

interface Props {
  children?: React.ReactNode;
}

const navItems = [
  {
    path: '/dashboard',
    label: 'Dashboard',
    icon: <LayoutDashboard size={18} />,
    description: 'KPIs & overview',
    roles: []
  },
  {
    path: '/work-orders',
    label: 'Work Orders',
    icon: <Wrench size={18} />,
    description: 'Maintenance task management',
    roles: ['PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/mro-fleet',
    label: 'MRO Fleet & Checks',
    icon: <Plane size={18} />,
    description: 'Tail registry, A/B/C/D checks, AD/SB & MEL',
    roles: ['PRODUCTION_ENGINEER', 'MAINTENANCE_ENGINEER', 'QA_INSPECTOR', 'PRODUCTION_SUPERVISOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/mro-task-cards',
    label: 'MRO Task Cards',
    icon: <ClipboardList size={18} />,
    description: 'Routine/NRC cards & Part 66 sign-off',
    roles: ['PRODUCTION_ENGINEER', 'MAINTENANCE_ENGINEER', 'QA_INSPECTOR', 'PRODUCTION_SUPERVISOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/mro-commercial',
    label: 'MRO Release & Quotes',
    icon: <FileCheck2 size={18} />,
    description: '8130-3 / Form 1, T&M/NTE quotes & core/warranty',
    roles: ['PRODUCTION_ENGINEER', 'MAINTENANCE_ENGINEER', 'QA_INSPECTOR', 'PRODUCTION_SUPERVISOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/suppliers',
    label: 'Suppliers',
    icon: <Users size={18} />,
    description: 'Vendor management',
    roles: ['PROCUREMENT_OFFICER', 'QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/purchase-orders',
    label: 'Purchase Orders',
    icon: <ShoppingCart size={18} />,
    description: 'Procurement tracking',
    roles: ['PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/vendor-invoices',
    label: 'Vendor Invoices',
    icon: <Receipt size={18} />,
    description: 'Three-way match & AP',
    roles: ['PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/purchase-requisitions',
    label: 'Purchase Requisitions',
    icon: <ShoppingCart size={18} />,
    description: 'Quotation module',
    roles: ['PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/rfqs',
    label: 'RFQs',
    icon: <Send size={18} />,
    description: 'Quotations & award',
    roles: ['PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/debit-notes',
    label: 'Debit Notes',
    icon: <FileMinus size={18} />,
    description: 'Vendor returns & AP credit',
    roles: ['PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/locations',
    label: 'Locations',
    icon: <MapPin size={18} />,
    description: 'Storage location master',
    roles: ['STORE_KEEPER', 'PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/material-receipts',
    label: 'Material Receipts',
    icon: <Truck size={18} />,
    description: 'Gate entry → GRN',
    roles: ['STORE_KEEPER', 'PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/inventory',
    label: 'Inventory',
    icon: <Package size={18} />,
    description: 'Parts & stock ledger',
    roles: ['STORE_KEEPER', 'PROCUREMENT_OFFICER', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/bom',
    label: 'BOM (eBOM / mBOM)',
    icon: <GitBranch size={18} />,
    description: 'Indented BOM & alternates',
    roles: ['STORE_KEEPER', 'PROCUREMENT_OFFICER', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/mrp',
    label: 'MRP Planning',
    icon: <Layers size={18} />,
    description: 'Gross-to-net shortages & forecasts',
    roles: ['PRODUCTION_ENGINEER', 'PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/ecn',
    label: 'ECN / ECO',
    icon: <FileDiff size={18} />,
    description: 'Revision change control',
    roles: ['PRODUCTION_ENGINEER', 'QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/documents/pending-release',
    label: 'Docs Awaiting Release',
    icon: <FileClock size={18} />,
    description: 'Drawings & programs to review',
    roles: DOC_RELEASER_ROLES,
    badge: 'pendingDocs' as const
  },
  {
    path: '/qa',
    label: 'QA Inspection',
    icon: <ShieldCheck size={18} />,
    description: 'Compliance decisions',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/fai',
    label: 'First Article',
    icon: <FileCheck2 size={18} />,
    description: 'AS9102-lite FAI records',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },

  {
    path: '/ncr',
    label: 'NCR',
    icon: <ShieldAlert size={18} />,
    description: 'Non-conformance disposition',
    roles: ['QA_INSPECTOR', 'STORE_KEEPER', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/capa',
    label: 'CAPA',
    icon: <ClipboardList size={18} />,
    description: 'Corrective & preventive actions',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/audits',
    label: 'Quality Audits',
    icon: <ShieldCheck size={18} />,
    description: 'Internal, customer & AS9100 audits',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/calibration',
    label: 'Calibration',
    icon: <Gauge size={18} />,
    description: 'Gauge & tool due dates',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/inspection-records',
    label: 'Inspection Records',
    icon: <Archive size={18} />,
    description: 'Full QA history, any status',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/sla-tracking',
    label: 'SLA & Overdue',
    icon: <Clock size={18} />,
    description: 'Overdue CAPAs & escalated approvals',
    roles: ['QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/production',
    label: 'Production',
    icon: <Factory size={18} />,
    description: 'Manufacturing order tracking',
    roles: ['PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/machines',
    label: 'Machines',
    icon: <Cog size={18} />,
    description: 'Machine registry & maintenance',
    roles: ['PRODUCTION_SUPERVISOR', 'MAINTENANCE_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/employees',
    label: 'Employees',
    icon: <HardHat size={18} />,
    description: 'Employee roster & skills',
    roles: ['PRODUCTION_SUPERVISOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/tooling',
    label: 'Tooling',
    icon: <Hammer size={18} />,
    description: 'Cutting tools, fixtures & jigs',
    roles: ['PRODUCTION_SUPERVISOR', 'MAINTENANCE_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/scheduling',
    label: 'Scheduling',
    icon: <CalendarClock size={18} />,
    description: 'Advance machine & employee reservations',
    roles: ['PRODUCTION_SUPERVISOR', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/routing-templates',
    label: 'Routing Templates',
    icon: <Route size={18} />,
    description: 'Per-part operation sequences',
    roles: ['PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/costing',
    label: 'Job Costing & WIP',
    icon: <Calculator size={18} />,
    description: 'Standard vs actual cost, scrap & WIP',
    roles: ['PRODUCTION_ENGINEER', 'ACCOUNTANT', 'FINANCE_MANAGER', 'SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/customers',
    label: 'Customers',
    icon: <UserCheck size={18} />,
    description: 'Customer master data',
    roles: ['SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/quotations',
    label: 'Quotations',
    icon: <FileText size={18} />,
    description: 'Customer proposals & approval',
    roles: ['SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/sales-orders',
    label: 'Sales Orders',
    icon: <ShoppingBag size={18} />,
    description: 'Approval, ATP, allocation & dispatch',
    roles: ['SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/contracts',
    label: 'Contracts & EVM',
    icon: <Briefcase size={18} />,
    description: 'CLINs, milestones & earned value',
    roles: ['SALES_EXECUTIVE', 'SALES_MANAGER', 'ACCOUNTANT', 'FINANCE_MANAGER', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/returns',
    label: 'Returns',
    icon: <RotateCcw size={18} />,
    description: 'RMA receive & inspect',
    roles: ['SALES_EXECUTIVE', 'SALES_MANAGER', 'WAREHOUSE_OPERATOR', 'QA_INSPECTOR', 'MANAGER', 'ADMIN']
  },
  {
    path: '/journal-entries',
    label: 'Journal Entries',
    icon: <BookOpen size={18} />,
    description: 'General Ledger postings',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/chart-of-accounts',
    label: 'Chart of Accounts',
    icon: <ListTree size={18} />,
    description: 'Accounting buckets tree',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/financial-periods',
    label: 'Financial Periods',
    icon: <CalendarClock size={18} />,
    description: 'Fiscal years & period locks',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/posting-rules',
    label: 'Posting Rules',
    icon: <Workflow size={18} />,
    description: 'Event-driven auto-posting',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-master-data',
    label: 'Finance Master Data',
    icon: <Landmark size={18} />,
    description: 'Orgs, plants, cost/profit centers',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-currency',
    label: 'Multi-Currency',
    icon: <Coins size={18} />,
    description: 'Currencies, rates, revaluation',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-tax',
    label: 'Tax',
    icon: <Percent size={18} />,
    description: 'Categories, jurisdictions, rates',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-ap-ar',
    label: 'AP / AR & Clearing',
    icon: <HandCoins size={18} />,
    description: 'Payable & receivable ledgers, aging & clearing',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-customer-invoices',
    label: 'Customer Invoices',
    icon: <Receipt size={18} />,
    description: 'AR billing, due dates & cash collection',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-cash-receipts',
    label: 'Cash Receipts & Memos',
    icon: <Coins size={18} />,
    description: 'Incoming payments & AR credit memos',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-supplier-payments',
    label: 'Supplier Payments',
    icon: <Banknote size={18} />,
    description: 'Pay down what you owe suppliers',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/finance-reports',
    label: 'Finance Summary',
    icon: <BarChart3 size={18} />,
    description: 'Posting rates & outstanding balances',
    roles: ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN']
  },
  {
    path: '/notifications',
    label: 'Notifications',
    icon: <Bell size={18} />,
    description: 'Alerts & event feed',
    roles: []
  },
  {
    path: '/admin/users',
    label: 'User Management',
    icon: <UserCog size={18} />,
    description: 'Create staff accounts & assign roles',
    roles: ['ADMIN']
  },
  {
    path: '/org-settings',
    label: 'Org Settings',
    icon: <Building2 size={18} />,
    description: 'Letterhead & PO defaults',
    roles: ['MANAGER', 'ADMIN']
  },
  {
    path: '/approval-matrix',
    label: 'Approval Matrix',
    icon: <ShieldCheck size={18} />,
    description: 'PO approval bands & roles',
    roles: ['MANAGER', 'ADMIN']
  },
  {
    path: '/master-data-reports',
    label: 'Master Data Reports',
    icon: <Database size={18} />,
    description: 'Inactive, duplicate & change-history records',
    roles: ['MANAGER', 'ADMIN']
  },
  {
    path: '/approval-reports',
    label: 'Approval Reports',
    icon: <ClipboardList size={18} />,
    description: 'Pending approvals, SLA compliance, turnaround time',
    roles: ['MANAGER', 'ADMIN']
  },
  {
    path: '/operations-analytics',
    label: 'Operations Analytics',
    icon: <BarChart3 size={18} />,
    description: 'Inventory value, yield, QA & sales KPIs',
    roles: ['MANAGER', 'ADMIN']
  },
  {
    path: '/aerospace-kpis',
    label: 'Aerospace KPIs',
    icon: <Gauge size={18} />,
    description: 'OTIF, FPY, COPQ, PPM, Book-to-Bill & Util',
    roles: ['MANAGER', 'ADMIN', 'PRODUCTION_ENGINEER', 'QA_INSPECTOR', 'PROCUREMENT_OFFICER', 'SALES_MANAGER', 'FINANCE_MANAGER']
  },
  {
    path: '/audit-trail',
    label: 'Audit Trail',
    icon: <History size={18} />,
    description: 'Who changed what, when',
    roles: ['MANAGER', 'ADMIN']
  },
];

const Layout = ({ children }: Props) => {
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [navSearch, setNavSearch] = useState('');
  const searchInputRef = useRef<HTMLInputElement>(null);
  const navigate = useNavigate();
  const location = useLocation();
  const { user, hasRole, logout } = useAuth();
  useGlobalNotificationToasts();

  // Count of controlled documents waiting for release, shown as a badge in the sidebar.
  const canReleaseDocs = DOC_RELEASER_ROLES.some(r => hasRole(r));
  const [pendingDocs, setPendingDocs] = useState(0);
  useEffect(() => {
    if (!canReleaseDocs) return;
    let cancelled = false;
    const refresh = () => {
      api.get('/inventory/documents/pending-release/count')
        .then(res => { if (!cancelled) setPendingDocs(Number(res.data.data) || 0); })
        .catch(() => {});
    };
    refresh();
    const timer = window.setInterval(refresh, 60000);
    window.addEventListener(PENDING_DOCS_CHANGED, refresh);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
      window.removeEventListener(PENDING_DOCS_CHANGED, refresh);
    };
  }, [canReleaseDocs, location.pathname]);

  const visibleNavItems = navItems.filter(item =>
    !item.roles.length ||
    !user?.roles ||
    user.roles.length === 0 ||
    item.roles.some(role => hasRole(role)) 
);
const query = navSearch.trim().toLowerCase();
const filteredNavItems = query ? visibleNavItems.filter(item =>
  item.label.toLowerCase().includes(query) ||
  item.description.toLowerCase().includes(query)
) : visibleNavItems;

//press ctrl+k to focus the search input
useEffect(() => {
  const onKeyDown = (e: KeyboardEvent) => {
    if((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      setSidebarOpen(true);
      searchInputRef.current?.focus();
    }
  };
  window.addEventListener('keydown', onKeyDown);
  return () => window.removeEventListener('keydown', onKeyDown);
}, []);

const mainRef = useRef<HTMLDivElement>(null);  
//reset scroll position to the top every time the route changes - otherwise
//this <main> element (which never unmounts, only its page content does)
//keeps whatevery scroll position the previous page was left at.
useEffect(() => {
  mainRef.current?.scrollTo({ top: 0 });
}, [location.pathname])

  return (
    <div className="h-screen bg-slate-50 flex">

      {/* Mobile overlay */}
      {sidebarOpen && (
        <div
          className="fixed inset-0 bg-slate-900/50 z-20 lg:hidden"
          onClick={() => setSidebarOpen(false)}
        />
      )}

      {/* Sidebar */}
      <aside className={`
        fixed top-0 left-0 h-full w-64 bg-slate-900 z-30 flex flex-col
        transform transition-transform duration-300 ease-in-out
        ${sidebarOpen ? 'translate-x-0' : '-translate-x-full'}
        lg:translate-x-0 lg:static lg:z-auto
      `}>

        {/* Logo */}
        <div className="p-6 border-b border-slate-800">
          <div className="flex items-center gap-3">
            <div className="p-2 bg-blue-600 rounded-xl">
              <Plane size={20} className="text-white" />
            </div>
            <div>
              <div className="font-black text-white text-sm tracking-tight">AEROSTREAM ONE</div>
              <div className="text-[10px] text-slate-500 font-bold uppercase tracking-widest">
                Inventory & QA
              </div>
            </div>
          </div>
        </div>

        {/* Sidebar Search */}
        <div className="px-4 pt-3 pb-2 border-b border-slate-800">
          <div className="relative">
            <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500 pointer-events-none" />
            <input
              ref={searchInputRef}
              type="text"
              value={navSearch}
              onChange={(e) => setNavSearch(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && filteredNavItems.length > 0) {
                  navigate(filteredNavItems[0].path);
                  setSidebarOpen(false);
                } else if (e.key === 'Escape') {
                  setNavSearch('');
                }
              }}
              placeholder="Search pages... (Ctrl+K)"
              className="w-full pl-8 pr-8 py-2 bg-slate-800 text-slate-100 placeholder-slate-500 border border-slate-700 rounded-xl text-xs focus:outline-none focus:border-blue-500"
            />
            {navSearch && (
              <button
                type="button"
                onClick={() => setNavSearch('')}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-white"
                title="Clear search"
              >
                <X size={14} />
              </button>
            )}
          </div>
        </div>

        {/* Navigation */}
                <nav className="flex-1 min-h-0 overflow-y-auto no-scrollbar p-4 space-y-1">
          {filteredNavItems.length === 0 ? (
            <div className="px-4 py-8 text-center text-xs text-slate-500 font-semibold">
              No pages match "{navSearch}"
            </div>
          ) : (
            filteredNavItems.map(item => (
              <NavLink
                key={item.path}
                to={item.path}
                onClick={() => setSidebarOpen(false)}
                className={({ isActive }) => `
                  flex items-center gap-3 px-4 py-3 rounded-2xl transition-all group
                  ${isActive
                    ? 'bg-blue-600 text-white shadow-lg shadow-blue-900/50'
                    : 'text-slate-400 hover:bg-slate-800 hover:text-white'
                  }
                `}
              >
                <span className="shrink-0">{item.icon}</span>
                <div className="flex-1 min-w-0">
                  <div className="font-bold text-sm flex items-center gap-2">
                    {item.label}
                    {item.badge === 'pendingDocs' && pendingDocs > 0 && (
                      <span className="min-w-[20px] px-1.5 py-0.5 rounded-full bg-amber-500 text-white text-[10px] font-black text-center"
                        title={`${pendingDocs} document(s) awaiting release`}>
                        {pendingDocs > 99 ? '99+' : pendingDocs}
                      </span>
                    )}
                  </div>
                  <div className="text-[10px] opacity-60 font-medium truncate">{item.description}</div>
                </div>
                <ChevronRight size={14} className="opacity-30 group-hover:opacity-60 transition-opacity" />
              </NavLink>
            ))
          )}
        </nav>

        {/* Footer */}
        <div className="shrink-0 border-t border-slate-800 px-4 py-3 text-center text-[10px] text-slate-500 font-medium">
          Designed and developed by LiteCode
        </div>
      </aside>

      {/* Main content */}
      <div className="flex-1 flex flex-col min-w-0 min-h-0">

        {/* Top bar */}
        <header className="bg-white border-b border-slate-100 px-6 py-4 flex items-center gap-4 sticky top-0 z-10">
          <button
            onClick={() => setSidebarOpen(true)}
            className="lg:hidden p-2 text-slate-400 hover:text-slate-700 hover:bg-slate-100 rounded-xl transition-colors"
          >
            {sidebarOpen ? <X size={20} /> : <Menu size={20} />}
          </button>

          {/* Breadcrumb */}
          <div className="flex items-center gap-2 text-sm flex-1">
            <span className="text-slate-400 font-medium">ERP</span>
            <ChevronRight size={14} className="text-slate-300" />
            <span className="font-black text-slate-900 capitalize">
              {location.pathname === '/dashboard' && 'Dashboard'}
              {location.pathname === '/inventory' && 'Inventory'}
              {location.pathname === '/bom' && 'BOM Management (eBOM / mBOM)'}
              {location.pathname === '/bom' && 'BOM (eBOM / mBOM)'}
              {location.pathname === '/mrp' && 'MRP Planning Workbench'}
              {location.pathname === '/ecn' && 'ECN / ECO Configuration Control'}
              {location.pathname === '/qa' && 'QA Inspection'}
              {location.pathname === '/fai' && 'First Article Inspection'}
              {location.pathname === '/notifications' && 'Notifications'}
              {location.pathname === '/production' && 'Production'}
              {location.pathname === '/machines' && 'Machine Maintenance'}
              {location.pathname === '/employees' && 'Employee Directory'}
              {location.pathname === '/tooling' && 'Tooling & Fixtures'}
              {location.pathname === '/scheduling' && 'Machine & Employee Scheduling'}
              {location.pathname === '/routing-templates' && 'Routing Templates'}
              {location.pathname === '/suppliers' && 'Suppliers'}
              {location.pathname === '/purchase-orders' && 'Purchase Orders'}
              {location.pathname === '/locations' && 'Locations'}
              {location.pathname === '/material-receipts' && 'Material Receipts'}
              {location.pathname === '/ncr' && 'Non-Conformance Reports'}
              {location.pathname === '/capa' && 'CAPA'}
              {location.pathname === '/calibration' && 'Gauge & Tool Calibration'}
              {location.pathname === '/inspection-records' && 'Inspection Records'}
              {location.pathname === '/admin/users' && 'User Management'}
              {location.pathname === '/org-settings' && 'Organization Settings'}
              {location.pathname === '/approval-matrix' && 'Approval Matrix'}
              {location.pathname === '/vendor-invoices' && 'Vendor Invoices'}
              {location.pathname === '/debit-notes' && 'Debit Notes'}
              {location.pathname === '/customers' && 'Customers'}
              {location.pathname === '/quotations' && 'Quotations'}
              {location.pathname === '/sales-orders' && 'Sales Orders'}
              {location.pathname === '/returns' && 'Customer Returns'}
              {location.pathname === '/journal-entries' && 'Journal Entries'}
              {location.pathname === '/chart-of-accounts' && 'Chart of Accounts'}
              {location.pathname === '/financial-periods' && 'Financial Periods'}
              {location.pathname === '/posting-rules' && 'Posting Rules'}
              {location.pathname === '/finance-master-data' && 'Finance Master Data'}
              {location.pathname === '/finance-currency' && 'Multi-Currency'}
              {location.pathname === '/finance-tax' && 'Tax'}
              {location.pathname === '/finance-ap-ar' && 'AP / AR'}
              {location.pathname === '/finance-supplier-payments' && 'Supplier Payments'}
              {location.pathname === '/finance-reports' && 'Finance Summary'}
              {location.pathname.includes('/transactions') && 'Transaction History'}
            </span>
          </div>

      <button
         onClick={() => setProfileOpen(true)}
         className="flex items-center gap-2 px-3 py-1.5 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl transition-colors text-sm"
         title="View Profile & Change Password"
       >
         <UserCircle size={18} className="text-blue-600" />
         <div className="hidden sm:block text-left leading-tight">
           <div className="font-bold text-xs text-slate-800">
             {user?.fullName || user?.username || 'Profile'}
           </div>
           <div className="text-[10px] text-slate-500 font-semibold">
             {user?.roles?.[0] || 'USER'}
           </div>
         </div>
       </button>

       <button
         onClick={logout}
         className="flex items-center gap-2 px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-600 hover:text-slate-800 rounded-xl transition-colors font-bold text-sm"
       >
         <LogOut size={16} />
         <span className="hidden sm:inline">Logout</span>
       </button>
     </header>
          

        {/* Page content */}
        <main ref={mainRef} className="flex-1 p-6 overflow-auto">
          {children || <Outlet />}
        </main>
      </div>
         <UserProfileModal isOpen={profileOpen} onClose={() => setProfileOpen(false)} />
    </div>
  );
};

export default Layout;
