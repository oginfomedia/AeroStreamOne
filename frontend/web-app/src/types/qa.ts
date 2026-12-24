// ============================================================
// Matches: EquipmentRequestDTO.java / EquipmentResponseDTO.java (qa-service)
// ============================================================
export interface Equipment {
  id: number;
  assetTag: string;
  name: string;
  equipmentType: 'GAUGE' | 'TOOL' | 'INSTRUMENT' | 'FIXTURE' | 'TEST_EQUIPMENT';
  manufacturer: string | null;
  modelNumber: string | null;
  location: string | null;
  calibrationFrequencyDays: number;
  status: 'ACTIVE' | 'OUT_OF_SERVICE' | 'RETIRED';
  lastCalibratedAt: string | null;
  nextCalibrationDueAt: string | null;
  overdue: boolean;
  createdAt: string;
}

export interface EquipmentRequest {
  assetTag: string;
  name: string;
  equipmentType: string;
  manufacturer?: string;
  modelNumber?: string;
  location?: string;
  calibrationFrequencyDays: number;
}

// ============================================================
// Matches: CalibrationRequestDTO.java / CalibrationRecordResponseDTO.java (qa-service)
// ============================================================
export interface CalibrationRecord {
  id: number;
  equipmentId: number;
  assetTag: string;
  calibratedAt: string;
  performedBy: string | null;
  performedByUsername?: string | null;
  certificateNumber: string | null;
  result: 'PASS' | 'FAIL' | 'ADJUSTED';
  remarks: string;
  nextDueAt: string;
  iso17025LabAccreditation?: string | null;
  referenceStandardId?: string | null;
  measurementUncertainty?: string | null;
  nominalReference?: number | null;
  toleranceLimit?: number | null;
  asFoundReading?: number | null;
  asLeftReading?: number | null;
  asFoundInTolerance?: boolean | null;
  createdAt: string;
}

export interface CalibrationRequest {
  calibratedAt?: string;
  performedBy?: string;
  certificateNumber?: string;
  result: string;
  remarks: string;
  iso17025LabAccreditation?: string;
  referenceStandardId?: string;
  measurementUncertainty?: string;
  nominalReference?: number;
  toleranceLimit?: number;
  asFoundReading?: number;
  asLeftReading?: number;
}

export interface GageRrStudy {
  id: number;
  equipmentId: number;
  assetTag: string;
  studyDate: string;
  conductedBy?: string | null;
  partCharacteristic: string;
  toleranceWidth: number;
  numOperators: number;
  numParts: number;
  numTrials: number;
  repeatabilityEv: number;
  reproducibilityAv: number;
  partVariationPv?: number | null;
  grrCombined: number;
  grrPercentTolerance: number;
  ndc?: number | null;
  status: 'ACCEPTABLE' | 'MARGINAL' | 'UNACCEPTABLE';
  remarks?: string | null;
  createdAt: string;
}

export interface GageRrRequest {
  partCharacteristic: string;
  toleranceWidth: number;
  numOperators: number;
  numParts: number;
  numTrials: number;
  repeatabilityEv: number;
  reproducibilityAv: number;
  partVariationPv?: number;
  remarks?: string;
}

export interface OutOfToleranceImpact {
  equipmentId: number;
  assetTag: string;
  equipmentName: string;
  equipmentStatus: 'ACTIVE' | 'OUT_OF_SERVICE' | 'RETIRED';
  failedCalibrationId: number;
  failedCalibratedAt: string;
  failedPerformedBy: string | null;
  failedRemarks: string;
  windowStart: string | null;
  impactedInspections: {
    id: number;
    partId: number;
    batchNumber: string;
    decision: string;
    approvedQty: number | null;
    rejectedQty: number | null;
    inspectorName: string | null;
    inspectorUsername: string | null;
    inspectedAt: string;
  }[];
  impactedFais: {
    id: number;
    faiNumber: string;
    partId: number;
    partName: string | null;
    skuCode: string | null;
    batchNumber: string | null;
    overallResult: string | null;
    inspectorName: string | null;
    inspectorUsername: string | null;
    performedAt: string | null;
  }[];
}

// ============================================================
// Matches: FaiResponseDTO.java / FaiCharacteristicDTO.java (qa-service)
// ============================================================
export type FaiReason =
  | 'NEW_PART' | 'DESIGN_CHANGE' | 'MANUFACTURING_SOURCE_CHANGE'
  | 'PROCESS_CHANGE' | 'PRODUCTION_LAPSE_2_YEARS' | 'CUSTOMER_REQUEST';

export const FAI_REASON_LABELS: Record<FaiReason, string> = {
  NEW_PART: 'New part (first production)',
  DESIGN_CHANGE: 'Design / drawing change',
  MANUFACTURING_SOURCE_CHANGE: 'Change of manufacturing source / location',
  PROCESS_CHANGE: 'Change in process, tooling or NC program',
  PRODUCTION_LAPSE_2_YEARS: 'Production lapse > 2 years',
  CUSTOMER_REQUEST: 'Customer request',
};

export interface FaiCharacteristic {
  charNo: number | null;
  balloonLocation?: string | null;
  cmmToolUsed?: string | null;
  description: string | null;
  requirement: string | null;
  measuredResult: string | null;
  result: 'PASS' | 'FAIL' | null;
  remarks: string | null;
}

export interface FaiRecord {
  id: number;
  faiNumber: string;
  partId: number;
  partName: string | null;
  skuCode: string | null;
  partRevision: string | null;
  batchNumber: string | null;
  status: 'PENDING' | 'IN_PROGRESS' | 'COMPLETE';
  overallResult: 'CONFORMING' | 'NON_CONFORMING' | null;
  materialCertRef: string | null;
  inspectorName: string | null;
  inspectorUsername?: string | null;
  performedAt: string | null;
  equipmentAssetTag?: string | null;
  drawingNumber?: string | null;
  parentAssemblyPartNo?: string | null;
  faiType?: string | null;
  poNumber?: string | null;
  faiReason?: FaiReason | null;
  rawMaterialSpec?: string | null;
  specialProcessRef?: string | null;
  specialProcessCertRef?: string | null;
  functionalTestRef?: string | null;
  remarks: string | null;
  signatureHash: string | null;
  signatureVersion?: number | null;
  signatureValid?: boolean | null;
  createdAt: string;
  characteristics: FaiCharacteristic[];
}

// ============================================================
// Matches: CocResponseDTO.java (qa-service)
// ============================================================
export interface CertificateOfConformance {
  id: number;
  cocNumber: string;
  partId: number;
  partName: string | null;
  skuCode: string | null;
  batchNumber: string;
  poNumber: string | null;
  quantityCertified: number;
  inspectionReportId: number;
  certifyingStandard: string | null;
  issuedBy: string;
  issuedByUsername?: string | null;
  issuedAt: string;
  signatureHash: string;
  signatureVersion?: number | null;
  signatureValid?: boolean | null;
}

