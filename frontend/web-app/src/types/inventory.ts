// ============================================================
// Matches: PartResponseDTO.java
// ============================================================
export type ProcurementType = 'BUY' | 'MAKE' | 'MAKE_OR_BUY';

export const PROCUREMENT_TYPE_OPTIONS: { value: ProcurementType; label: string; hint: string }[] = [
  { value: 'BUY', label: 'Buy', hint: 'Purchased from a supplier (raw material, bought-out part, consumable).' },
  { value: 'MAKE', label: 'Make', hint: 'Manufactured in-house via a Production Order. Cannot be put on a PR / PO.' },
  { value: 'MAKE_OR_BUY', label: 'Make or Buy', hint: 'Usually made in-house but may also be purchased.' },
];

// A part can go on a Purchase Requisition / PO unless it is MAKE (missing = BUY).
export const isPurchasable = (p: { procurementType?: ProcurementType | null }) => p.procurementType !== 'MAKE';

export interface Part {
  id: number;
  name: string;
  serialNumber: string;
  batchNumber: string | null;
  quantity: number | null;
  // Arrived but not yet QA-approved — excluded from `quantity` above until dispositioned.
  pendingQaQuantity: number | null;
  location: string | null;
  partType: string | null;
  // BUY = purchased, MAKE = built in-house (never on a PR/PO), MAKE_OR_BUY = either.
  procurementType?: ProcurementType | null;
  criticality: string | null;
  reorderLevel: number | null;
  status: string | null;
  qaRemarks: string | null;
  expiryDate: string | null;
  manufacturedAt?: string | null;

  // Item-master pricing (reference values shown when adding this part to a
  // Work Order — not tied to any specific PO's negotiated price).
  unitPrice: number | null;
  taxRatePercent: number | null;
  hsnCode: string | null;
  description: string | null;

  // Module 1 (PLM): Engineering Revision & Effectivity
  revision?: string | null;
  drawingNumber?: string | null;
  specification?: string | null;
  effectivityFromDate?: string | null;
  effectivitySerialFrom?: string | null;
  effectivitySerialTo?: string | null;

  // Module 5 (Step 5A): Trade Compliance & Export Control Classification
  exportControlled?: boolean;
  exportControlRegime?: 'NONE' | 'EAR' | 'ITAR';
  eccnOrUsmlCode?: string | null;
  minimumClearanceLevel?: 'STANDARD' | 'EXPORT_CONTROLLED' | 'ITAR_RESTRICTED';

  // Planning levels (ITM-BR-006: minStock <= reorderLevel <= maxStock)
  minStock: number | null;
  maxStock: number | null;
  safetyStock: number | null;
  leadTimeDays: number | null;

  // Item lifecycle: ACTIVE, INACTIVE, DISCONTINUED
  itemStatus: string | null;

  // Tracking flags (ITM-BR-002, ITM-BR-003, GRN-FR-003)
  batchRequired: boolean;
  serialRequired: boolean;
  expiryTracking: boolean;
  shelfLifeDays: number | null;
  qcRequired: boolean;
  lifeLimited?: boolean;
  lifeLimitHours?: number | null;
  lifeLimitCycles?: number | null;
  lifeLimitDays?: number | null;
  outTimeTracked?: boolean;
  maxOutTimeMinutes?: number | null;
  storageTempRange?: string | null;

  // Soft reference to procurement-service's Supplier — used to auto-raise a DRAFT PO
  // when a Work Order needs more of this part than is currently APPROVED in stock.
  preferredSupplierId: number | null;

  // Set only on GRN receipt responses (system-generated, GRN-FR-001)
  grnNumber?: string | null;

  // Set only on issue-to-production responses — open the printable Material Issue
  // Receipt immediately after a successful issue.
  materialIssueRecordId?: number | null;
  issueNumber?: string | null;

  // Authoritative per-batch/status breakdown — a part can have APPROVED, PENDING_QA,
  // RESERVED and REJECTED stock at the same time, across different batches. The
  // fields above (batchNumber/quantity/status/location/expiryDate) are only ever an
  // APPROVED-stock summary; anything needing to see non-APPROVED stock (e.g. the QA
  // queue) must read this list instead.
  balances: StockBalance[];
}

// ============================================================
// Matches: StockBalanceDTO.java
// ============================================================
export interface StockBalance {
  batchNumber: string;
  status: string;
  quantity: number;
  location: string | null;
  expiryDate: string | null;
  manufacturedAt?: string | null;
  poNumber: string | null;
  outTimeState?: string | null;
  totalOutMinutes?: number | null;
  effectiveLimitMinutes?: number | null;
  remainingOutMinutes?: number | null;
  outTimeExpired?: boolean;
}

// ============================================================
// Matches: StockSerialDTO.java (inventory-service, Module 2 Step 2A)
// ============================================================
export interface StockSerial {
  id: number;
  partId: number;
  serialNumber: string;
  batchNumber: string;
  heatLotNumber: string | null;
  status: 'PENDING_QA' | 'APPROVED' | 'RESERVED' | 'ISSUED' | 'REJECTED' | 'SCRAPPED';
  location: string | null;
  poNumber: string | null;
  grnNumber: string | null;
  sourceProductionOrderRef: string | null;
  manufacturedAt: string | null;
  expiryDate: string | null;
  issueRecordId: number | null;
  issuedToOrderRef: string | null;
  issuedAt: string | null;
  createdAt: string;
  tsnHours?: number | null;
  csnCycles?: number | null;
  tsoHours?: number | null;
  csoCycles?: number | null;
  lastOverhauledAt?: string | null;
  backToBirthRef?: string | null;
  installedOnRef?: string | null;
  remainingHours?: number | null;
  remainingCycles?: number | null;
  remainingDays?: number | null;
  lifeExpired?: boolean;
}

// ============================================================
// Matches: PartRequestDTO.java
// ============================================================
export interface PartRequest {
  name: string;
  serialNumber: string;
  batchNumber?: string;
  quantity?: number;
  location?: string;
  partType?: string;
  procurementType?: ProcurementType;
  criticality?: string;
  reorderLevel?: number;
  status?: string;
  qaRemarks?: string;

  minStock?: number;
  maxStock?: number;
  safetyStock?: number;
  leadTimeDays?: number;
  itemStatus?: string;
  batchRequired?: boolean;
  serialRequired?: boolean;
  expiryTracking?: boolean;
  shelfLifeDays?: number;
  qcRequired?: boolean;
  lifeLimited?: boolean;
  lifeLimitHours?: number;
  lifeLimitCycles?: number;
  lifeLimitDays?: number;
  outTimeTracked?: boolean;
  maxOutTimeMinutes?: number;
  storageTempRange?: string;
  preferredSupplierId?: number;
  unitPrice?: number;
  taxRatePercent?: number;
  hsnCode?: string;
  description?: string;

  // Module 1 (PLM): Engineering Revision & Effectivity
  revision?: string;
  drawingNumber?: string;
  specification?: string;
  effectivityFromDate?: string;
  clearEffectivityFromDate?: boolean; // update only: clears the date
  effectivitySerialFrom?: string;
  effectivitySerialTo?: string;
}

// ============================================================
// Matches: DashboardResponseDTO.java
// ============================================================
export interface DashboardStats {
  totalParts: number;
  totalQuantity: number;
  lowStockItems: number;
  outOfStockItems: number;
  pendingQAItems: number;
  rejectedItems: number;
  inventoryValue: number;
  partsByType: Record<string, number>;
}

// ============================================================
// Matches: InventoryTransaction.java entity
// ============================================================
export interface InventoryTransaction {
  id: number;
  partId: number;
  batchNumber: string | null;
  transactionType: string;
  quantity: number;
  referenceDoc: string | null;
  remarks: string | null;
  timestamp: string;
}

// ============================================================
// Matches: InspectionRequestDTO.java in qa-service (port 8082)
// ============================================================
export interface InspectionRequest {
  partId: number;
  batchNumber: string;
  approvedQty: number;
  rejectedQty: number;
  totalQuantity: number;
  criteria?: string;
  remarks: string;
  certificateNumber?: string;
  inspectorName?: string;
  location?: string;
  equipmentAssetTag?: string;
  operatorName?: string;
  operatorStampCode?: string;
  qaBadgeNumber?: string;
  operatorSignOffToken?: string; // from auth-service /cosign — proves operator login/badge scan
}

// ============================================================
// Matches: InspectionResponseDTO.java in qa-service
// ============================================================
export interface InspectionReport {
  id: number;
  partId: number;
  batchNumber: string;
  decision: 'APPROVED' | 'REJECTED' | 'PARTIALLY_APPROVED';
  approvedQty: number | null;
  rejectedQty: number | null;
  criteria: string | null;
  remarks: string;
  certificateNumber: string | null;
  equipmentAssetTag?: string | null;
  inspectorName: string | null;
  inspectorUsername?: string | null;
  inspectedAt: string;
  publishedToInventory: boolean;
  operatorName?: string | null;
  operatorUsername?: string | null;
  operatorStampCode?: string | null;
  operatorSignedAt?: string | null;
  qaBadgeNumber?: string | null;
  qaSignedAt?: string | null;
}

// ============================================================
// Matches: MaterialReceiptItemRequest / MaterialReceiptItemResponse (inventory-service)
// ============================================================
export interface MaterialReceiptItemRequest {
  skuCode: string;
  quantity: number;
  uom: string;
}

export interface MaterialReceiptItem {
  id: number;
  skuCode: string;
  quantity: number;
  uom: string;
  grnNumber: string | null;

  // Snapshotted at GRN-formation time (see MaterialReceiptServiceImpl.formGrn)
  batchNumber?: string | null;
  location?: string | null;
  expiryDate?: string | null;
  manufacturedAt?: string | null;
  inspectionQty?: number | null;
  heatLotNumber?: string | null;
  serialNumbers?: string | null;
}

// ============================================================
// Matches: MaterialReceiptRequest.java (inventory-service)
// ============================================================
export interface MaterialReceiptRequest {
  poNumber: string;
  supplierName: string;
  challanNumber: string;
  transportName: string;
  receivedBy: string;
  items: MaterialReceiptItemRequest[];
}

// ============================================================
// Matches: MaterialReceiptResponse.java (inventory-service)
// ============================================================
export interface MaterialReceipt {
  id: number;
  mrNumber: string;
  poNumber: string | null;
  supplierName: string | null;
  challanNumber: string | null;
  transportName: string | null;
  receivedBy: string | null;
  receivedAt: string;
  grnFormedAt?: string | null;
  status: 'RECEIVED_AT_GATE' | 'GRN_FORMED';
  items: MaterialReceiptItem[];
}

// ============================================================
// Matches: MaterialIssueRecordResponse / MaterialIssueRecordLineResponse (inventory-service)
// The outbound counterpart to MaterialReceipt — which batches fed a single
// issue-to-production call.
// ============================================================
export interface MaterialIssueRecordLine {
  id: number;
  batchNumber: string | null;
  quantityTaken: number | null;
  location: string | null;
  expiryDate: string | null;
  manufacturedAt?: string | null;
  serialNumbers?: string | null;
  heatLotNumber?: string | null;
}

export interface MaterialIssueRecord {
  id: number;
  issueNumber: string;
  partId: number;
  partName: string | null;
  totalQuantityIssued: number | null;
  workOrderId: number | null;
  woNumber: string | null;
  lineItemId: number | null;
  issuedTo: string | null;
  issuedBy: string | null;
  issuedAt: string;
  lines: MaterialIssueRecordLine[];
}

// ============================================================
// Matches: FormGrnRequest.java (inventory-service)
// ============================================================
export interface FormGrnRequest {
  location: string;
  expiryDate?: string;
  manufacturedAt?: string;
  inspectionQty?: number;
  heatLotNumber?: string;
  serialNumbersBySku?: Record<string, string[]>;
}

// ============================================================
// Matches: NcrResponse.java (inventory-service) — auto-created on QA rejection
// ============================================================
export interface NonConformanceReport {
  id: number;
  ncrNumber: string;
  partId: number;
  partName: string;
  batchNumber: string;
  quantity: number;
  reason: string | null;
  status: 'OPEN' | 'PENDING_MRB_APPROVAL' | 'DISPOSITIONED';
  dispositionType: 'RETURN_TO_VENDOR' | 'SCRAP' | 'USE_AS_IS' | 'REWORK' | null;
  dispositionRemarks: string | null;
  dispositionedBy: string | null;
  dispositionedUsername: string | null;
  dispositionedByRoles: string[] | null;
  dispositionSignatureHash: string | null;
  customerConcessionRef: string | null;
  mrbApprovedBy: string | null;
  mrbApprovedByUsername: string | null;
  mrbApprovedByRoles: string[] | null;
  mrbApprovedAt: string | null;
  mrbApprovalSignatureHash: string | null;
  mrbRemarks: string | null;
  signatureVersion: number | null;          // 1 = legacy (typed name, unverifiable), 2 = JWT-signed
  legacyUnverifiedSigner: boolean | null;
  dispositionSignatureValid?: boolean | null; // only from /verify-signature; null = nothing to verify
  mrbApprovalSignatureValid?: boolean | null;
  createdAt: string;
  dispositionedAt: string | null;
  hasActiveCapa: boolean;
}

// ============================================================
// Matches: DispositionRequest.java (inventory-service)
// ============================================================
export interface DispositionRequest {
  dispositionType: 'RETURN_TO_VENDOR' | 'SCRAP' | 'USE_AS_IS' | 'REWORK';
  remarks: string;
  customerConcessionRef: string; // required for USE_AS_IS; signer comes from the JWT
}

// ============================================================
// Matches: CapaResponse.java / CapaHistoryDTO.java (inventory-service)
// ============================================================
export interface CapaHistoryEntry {
  fromStatus: string | null;
  toStatus: string;
  actor: string | null;
  remarks: string | null;
  signatureHash: string | null;
  occurredAt: string;
}

export type CapaStatus = 'OPEN' | 'ROOT_CAUSE_LOGGED' | 'ACTION_PLANNED' | 'IN_PROGRESS'
  | 'PENDING_VERIFICATION' | 'CLOSED' | 'REJECTED';

export interface CapaRecord {
  id: number;
  capaNumber: string;
  ncrId: number | null;
  ncrNumber: string | null;
  ncrPartName: string | null;
  ncrBatchNumber: string | null;
  title?: string | null;
  sourceType?: 'NCR' | 'STANDALONE' | 'AUDIT_FINDING' | string;
  sourceRef?: string | null;
  auditFindingId?: number | null;
  capaType: 'CORRECTIVE' | 'PREVENTIVE' | 'BOTH';
  status: CapaStatus;
  rootCause: string | null;
  correctiveAction: string | null;
  preventiveAction: string | null;
  targetCloseDate: string | null;
  ownerName: string | null;
  verificationRemarks: string | null;
  verifiedBy: string | null;
  verifiedByUsername: string | null;
  closureSignatureHash: string | null;
  signatureVersion: number | null;
  legacyUnverifiedSigner: boolean | null;
  closureSignatureValid?: boolean | null;   // only from /verify-signature
  verifiedAt: string | null;
  closedAt: string | null;
  effectivenessDueDate?: string | null;
  effectivenessStatus?: 'PENDING' | 'EFFECTIVE' | 'INEFFECTIVE' | string | null;
  effectivenessNotes?: string | null;
  effectivenessCheckedBy?: string | null;
  effectivenessCheckedAt?: string | null;
  createdBy: string | null;
  createdAt: string;
  history: CapaHistoryEntry[];
}

export interface CapaOpenRequest {
  capaType: string;
  title?: string;
  sourceType?: string;
  sourceRef?: string;
  ownerName?: string;
  targetCloseDate?: string;
  remarks?: string;
  createdBy?: string;
}

export interface AuditFinding {
  id: number;
  auditId: number;
  findingNumber: string;
  clauseRef: string;
  severity: 'MAJOR_NC' | 'MINOR_NC' | 'OFI' | 'OBSERVATION';
  description: string;
  objectiveEvidence?: string | null;
  status: 'OPEN' | 'CAPA_RAISED' | 'VERIFIED_CLOSED';
  linkedCapaId?: number | null;
  linkedCapaNumber?: string | null;
  verifiedBy?: string | null;
  verifiedAt?: string | null;
  verificationNotes?: string | null;
  createdAt: string;
}

export interface QualityAudit {
  id: number;
  auditNumber: string;
  auditType: 'INTERNAL_AS9100' | 'CUSTOMER' | 'NADCAP' | 'SUPPLIER';
  title: string;
  standardClauses?: string | null;
  departmentOrScope?: string | null;
  leadAuditor: string;
  auditeeContact?: string | null;
  plannedDate: string;
  actualDate?: string | null;
  status: 'PLANNED' | 'IN_PROGRESS' | 'COMPLETED' | 'CLOSED';
  summaryNotes?: string | null;
  createdBy?: string | null;
  createdAt: string;
  findings: AuditFinding[];
}

export interface CapaTransitionRequest {
  rootCause?: string;
  correctiveAction?: string;
  preventiveAction?: string;
  verificationRemarks?: string;
  remarks: string;
// actor is no longer sent — the backend signs with the logged-in user from the JWT
}


// ============================================================
// Matches: Location.java / LocationRequest.java (inventory-service)
// ============================================================
export interface Location {
  id: number;
  code: string;
  name: string;
  zone: string | null;
  active: boolean;
}

export interface LocationRequest {
  code: string;
  name: string;
  zone?: string;
}

// ============================================================
// Matches: ApiResponse.java — used by BOTH inventory (8081) and qa (8082)
// ============================================================
export interface ApiResponse<T> {
  message: string;
  data: T;
}

export type StockStatus = 'PENDING_QA' | 'APPROVED' | 'REJECTED' | 'RESERVED' | 'EMPTY';

// ============================================================
// Approved Vendor List — matches: PartSupplierResponse.java / PartBasicDTO.java
// (inventory-service). A part can have several approved suppliers, at most one
// marked preferred (kept in sync with Part.preferredSupplierId on the backend).
// ============================================================
export interface ApprovedSupplier {
  supplierId: number;
  preferred: boolean;
}

export interface PartBasic {
  id: number;
  name: string;
  skuCode: string;
  preferred: boolean;
}

// ============================================================
// Module 1 (Step 1B): Alternate/Substitute Parts & Multi-Level BOM
// ============================================================
export type AlternateType = 'SUBSTITUTE' | 'ALTERNATE' | 'PMA' | 'TSO';
export type BomType = 'EBOM' | 'MBOM';
export type BomStatus = 'DRAFT' | 'ACTIVE' | 'OBSOLETE';

export interface PartAlternate {
  id: number;
  partId: number;
  alternatePartId: number;
  alternateSkuCode: string | null;
  alternatePartName: string | null;
  alternateRevision: string | null;
  alternateType: AlternateType;
  priority: number;
  approvalRef: string | null;
  notes: string | null;
  active: boolean;
}

export interface BomLine {
  id?: number;
  lineNumber: number;
  componentPartId: number;
  componentSkuCode?: string | null;
  componentName?: string | null;
  componentRevision?: string | null;
  procurementType?: ProcurementType | null;
  quantityPer: number;
  uom?: string | null;
  scrapFactorPercent: number;
  yieldPercent: number;
  phantom: boolean;
  referenceDesignator?: string | null;
  notes?: string | null;
}

export interface BomHeader {
  id: number;
  parentPartId: number;
  parentSkuCode: string | null;
  parentPartName: string | null;
  bomType: BomType;
  bomRevision: string;
  status: BomStatus;
  effectiveFrom: string | null;
  notes: string | null;
  lines: BomLine[];
}

export interface BomExplodedNode {
  level: number;
  partId: number;
  skuCode: string | null;
  partName: string | null;
  revision: string | null;
  procurementType: ProcurementType | null;
  uom: string | null;
  quantityPer: number;
  scrapFactorPercent: number;
  yieldPercent: number;
  extendedQuantity: number;
  phantom: boolean;
  referenceDesignator: string | null;
  alternates: PartAlternate[];
  children: BomExplodedNode[];
}

// ============================================================
// Module 1 (Step 1C): ECN / ECO Configuration Control
// ============================================================
export type EcnChangeType = 'REVISION_UPGRADE' | 'BOM_CHANGE' | 'ROUTING_CHANGE' | 'SPEC_CHANGE' | 'ALTERNATE_CHANGE';
export type EcnStatus = 'DRAFT' | 'IMPACT_ANALYZED' | 'PENDING_APPROVAL' | 'APPROVED' | 'IMPLEMENTED' | 'REJECTED' | 'CANCELLED';

export interface EcnImpactSummary {
  partId: number;
  skuCode: string;
  approvedStockQty: number;
  pendingQaStockQty: number;
  reservedStockQty: number;
  whereUsedParentParts: string[];
  activeProductionOrders: string[];
  affectedRoutingTemplates: string[];
  openPurchaseOrders: string[];
  warnings: string[];
}

export interface EngineeringChangeOrder {
  id: number;
  ecoNumber: string;
  partId: number;
  partSkuCode: string;
  partName: string;
  currentRevision: string;
  proposedRevision: string;
  proposedDrawingNumber: string | null;
  proposedSpecification: string | null;
  changeType: EcnChangeType;
  changeReason: string;
  impactSummary: EcnImpactSummary | null;
  status: EcnStatus;
  engApprovedBy: string | null;
  engApprovedAt: string | null;
  qaApprovedBy: string | null;
  qaApprovedAt: string | null;
  customerMrbRequired: boolean;
  customerConcessionRef: string | null;
  mrbApprovedBy: string | null;
  mrbApprovedAt: string | null;
  cutoverDate: string | null;
  implementedBy: string | null;
  implementedAt: string | null;
  triggeredFaiNumber: string | null;
  cutoverNotes: string | null;
  rejectionReason: string | null;
  createdBy: string | null;
  createdAt: string;
}

// ============================================================
// Module 1 (Step 1D): Controlled Drawings, CAD & CNC Programs
// ============================================================
export type ControlledDocType = 'DRAWING' | 'CAD_MODEL' | 'CNC_PROGRAM' | 'WORK_INSTRUCTION' | 'SPECIFICATION';
export type ControlledDocStatus = 'DRAFT' | 'RELEASED' | 'OBSOLETE';

export interface ControlledDocument {
  id: number;
  docNumber: string;
  partId: number;
  // Only filled in by the Documents Awaiting Release list.
  partSkuCode?: string | null;
  partName?: string | null;
  partRevision: string;
  docType: ControlledDocType;
  title: string;
  fileName: string;
  contentType: string | null;
  fileSizeBytes: number;
  sha256Checksum: string;
  docRevision: string;
  status: ControlledDocStatus;
  uploadedBy: string | null;
  approvedBy: string | null;
  approvedAt: string | null;
  createdAt: string;
}

// ============================================================
// Matches: ComponentHistoryCardDTO.java (LLP back-to-birth card)
// ============================================================
export interface LlpUsageLog {
  id: number;
  eventType: 'BIRTH' | 'USAGE' | 'OVERHAUL';
  hoursDelta: number;
  cyclesDelta: number;
  tsnAfter: number;
  csnAfter: number;
  tsoAfter: number;
  csoAfter: number;
  referenceDoc: string | null;
  remarks: string | null;
  recordedBy: string | null;
  recordedAt: string;
}

export interface ComponentHistoryCard {
  serialId: number;
  partId: number;
  skuCode: string;
  partName: string;
  partRevision: string;
  serialNumber: string;
  batchNumber: string;
  heatLotNumber: string | null;
  poNumber: string | null;
  grnNumber: string | null;
  sourceProductionOrderRef: string | null;
  status: string;
  location: string | null;
  lifeLimited: boolean;
  lifeLimitHours: number | null;
  lifeLimitCycles: number | null;
  lifeLimitDays: number | null;
  tsnHours: number;
  csnCycles: number;
  tsoHours: number;
  csoCycles: number;
  remainingHours: number | null;
  remainingCycles: number | null;
  remainingDays: number | null;
  lifeExpired: boolean;
  manufacturedAt: string | null;
  lastOverhauledAt: string | null;
  backToBirthRef: string | null;
  installedOnRef: string | null;
  issuedToOrderRef: string | null;
  issuedAt: string | null;
  logs: LlpUsageLog[];
}

// ============================================================
// Matches: BatchOutTimeDTO.java (freezer out-time clock per batch)
// ============================================================
export interface OutTimeLogItem {
  id: number;
  actionType: 'RECEIPT_FROZEN' | 'CHECK_OUT' | 'CHECK_IN' | 'RETEST_EXTENSION';
  minutesDelta: number;
  totalAfterMinutes: number;
  remainingAfterMinutes: number;
  purposeOrRef: string | null;
  remarks: string | null;
  actorUsername: string | null;
  recordedAt: string;
}

export interface BatchOutTime {
  id: number;
  partId: number;
  skuCode: string;
  partName: string;
  batchNumber: string;
  outTimeState: 'IN_FREEZER' | 'THAWED_OUT' | 'EXPIRED_OUT_TIME';
  lastCheckedOutAt: string | null;
  accumulatedOutMinutes: number;
  currentSessionMinutes: number;
  totalOutMinutes: number;
  maxOutTimeMinutes: number | null;
  extendedOutMinutes: number;
  effectiveLimitMinutes: number;
  remainingOutMinutes: number;
  outTimeExpired: boolean;
  storageTempRange: string | null;
  retestedBy: string | null;
  retestCertRef: string | null;
  logs: OutTimeLogItem[];
}

// ============================================================
// Step 6A: MRP Explosion Engine (Forecasts, Runs & Planned Orders)
// ============================================================
export interface DemandForecast {
  id: number;
  partId: number;
  skuCode: string;
  partName: string;
  periodDate: string;
  forecastQuantity: number;
  notes?: string | null;
  status: 'ACTIVE' | 'CONSUMED' | 'CANCELLED';
  createdBy?: string | null;
  createdAt?: string | null;
}

export interface MrpPlannedOrder {
  id: number;
  plannedOrderNumber: string;
  partId: number;
  skuCode: string;
  partName: string;
  procurementType: string;
  actionType: 'PURCHASE_REQUISITION' | 'PRODUCTION_ORDER';
  bomLevel: number;
  parentSkuCode?: string | null;
  grossRequirement: number;
  safetyStock: number;
  onHandStock: number;
  openPoSupply: number;
  openProductionSupply: number;
  netRequirement: number;
  leadTimeDays: number;
  requiredDate: string;
  suggestedReleaseDate: string;
  lateFlag: boolean;
  demandSources?: string | null;
  status: 'PLANNED' | 'CONVERTED' | 'DISMISSED';
  convertedRef?: string | null;
}

export interface MrpRun {
  id: number;
  runNumber: string;
  horizonDays: number;
  includeDraftSalesOrders: boolean;
  includeForecasts: boolean;
  bomType: 'MBOM' | 'EBOM';
  totalPartsEvaluated: number;
  totalShortages: number;
  warnings?: string | null;
  executedBy?: string | null;
  executedAt: string;
  plannedOrders: MrpPlannedOrder[];
}
