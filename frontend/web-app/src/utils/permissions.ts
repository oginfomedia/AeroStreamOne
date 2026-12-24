// Frontend RBAC constants — mirrors the @PreAuthorize role lists on the backend
// controllers 1:1 (see PartController, PurchaseOrderController, NcrController,
// CapaController, SupplierController, QAController/CalibrationController/
// FaiController/CocController, ProductionOrderController, WorkOrderController).
// Single source of truth so role strings aren't hand-typed/drifting across pages.

export const CAN_MANAGE_PARTS = ['STORE_KEEPER', 'MANAGER', 'ADMIN'];
export const CAN_ISSUE_MATERIAL = ['STORE_KEEPER', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];
export const CAN_QA_DECISION = ['QA_INSPECTOR', 'MANAGER', 'ADMIN'];
export const CAN_DISPOSITION_NCR = ['QA_INSPECTOR', 'MANAGER', 'ADMIN'];
export const CAN_MANAGE_CAPA = ['QA_INSPECTOR', 'MANAGER', 'ADMIN'];
// Matches NcrController.approveMrb/rejectMrb. The backend also requires the two MRB signers to be
// one QA (MRB_QA_ROLES) + one Engineering/Manager (MRB_ENGINEERING_ROLES) — see mrbCanSecondSign.
export const CAN_MRB_APPROVE = ['QA_INSPECTOR', 'PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];
export const MRB_QA_ROLES = ['QA_INSPECTOR'];
export const MRB_ENGINEERING_ROLES = ['PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];

// Mirrors NcrServiceImpl.requireQaPlusEngineering: QA proposes + Eng approves, or Eng proposes + QA approves.
export const mrbCanSecondSign = (proposerRoles: string[] | null | undefined, myRoles: string[] | null | undefined) => {
  const p = proposerRoles ?? [];
  const me = myRoles ?? [];
  const isQa = (r: string[]) => r.some(x => MRB_QA_ROLES.includes(x));
  const isEng = (r: string[]) => r.some(x => MRB_ENGINEERING_ROLES.includes(x));
  return (isQa(p) && isEng(me)) || (isEng(p) && isQa(me));
};
export const CAN_MANAGE_PROCUREMENT = ['PROCUREMENT_OFFICER', 'MANAGER', 'ADMIN'];
// Matches PurchaseOrderController GET /api/purchase-orders — STORE_KEEPER gets read-only
// access (view POs, record gate receipt); all PO actions still need CAN_MANAGE_PROCUREMENT.
export const CAN_VIEW_PURCHASE_ORDERS = ['PROCUREMENT_OFFICER', 'STORE_KEEPER', 'MANAGER', 'ADMIN'];
// Matches ExportLicenceController's class-level @PreAuthorize (GET list).
export const CAN_VIEW_EXPORT_LICENCES = ['PROCUREMENT_OFFICER', 'QA_INSPECTOR', 'MANAGER', 'ADMIN'];
// Must match SupplierController GET /api/suppliers — anyone else gets a 403 ("Access denied" toast).
export const CAN_VIEW_SUPPLIERS = ['PROCUREMENT_OFFICER', 'QA_INSPECTOR', 'STORE_KEEPER', 'MANAGER', 'ADMIN'];
export const CAN_APPROVE_PROCUREMENT = ['MANAGER', 'ADMIN'];
export const CAN_MANAGE_ORG_SETTINGS = ['MANAGER', 'ADMIN'];
export const CAN_MANAGE_QA = ['QA_INSPECTOR', 'MANAGER', 'ADMIN'];
export const CAN_MANAGE_PRODUCTION = ['PRODUCTION_ENGINEER', 'MANAGER', 'ADMIN'];
export const CAN_CONFIRM_SUPPLIERS = ['QA_INSPECTOR', 'MANAGER', 'ADMIN'];

// Matches CustomerController/QuotationController/SalesOrderController's class-level
// @PreAuthorize (sales-service).
export const CAN_MANAGE_SALES = ['SALES_EXECUTIVE', 'SALES_MANAGER', 'MANAGER', 'ADMIN'];
// Matches SalesOrderController.approve/reject's method-level override.
export const CAN_APPROVE_SALES = ['SALES_MANAGER', 'MANAGER', 'ADMIN'];
// Matches DispatchController's class-level @PreAuthorize.
export const CAN_FULFILL_ORDERS = ['WAREHOUSE_OPERATOR', 'SALES_MANAGER', 'MANAGER', 'ADMIN'];
// Matches ReturnAuthorizationController.inspect's method-level override.
export const CAN_INSPECT_RETURNS = ['QA_INSPECTOR', 'SALES_MANAGER', 'MANAGER', 'ADMIN'];

// Matches AccountController/JournalEntryController/CostCenterController/etc.'s
// class-level @PreAuthorize (finance-service) — day-to-day journal creation/submission.
export const CAN_MANAGE_FINANCE = ['ACCOUNTANT', 'FINANCE_MANAGER', 'MANAGER', 'ADMIN'];
// Matches JournalEntryController.approve/reject/reverse and AccountingPeriodController
// close/reopen's method-level override — approvals, period close/reopen, CoA/tax/
// posting-rule/currency configuration.
export const CAN_APPROVE_FINANCE = ['FINANCE_MANAGER', 'MANAGER', 'ADMIN'];
// Matches AccountingPeriodController.lock/unlock's method-level override — locking a
// period permanently is intentionally rarer/higher-privilege than close/reopen, ADMIN only.
export const CAN_LOCK_PERIOD = ['ADMIN'];

export function hasAnyRole(userRoles: string[] | undefined | null, allowed: string[]): boolean {
  if (!userRoles || userRoles.length === 0) return false;
  return allowed.some((role) => userRoles.includes(role));
}
