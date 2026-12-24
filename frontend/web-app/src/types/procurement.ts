export interface Supplier {
  id: number;
  name: string;
  vendorCode: string;
  contactPerson?: string;
  // NOTE: matches backend field names (email/phone) — the request used to send
  // contactEmail/contactPhone which the backend silently ignored (unknown JSON keys).
  email: string;
  phone: string;
  address?: string;

  // Structured address + tax registration — shown on the printed PO's Vendor
  // Address block, and used to decide CGST+SGST vs IGST when computing PO tax.
  city?: string | null;
  state?: string | null;
  stateCode?: string | null;
  pincode?: string | null;
  country?: string | null;
  gstin?: string | null;
  pan?: string | null;
  gstinRegType?: string | null;

  certificationStatus: string;
  rating: string | null;
  certificateNumber?: string | null;
  certifyingBody?: string | null;
  certificationExpiryDate?: string | null; // ISO date, e.g. "2027-03-15"
  cageCode?: string | null;
  iso9001Status?: string | null;
  iso9001ExpiryDate?: string | null;
  // Step 5B: NADCAP & DDTC ITAR registration
  nadcapStatus?: string | null;
  nadcapCertificateNumber?: string | null;
  nadcapScope?: string | null;
  nadcapExpiryDate?: string | null;
  itarRegistered?: boolean;
  itarRegistrationExpiry?: string | null;
  // Automated ASL scorecard (procurement-service ScarServiceImpl) — read-only
  aslRiskLevel?: 'LOW' | 'AT_RISK' | 'SUSPENDED';
  aslSuspended?: boolean;
  otdPercent?: number | null;
  defectPpm?: number | null;
  scorecardUpdatedAt?: string | null;
  active: boolean;
  confirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED';
  confirmationRemarks?: string | null;
  confirmedBy?: string | null;
  confirmedAt?: string | null;
}

export interface SupplierRequest {
  name: string;
  vendorCode: string;
  contactPerson?: string;
  email: string;
  phone: string;
  address?: string;
  city?: string;
  state?: string;
  stateCode?: string;
  pincode?: string;
  country?: string;
  gstin?: string;
  pan?: string;
  gstinRegType?: string;
  certificationStatus: string;
  rating?: string;
  certificateNumber?: string;
  certifyingBody?: string;
  certificationExpiryDate?: string;
  cageCode?: string;
  iso9001Status?: string;
  iso9001ExpiryDate?: string;
  nadcapStatus?: string;
  nadcapCertificateNumber?: string;
  nadcapScope?: string;
  nadcapExpiryDate?: string;
  itarRegistered?: boolean;
  itarRegistrationExpiry?: string;
}

export interface POLineItemDTO {
  skuCode: string;
  quantity: number;
  unitPrice: number;
  totalPrice?: number;
  uom: string;

  // Snapshotted from the Part when the SKU is selected — read-only, not negotiated per PO
  hsnCode?: string | null;
  taxRatePercent?: number | null;

  // Snapshotted from Part.description at line-add time, editable per PO line thereafter.
  description?: string | null;

  // QA outcome (read-only, populated once the received goods for this SKU are inspected)
  acceptedQuantity?: number | null;
  rejectedQuantity?: number | null;
  ncrNumber?: string | null;

  // Cumulative quantity physically received so far (read-only, from GRNs formed against this line)
  receivedQuantity?: number | null;

  // Set when this line was pre-filled via "Raise Replacement PO" for a rejected
  // quantity on another PO's NCR — lets the UI detect a replacement was already raised.
  replacementForNcrNumber?: string | null;
}

export interface PurchaseOrderRequest {
  supplierId: number;
  purchaseRequisitionId?: number;
  deliveryDate: string;
  currency: string;
  remarks: string;
  shipToName?: string;
  shipToAddress?: string;
  shipToState?: string;
  shipToStateCode?: string;
  paymentTerms?: string;
  payment?: string;
  deliveryTerms?: string;
  exciseDuty?: string;
  termsAndConditions?: string;
  // Step 5B: AS9100 §8.4 Flow-Down & Export Control
  requireCoc?: boolean;
  requireCounterfeitPrevention?: boolean;
  requireRightOfAccess?: boolean;
  requireRecordRetention?: boolean;
  minShelfLifePercent?: number;
  flowDownNotes?: string;
  exportLicenceId?: number;
  endUserName?: string;
  endUserCountry?: string;
  endUseStatement?: string;
  items: POLineItemDTO[];
}

export interface PurchaseOrderResponse {
  id: number;
  poNumber: string;
  supplierId: number;
  supplierName: string;
  status: string;
  totalAmount: number;
  currency: string;
  orderDate: string;
  deliveryDate: string;
  items: POLineItemDTO[];
  remarks: string | null;
  sourcePurchaseRequisitionId: number | null;

  // Set only when this PO was auto-raised for a Work Order material shortage
  sourceWorkOrderId?: number | null;
  sourceWoNumber?: string | null;

  // Optional per-PO overrides for the printed document — null falls back to the
  // Organization Profile default at render time.
  shipToName?: string | null;
  shipToAddress?: string | null;
  shipToState?: string | null;
  shipToStateCode?: string | null;
  paymentTerms?: string | null;
  payment?: string | null;
  deliveryTerms?: string | null;
  exciseDuty?: string | null;
  termsAndConditions?: string | null;

  // Approval chain (PUR-BR-001)
  currentApprovalLevel: number | null;
  documentVersion: number;
  pendingApproverRole?: string | null;

  // PUR-BR-005: non-blocking warning surfaced on create
  duplicateWarning?: string | null;

  // Step 5B: AS9100 §8.4 Flow-Downs, Export Licences & Close-Out
  requireCoc?: boolean;
  requireCounterfeitPrevention?: boolean;
  requireRightOfAccess?: boolean;
  requireRecordRetention?: boolean;
  minShelfLifePercent?: number | null;
  flowDownNotes?: string | null;
  exportLicenceId?: number | null;
  exportLicenceNumber?: string | null;
  endUserName?: string | null;
  endUserCountry?: string | null;
  endUseStatement?: string | null;
  exportControlSummary?: string | null;
  closedBy?: string | null;
  closedAt?: string | null;
  closureRemarks?: string | null;
  // Step 5C: Supplier PO Acknowledgement
  acknowledgedAt?: string | null;
  acknowledgedBy?: string | null;
  promisedDeliveryDate?: string | null;
  acknowledgementNotes?: string | null;
}

export interface SupplierAsnLine {
  id?: number;
  skuCode: string;
  shippedQuantity: number;
  batchNumber?: string | null;
  serialNumbers?: string | null;
  heatLotNumber?: string | null;
  expiryDate?: string | null;
}

export interface SupplierAsn {
  id: number;
  asnNumber: string;
  purchaseOrderId: number;
  poNumber: string;
  supplierId: number;
  shipDate?: string | null;
  expectedArrivalDate?: string | null;
  carrier?: string | null;
  trackingNumber?: string | null;
  packingSlipNumber?: string | null;
  status: 'SUBMITTED' | 'AT_GATE' | 'RECEIVED';
  notes?: string | null;
  submittedBy?: string | null;
  createdAt?: string | null;
  lines: SupplierAsnLine[];
}

export interface SupplierPoDocument {
  id: number;
  docNumber: string;
  purchaseOrderId: number;
  poNumber: string;
  asnId?: number | null;
  supplierId: number;
  docType: 'COC' | 'FORM_8130_3' | 'TEST_REPORT' | 'MTR' | 'FAIR' | 'OTHER';
  title: string;
  fileName: string;
  contentType?: string | null;
  fileSizeBytes: number;
  sha256Checksum: string;
  uploadedBy?: string | null;
  createdAt?: string | null;
}

export interface ExportLicence {
  id: number;
  licenceNumber: string;
  licenceType: 'DSP_5' | 'DSP_73' | 'TAA' | 'BIS_EAR' | 'EXEMPTION';
  regime: 'ITAR' | 'EAR';
  authority?: string | null;
  eccnOrUsmlCategory?: string | null;
  destinationCountry?: string | null;
  endUserName?: string | null;
  endUserScreened: boolean;
  screeningStatus: 'PENDING' | 'CLEAR' | 'HOLD' | 'DENIED';
  screeningNotes?: string | null;
  authorizedQty?: number | null;
  usedQty: number;
  remainingQty?: number | null;
  authorizedValue?: number | null;
  usedValue: number;
  remainingValue?: number | null;
  currency: string;
  issueDate?: string | null;
  expiryDate: string;
  status: 'ACTIVE' | 'EXPIRED' | 'SUSPENDED' | 'CLOSED';
  expired: boolean;
  notes?: string | null;
  createdBy?: string | null;
  createdAt?: string | null;
}

export interface ExportLicenceRequest {
  licenceNumber: string;
  licenceType: 'DSP_5' | 'DSP_73' | 'TAA' | 'BIS_EAR' | 'EXEMPTION';
  regime: 'ITAR' | 'EAR';
  authority?: string;
  eccnOrUsmlCategory?: string;
  destinationCountry?: string;
  endUserName?: string;
  screeningStatus?: 'PENDING' | 'CLEAR' | 'HOLD' | 'DENIED';
  screeningNotes?: string;
  authorizedQty?: number;
  authorizedValue?: number;
  currency?: string;
  issueDate?: string;
  expiryDate: string;
  status?: 'ACTIVE' | 'EXPIRED' | 'SUSPENDED' | 'CLOSED';
  notes?: string;
}

// ============================================================
// Matches: OrganizationProfile.java / OrganizationProfileRequest.java (procurement-service)
// Singleton "who are we" record used as the letterhead + defaults on printed POs.
// ============================================================
export interface OrganizationProfile {
  id: number;
  companyName: string | null;
  addressLine: string | null;
  city: string | null;
  state: string | null;
  stateCode: string | null;
  pincode: string | null;
  country: string | null;
  phone: string | null;
  telefax: string | null;
  email: string | null;

  gstin: string | null;
  pan: string | null;

  range: string | null;
  division: string | null;

  bankName: string | null;
  bankBranch: string | null;
  bankAccountNumber: string | null;
  bankIfsc: string | null;

  defaultPaymentTerms: string | null;
  defaultPayment: string | null;
  defaultDeliveryTerms: string | null;
  defaultExciseDuty: string | null;
  termsAndConditions: string | null;

  // Three-way match setting — max allowed % difference between a vendor invoice's unit
  // price and the PO's negotiated price before it's held as a variance.
  invoicePriceTolerancePercent: number | null;
}

export type OrganizationProfileRequest = Omit<OrganizationProfile, 'id'>;

export interface POApprovalActionRequest {
  remarks?: string;
}

export interface POApprovalHistoryEntry {
  approvalLevel: number;
  approverRole: string;
  status: 'WAITING' | 'PENDING' | 'APPROVED' | 'REJECTED';
  approverUsername: string | null;
  approvedAt: string | null;
  remarks: string | null;
  digitalSignatureHash: string | null;
  documentVersion: number;
  escalated: boolean;
}

// ============================================================
// Three-way match — matches: VendorInvoice.java / VendorInvoiceLineItem.java (procurement-service)
// A vendor invoice's lines are matched against the PO's negotiated unitPrice and the
// QA-accepted quantity already on POLineItem — no cross-service call needed.
// ============================================================
export interface VendorInvoiceLineItemDTO {
  skuCode: string;
  invoicedQuantity: number;
  invoicedUnitPrice: number;
  invoicedTotal?: number;

  // Populated by the match — read-only, ignored on request.
  matchedPoQuantity?: number | null;
  matchedPoUnitPrice?: number | null;
  quantityVariance?: number | null;
  priceVariancePercent?: number | null;
  lineStatus?: 'MATCHED' | 'VARIANCE' | 'UNMATCHED_SKU' | null;
}

export interface VendorInvoiceRequest {
  purchaseOrderId: number;
  supplierInvoiceRef?: string;
  invoiceDate?: string;
  currency?: string;
  remarks?: string;
  items: VendorInvoiceLineItemDTO[];
}

export interface VendorInvoiceResponse {
  id: number;
  invoiceNumber: string;
  supplierInvoiceRef: string | null;

  purchaseOrderId: number;
  poNumber: string | null;
  supplierId: number | null;
  supplierName: string | null;

  invoiceDate: string;
  currency: string | null;
  totalAmount: number;
  status: 'PENDING_MATCH' | 'MATCHED' | 'VARIANCE_HOLD' | 'APPROVED' | 'REJECTED' | 'PAID';
  remarks: string | null;

  items: VendorInvoiceLineItemDTO[];

  approvedBy: string | null;
  approvedAt: string | null;
  paidAt: string | null;
}

// ============================================================
// Debit Notes — matches: DebitNote.java (procurement-service)
// Auto-raised when an NCR is dispositioned RETURN_TO_VENDOR — the accounts-payable
// record that the supplier owes credit for a rejected quantity.
// ============================================================
export interface DebitNoteResponse {
  id: number;
  debitNoteNumber: string;
  purchaseOrderId: number | null;
  poNumber: string | null;
  supplierName: string | null;
  skuCode: string | null;
  quantity: number | null;
  unitPrice: number | null;
  amount: number | null;
  ncrNumber: string | null;
  batchNumber: string | null;
  status: 'OPEN' | 'SETTLED';
  remarks: string | null;
  createdAt: string;
  settledAt: string | null;
}

// ============================================================
// Matches: ApprovalMatrix.java / ApprovalMatrixRequest.java (procurement-service)
// Amount-banded approval configuration — previously only seedable via a hardcoded
// ApprovalMatrixSeeder; now admin-manageable via /api/approval-matrix.
// ============================================================
export interface ApprovalMatrix {
  id: number;
  moduleCode: string;
  amountFrom: number;
  amountTo: number;
  approverRole: string;
  approverUsername?: string | null;
  levelSequence: number;
  isActive: boolean;
  escalationHours?: number | null;
  escalationToRole?: string | null;
}

export interface ApprovalMatrixRequest {
  moduleCode: string;
  amountFrom: number;
  amountTo: number;
  approverRole: string;
  approverUsername?: string | null;
  levelSequence: number;
  isActive?: boolean;
  escalationHours?: number | null;
  escalationToRole?: string | null;
}

export type PRStatus = 'PENDING_APPROVAL' | 'DRAFT' | 'RFQ_SENT' | 'QUOTES_RECEIVED' | 'SUPPLIER_SELECTED' | 'PO_RAISED' | 'CANCELLED';
export type PRSourceType = 'WORK_ORDER_SHORTAGE' | 'STOCK_LOW' | 'MANUAL';
export type RfqStatus = 'OPEN' | 'AWARDED' | 'CANCELLED';
export type QuotationStatus = 'SUBMITTED' | 'SELECTED' | 'REJECTED';

export interface PurchaseRequisition {
  id: number;
  prNumber: string;
  partId: number;
  partName: string;
  skuCode: string;
  quantityNeeded: number;
  requiredByDate?: string | null;
  sourceType: PRSourceType;
  sourceWorkOrderId?: number | null;
  sourceWoNumber?: string | null;
  status: PRStatus;
  remarks?: string | null;
  createdAt: string;
  latestRfqId?: number | null;
  latestRfqNumber?: string | null;
}

export interface InvitedSupplierSummary {
  supplierId: number;
  supplierName: string;
  hasQuoted: boolean;
}

export interface Rfq {
  id: number;
  rfqNumber: string;
  purchaseRequisitionId: number;
  partName: string;
  skuCode: string;
  invitedSuppliers: InvitedSupplierSummary[];
  quantity: number;
  specification?: string | null;
  dueDate: string;
  status: RfqStatus;
  createdAt: string;
}

export interface Quotation {
  id: number;
  rfqId: number;
  rfqNumber?: string;
  partName?: string;
  supplierId: number;
  supplierName: string;
  unitPrice: number;
  totalPrice: number;
  leadTimeDays: number;
  validityDate?: string | null;
  remarks?: string | null;
  status: QuotationStatus;
  submittedAt: string;
}
// ============================================================
// Matches: ScarDTOs.ScarResponse / SupplierScorecard (procurement-service)
// ============================================================
export type ScarStatus = 'OPEN' | 'SUPPLIER_RESPONDED' | 'CLOSED' | 'REJECTED';

export interface SupplierScar {
  id: number;
  scarNumber: string;
  supplierId: number;
  supplierName: string;
  poNumber: string;
  skuCode: string;
  batchNumber?: string | null;
  ncrNumber: string;
  rejectedQuantity: number;
  status: ScarStatus;
  issueSummary?: string | null;
  dueDate?: string | null;
  overdue: boolean;
  rootCause?: string | null;
  correctiveAction?: string | null;
  preventiveAction?: string | null;
  respondedBy?: string | null;
  respondedAt?: string | null;
  verificationRemarks?: string | null;
  closedBy?: string | null;
  closedAt?: string | null;
  createdAt: string;
}

export interface SupplierScorecard {
  supplierId: number;
  supplierName: string;
  vendorCode: string;
  totalPosEvaluated: number;
  onTimeDeliveries: number;
  otdPercent: number | null;
  totalUnitsReceived: number;
  totalUnitsRejected: number;
  defectPpm: number;
  openScars: number;
  aslRiskLevel: 'LOW' | 'AT_RISK' | 'SUSPENDED';
  aslSuspended: boolean;
  updatedAt?: string | null;
}

export const scarStatusStyle: Record<ScarStatus, string> = {
  OPEN: 'bg-red-50 text-red-700 border-red-200',
  SUPPLIER_RESPONDED: 'bg-amber-50 text-amber-700 border-amber-200',
  REJECTED: 'bg-orange-50 text-orange-700 border-orange-200',
  CLOSED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
};

export const scarStatusLabel: Record<ScarStatus, string> = {
  OPEN: 'Open',
  SUPPLIER_RESPONDED: 'Awaiting QA Verification',
  REJECTED: 'Response Rejected',
  CLOSED: 'Closed',
};
