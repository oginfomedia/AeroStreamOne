// types/workOrder.ts
// Maps directly to WorkOrderDTOs.java, WorkOrderStatus.java, Priority.java

export type WorkOrderStatus =
  | 'DRAFT'
  | 'OPEN'
  | 'IN_PROGRESS'
  | 'ON_HOLD'
  | 'COMPLETED'
  | 'CANCELLED';

export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

export type LineItemStatus = 'PENDING' | 'PARTIALLY_ISSUED' |  'ISSUED' | 'RETURNED' | 'CANCELLED';

export interface MaterialLineItem {
  id: number;
  partId: number;
  partName: string | null;
  partNumber: string | null;
  batchNumber: string | null;
  quantityRequired: number;
  quantityIssued: number;
  status: LineItemStatus;
  remarks: string | null;
  // Snapshotted from the Part item master when this line was added.
  unitPrice: number | null;
  taxRatePercent: number | null;
  description: string | null;
}

export interface WorkOrder {
  id: number;
  woNumber: string;
  aircraftId: string;
  aircraftType: string | null;
  taskDescription: string;
  taskCode: string | null;
  status: WorkOrderStatus;
  priority: Priority;
  assignedTo: string | null;
  createdBy: string | null;
  location: string | null;
  dueDate: string | null;
  startedAt: string | null;
  completedAt: string | null;
  createdAt: string;
  updatedAt: string | null;
  remarks: string | null;
  closureNotes: string | null;
  outputPartId?: number | null;
  outputPartNumber?: string | null;
  materialLineItems: MaterialLineItem[];
  totalPartsRequired: number;
  totalPartsIssued: number;
  allMaterialReady: boolean;
  totalMaterialCost: number | null;
}

export interface StatusHistoryEntry {
  id: number;
  woNumber: string;
  fromStatus: WorkOrderStatus | null;
  toStatus: WorkOrderStatus;
  changedBy: string | null;
  remarks: string | null;
  changedAt: string;
}

export interface DashboardStats {
  totalWorkOrders: number;
  draft: number;
  open: number;
  inProgress: number;
  onHold: number;
  completed: number;
  cancelled: number;
  criticalPriority: number;
  overdueCount: number;
}

// ── Request types ─────────────────────────────────────────────────────────────

export interface CreateWorkOrderRequest {
  aircraftId: string;
  aircraftType?: string;
  taskDescription: string;
  taskCode?: string;
  priority: Priority;
  assignedTo?: string;
  createdBy?: string;
  location?: string;
  dueDate?: string;
  remarks?: string;
  materialItems?: MaterialLineItemRequest[];
  outputPartId?: number | null;
  outputPartNumber?: string;
}

export interface MaterialLineItemRequest {
  partId: number;
  partName?: string;
  partNumber?: string;
  quantityRequired: number;
  remarks?: string;
  unitPrice?: number;
  taxRatePercent?: number;
  description?: string;
}

export interface UpdateWorkOrderRequest {
  taskDescription?: string;
  taskCode?: string;
  priority?: Priority;
  assignedTo?: string;
  location?: string;
  dueDate?: string;
  remarks?: string;
}

export interface StatusTransitionRequest {
  newStatus: WorkOrderStatus;
  changedBy?: string;
  remarks?: string;
}

export interface IssueMaterialRequest {
  lineItemId: number;
  quantityIssued: number;
  batchNumber?: string;
  issuedBy?: string;
}

export interface ApiResponse<T> {
  status: string;
  message: string | null;
  data: T;
}

// Module 4 (Step 4A): MRO Fleet Registry, Check Due Lists, Components, AD/SB, MEL & Task Cards
export interface CheckDueItem {
  checkType: string;
  basis: 'HOURS' | 'DAYS' | string;
  remainingValue: number;
  status: 'OK' | 'DUE_SOON' | 'OVERDUE' | string;
}

export interface MroAircraft {
  id: number;
  tailNumber: string;
  aircraftType: string;
  msn?: string | null;
  operatorName?: string | null;
  airframeHours: number;
  airframeCycles: number;
  engine1Hours: number;
  engine1Cycles: number;
  engine2Hours: number;
  engine2Cycles: number;
  apuHours: number;
  apuCycles: number;
  aCheckIntervalHrs: number;
  aCheckLastHrs: number;
  bCheckIntervalHrs: number;
  bCheckLastHrs: number;
  cCheckIntervalDays: number;
  cCheckLastDate?: string | null;
  dCheckIntervalDays: number;
  dCheckLastDate?: string | null;
  status: string;
  notes?: string | null;
  dueList: CheckDueItem[];
  openAdSbCount: number;
  activeMelCount: number;
  openTaskCardsCount: number;
}

export interface ComponentNode {
  id: number;
  parentComponentId?: number | null;
  partNumber: string;
  partName: string;
  serialNumber: string;
  ataChapter?: string | null;
  positionCode?: string | null;
  tsnHours: number;
  csnCycles: number;
  tsoHours: number;
  csoCycles: number;
  installedAt: string;
  removedAt?: string | null;
  status: string;
  notes?: string | null;
  children: ComponentNode[];
}

export interface AdSbDirective {
  id: number;
  aircraftId: number;
  directiveType: 'AD' | 'SB' | string;
  referenceNumber: string;
  title: string;
  ataChapter?: string | null;
  effectiveDate?: string | null;
  complianceLimitHours?: number | null;
  complianceDueDate?: string | null;
  status: string;
  compliedAt?: string | null;
  compliedBy?: string | null;
  complianceNotes?: string | null;
}

export interface MelDeferral {
  id: number;
  aircraftId: number;
  melReference: string;
  ataChapter?: string | null;
  defectDescription: string;
  category: 'CAT_A' | 'CAT_B' | 'CAT_C' | 'CAT_D' | string;
  deferredAt: string;
  expiryAt: string;
  operationalLimitations?: string | null;
  status: string;
  expired: boolean;
  clearedBy?: string | null;
  clearedAt?: string | null;
}

export interface MroTaskCard {
  id: number;
  aircraftId: number;
  tailNumber: string;
  aircraftType: string;
  workOrderId?: number | null;
  cardNumber: string;
  cardType: 'ROUTINE' | 'NON_ROUTINE' | string;
  title: string;
  ataChapter?: string | null;
  workInstructions?: string | null;
  customerApprovalStatus: 'NOT_REQUIRED' | 'PENDING_CUSTOMER' | 'APPROVED' | 'REJECTED' | string;
  customerApprovedBy?: string | null;
  customerApprovedAt?: string | null;
  estimatedHours: number;
  actualHours: number;
  mechanicLicenceNo?: string | null;
  signedOffBy?: string | null;
  signedOffAt?: string | null;
  signOffNotes?: string | null;
  status: string;
  createdBy?: string | null;
  createdAt: string;
}

// Module 4 (Step 4B): Release Certificates, Labour Clock-In/Out & MRO Commercial
export interface MroLabourLog {
  id: number;
  taskCardId: number;
  cardNumber: string;
  tailNumber: string;
  mechanicUsername: string;
  mechanicLicenceNo?: string | null;
  clockInAt: string;
  clockOutAt?: string | null;
  minutesLogged: number;
  hourlyRate: number;
  labourCost: number;
  workNotes?: string | null;
  status: 'ACTIVE' | 'COMPLETED' | string;
}

export interface MroReleaseCertificate {
  id: number;
  certificateNumber: string;
  formType: 'FAA_8130_3' | 'EASA_FORM_1' | string;
  aircraftId: number;
  tailNumber: string;
  aircraftType: string;
  workOrderId?: number | null;
  taskCardId?: number | null;
  partDescription: string;
  partNumber: string;
  serialOrBatch?: string | null;
  quantity: number;
  workStatus: string;
  remarks?: string | null;
  certifyingLicenceNo: string;
  certifyingStaffName: string;
  certifyingAuthority: string;
  certifyingCategory: string;
  signatureHash: string;
  issuedAt: string;
  issuedBy: string;
  status: string;
}

export interface MroQuote {
  id: number;
  quoteNumber: string;
  aircraftId: number;
  tailNumber: string;
  customerName: string;
  quoteType: 'TIME_AND_MATERIALS' | 'FLAT_RATE' | 'NOT_TO_EXCEED' | string;
  estimatedLabourHours: number;
  labourRate: number;
  estimatedMaterialCost: number;
  flatRateAmount?: number | null;
  nteCapAmount?: number | null;
  quotedTotal: number;
  actualLabourCost: number;
  status: string;
  approvedBy?: string | null;
  approvedAt?: string | null;
  notes?: string | null;
  createdBy?: string | null;
  createdAt: string;
}

export interface MroServiceOrder {
  id: number;
  serviceNumber: string;
  orderCategory: 'CORE_EXCHANGE' | 'REPAIR_AND_RETURN' | 'WARRANTY_CLAIM' | string;
  aircraftId?: number | null;
  tailNumber?: string | null;
  customerOrVendor: string;
  partNumber: string;
  partName: string;
  removedSerialNumber?: string | null;
  replacementSerialNumber?: string | null;
  coreDepositAmount: number;
  coreDueDate?: string | null;
  coreReturnedAt?: string | null;
  claimAmount: number;
  defectSummary?: string | null;
  status: string;
  resolutionNotes?: string | null;
  createdBy?: string | null;
  createdAt: string;
}