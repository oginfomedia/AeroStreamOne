export enum ProductionOrderStatus {
  PLANNED = 'PLANNED',
  RELEASED = 'RELEASED',
  IN_PRODUCTION = 'IN_PRODUCTION',
  READY_FOR_ASSEMBLY = 'READY_FOR_ASSEMBLY',
  IN_ASSEMBLY = 'IN_ASSEMBLY',
  QUALITY_CHECK = 'QUALITY_CHECK',
  COMPLETED = 'COMPLETED',
  ON_HOLD = 'ON_HOLD',
  CANCELLED = 'CANCELLED'
}

export enum ProductionPriority {
  LOW = 'LOW',
  MEDIUM = 'MEDIUM',
  HIGH = 'HIGH',
  URGENT = 'URGENT'
}

// Matches: ProductionMaterialDTO.java — field names corrected to match the real
// backend response (previously requiredQuantity/issuedQuantity/consumedQuantity/
// wastedQuantity, none of which exist on the actual DTO).
export interface ProductionMaterial {
  id: number;
  partId: number;
  partName: string;
  partNumber?: string | null;
  batchNumber?: string | null;
  materialIssueNumber?: string | null; // inventory Material Issue Record no(s), comma-separated
  serialNumbers?: string | null;
  heatLotNumber?: string | null;
  quantityRequired: number;
  quantityConsumed: number | null;
  quantityWasted: number | null;
  status: 'PENDING' | 'CONSUMED' | 'RETURNED' | 'SCRAPPED';
  remarks?: string | null;
  // True once this BOM line's last routing stage completes with output > 0 —
  // drives the final-assembly gate.
  readyForAssembly?: boolean | null;
}

// Matches: StageLogResponseDTO.java — field names corrected to match the real
// backend response (previously operatorId/machineId/startTime/endTime/comments,
// none of which exist on the actual DTO).
export type OperationType = 'PRODUCTION' | 'SPECIAL_PROCESS' | 'QA_INSPECTION';

export type SpecialProcessType =
  | 'HEAT_TREATMENT'
  | 'WELDING'
  | 'NDT_ULTRASONIC'
  | 'NDT_XRAY'
  | 'NDT_MPI'
  | 'NDT_DYE_PENETRANT'
  | 'COMPOSITE_CURE'
  | 'SURFACE_TREATMENT'
  | 'OTHER';

export type WitnessCouponResult = 'PASS' | 'FAIL' | 'NOT_APPLICABLE';

export interface RoutingOperationParameter {
  id?: number;
  sequenceNo: number;
  paramName: string;
  nominalValue: number;
  tolerancePlus: number;
  toleranceMinus: number;
  unit?: string;
  critical: boolean;
}

export interface StageMeasurement {
  id: number;
  sequenceNo: number;
  paramName: string;
  nominalValue: number;
  tolerancePlus: number;
  toleranceMinus: number;
  unit?: string | null;
  critical: boolean;
  actualValue?: number | null;
  inTolerance?: boolean | null;
  gaugeAssetTag?: string | null;
  measuredBy?: string | null;
  measuredAt?: string | null;
}

export interface StageMeasurementInput {
  measurementId: number;
  actualValue: number;
  gaugeAssetTag?: string;
}

export interface ProductionStageLog {
  id: number;
  productionMaterialId: number | null; // null only for the order-level Final Assembly stage
  sequenceNumber: number | null;
  attemptNumber: number | null;
  routingOperationId: number | null;
  operationType: OperationType | null; // null only for the order-level Final Assembly stage
  stageName: string;
  stageCode?: string | null;
  status: 'PENDING' | 'IN_PROGRESS' | 'COMPLETED' | 'FAILED';
  quantityIn: number | null;
  quantityOut: number | null;
  scrapCount: number | null;
  machineId?: number | null;
  employeeId?: number | null;
  toolingId?: number | null;
  operatorName?: string | null;
  operatorUsername?: string | null;  // eDHR sign-off — login from the JWT
  calibratedToolTag?: string | null; // qa-service Equipment.assetTag, verified at entry
  remarks?: string | null;
  instructionsSnapshot?: string | null;
  controlledDocumentId?: number | null;
  drawingNumber?: string | null;
  cadFileRef?: string | null;
  cncProgramRef?: string | null;
  cncProgramRevision?: string | null;
  specialProcessType?: SpecialProcessType | null;
  acceptanceSpec?: string | null;
  witnessCouponRequired?: boolean | null;
  runBatchRef?: string | null;
  temperatureC?: number | null;
  pressureBar?: number | null;
  soakDurationMinutes?: number | null;
  ndtMethod?: string | null;
  witnessCouponRef?: string | null;
  witnessCouponResult?: WitnessCouponResult | null;
  nadcapCertSnapshot?: string | null;
  riiRequired?: boolean | null;
  riiInspectorUsername?: string | null;
  riiInspectorFullName?: string | null;
  riiInspectorBadge?: string | null;
  riiStampedAt?: string | null;
  riiRemarks?: string | null;
  measurements?: StageMeasurement[];
  startedAt?: string | null;
  completedAt?: string | null;
  loggedAt: string;
}

export interface ProductionOrder {
  id: number;
  poNumber: string;
  productName: string;
  productCode?: string;
  aircraftType?: string;
  woNumber?: string;
  workOrderId?: number | null;
  plannedQuantity: number;
  producedQuantity: number;
  rejectedQuantity: number;
  status: ProductionOrderStatus;
  priority: ProductionPriority;
  plannedStartDate?: string;
  plannedEndDate?: string;
  actualStartDate?: string;
  actualEndDate?: string;
  currentStage?: string;
  productionLine?: string;
  assignedTeam?: string;
  supervisorName?: string;
  qualityStandard?: string;
  qualityNotes?: string;
  qualityPassed?: boolean | null;
  batchNumber?: string;
  remarks?: string;
  closureNotes?: string;
  createdAt: string;
  updatedAt: string;
  completionPercentage?: number;
  materials: ProductionMaterial[];
  stageLogs: ProductionStageLog[];
  outputPartId?: number | null;
  outputPartNumber?: string | null;
}

// ============================================================
// Matches: StartStageRequestDTO / CompleteStageRequestDTO (production-service)
// ============================================================
export interface StartStageRequest {
  machineId: number;
  employeeId: number;
  operatorName?: string;
  calibratedToolTag?: string | null;
}

// A PRODUCTION-type stage just reports quantity produced — no accept/reject decision.
export interface CompleteProductionStageRequest {
  quantityProduced: number;
  operatorName?: string;
  remarks?: string;
  calibratedToolTag?: string | null;
  measurements?: StageMeasurementInput[];
}

// A QA_INSPECTION-type stage — the good/rework/scrap decision.
export interface CompleteStageRequest {
  quantityGood: number;
  quantityRework: number;
  quantityScrap: number;
  inspectedBy?: string;
  remarks?: string;
  calibratedToolTag?: string | null;
  measurements?: StageMeasurementInput[];
}

// ============================================================
// Matches: ShopFloorNcrResponseDTO (production-service) — an in-process reject,
// deliberately separate from inventory-service's vendor-facing NCR system.
// ============================================================
export interface ShopFloorNcr {
  id: number;
  productionOrderId: number;
  productionMaterialId: number | null;
  partName?: string | null;
  stageLogId: number | null;
  stageName?: string | null;
  rejectedQuantity: number;
  disposition: 'SCRAP' | 'REWORK' | 'FINISHED_GOODS_REJECT';
  reasonCode?: string | null;
  description?: string | null;
  reportedBy?: string | null;
  reportedAt: string;
  reworkStageLogId?: number | null;
  status: 'OPEN' | 'RESOLVED';
  resolvedBy?: string | null;
  resolvedAt?: string | null;
  resolutionRemarks?: string | null;
}

// ============================================================
// Matches: RoutingOperationDTO / RoutingTemplateRequestDTO / RoutingTemplateResponseDTO
// (production-service) — the ordered sequence of manufacturing operations a
// part/product code must pass through.
// ============================================================
export interface RoutingOperation {
  id?: number;
  sequenceNumber: number;
  operationName: string;
  operationType: OperationType;
  operationCode?: string;
  expectedDurationMinutes?: number | null;
  workstation?: string | null;
  specialProcessType?: SpecialProcessType | null;
  acceptanceSpec?: string | null;
  witnessCouponRequired?: boolean;
  riiRequired?: boolean;
  instructions?: string | null;
  controlledDocumentId?: number | null;
  drawingNumber?: string | null;
  cadFileRef?: string | null;
  cncProgramRef?: string | null;
  cncProgramRevision?: string | null;
  parameters?: RoutingOperationParameter[];
  // Loose cross-service references into production-resource-service — see Machine/Employee.
  preferredMachineId?: number | null;
  preferredMachineCode?: string | null;
  preferredEmployeeId?: number | null;
  preferredEmployeeName?: string | null;
  // A formal requirement (unlike "preferred" above) — enforced server-side at stage start.
  requiredSkillId?: number | null;
  requiredSkillName?: string | null;
  minimumSkillLevel?: number | null;

  // A specific required tool/fixture/jig — unlike requiredSkillId (a category match),
  // this points at ONE exact Tooling row, auto-occupied when the stage starts.
  requiredToolingId?: number | null;
  requiredToolingName?: string | null;
}

export interface RoutingTemplateRequest {
  partNumber: string;
  name: string;
  description?: string;
  isActive?: boolean;
  operations: RoutingOperation[];
}

export interface RoutingTemplate {
  id: number;
  partNumber: string;
  name: string;
  description?: string | null;
  isActive: boolean;
  revisionNumber: number;
  supersedesId?: number | null;
  isCurrentRevision: boolean;
  createdAt: string;
  updatedAt?: string | null;
  operations: RoutingOperation[];
}

export interface DashboardStats {
  totalOrders: number;
  plannedOrders: number;
  inProductionOrders: number;
  qualityCheckOrders: number;
  completedOrders: number;
  onHoldOrders: number;
  cancelledOrders: number;
  totalPlannedQty: number;
  totalProducedQty: number;
  totalRejectedQty: number;
  overallCompletionRate: number;
  overallRejectionRate: number;
}

export interface ApiResponse<T> {
  status: string;
  message: string;
  data: T;
  timestamp: string;
  errors: string[] | null;
}

// Matches: SerializedUnitResponseDTO.java (production-service)
export interface SerializedUnit {
  id: number;
  serialNumber: string;
  productionOrderId: number;
  poNumber: string;
  partId?: number | null;
  partNumber?: string | null;
  outputBatchNumber?: string | null;
  status: 'BUILT';
  builtBy?: string | null;
  builtAt: string;
  createdAt: string;
}

// Matches: AsBuiltGenealogyDTO.java (production-service) — Digital Traveler / eDHR
export interface AsBuiltGenealogy {
  productionOrderId: number;
  poNumber: string;
  woNumber?: string | null;
  productName?: string | null;
  productCode?: string | null;
  outputPartId?: number | null;
  outputPartNumber?: string | null;
  outputBatchNumber?: string | null;
  plannedQuantity?: number | null;
  producedQuantity?: number | null;
  rejectedQuantity?: number | null;
  qualityStandard?: string | null;
  qualityPassed?: boolean | null;
  status?: string | null;
  startedAt?: string | null;
  completedAt?: string | null;
  serializedUnits: {
    id: number;
    serialNumber: string;
    status: string;
    builtBy?: string | null;
    builtAt: string;
  }[];
  consumedMaterials: {
    materialId: number;
    partId?: number | null;
    partName?: string | null;
    partNumber?: string | null;
    batchNumber?: string | null;
    materialIssueNumber?: string | null;
    serialNumbers?: string | null;
    heatLotNumber?: string | null;
    quantityRequired?: number | null;
    quantityConsumed?: number | null;
    quantityWasted?: number | null;
  }[];
  genealogyLinks?: {
    id: number;
    parentSerialNumber: string;
    childMaterialId?: number | null;
    childPartId?: number | null;
    childPartNumber?: string | null;
    childPartName?: string | null;
    childSerialNumber?: string | null;
    childBatchNumber?: string | null;
    heatLotNumber?: string | null;
    materialIssueNumber?: string | null;
    quantityUsed?: number | null;
    linkedBy?: string | null;
    linkedAt?: string | null;
  }[];
  operations: {
    stageId: number;
    materialId?: number | null;
    materialPartNumber?: string | null;
    sequenceNumber?: number | null;
    attemptNumber?: number | null;
    stageName: string;
    operationType?: string | null;
    status: string;
    quantityIn?: number | null;
    quantityOut?: number | null;
    scrapCount?: number | null;
    machineId?: number | null;
    employeeId?: number | null;
    toolingId?: number | null;
    calibratedToolTag?: string | null;
    operatorName?: string | null;
    operatorUsername?: string | null;
    startedAt?: string | null;
    completedAt?: string | null;
    remarks?: string | null;
    drawingNumber?: string | null;
    cncProgramRef?: string | null;
    cncProgramRevision?: string | null;
    specialProcessType?: string | null;
    acceptanceSpec?: string | null;
    runBatchRef?: string | null;
    temperatureC?: number | null;
    pressureBar?: number | null;
    soakDurationMinutes?: number | null;
    ndtMethod?: string | null;
    witnessCouponRef?: string | null;
    witnessCouponResult?: string | null;
    nadcapCertSnapshot?: string | null;
    riiRequired?: boolean | null;
    riiInspectorUsername?: string | null;
    riiInspectorFullName?: string | null;
    riiInspectorBadge?: string | null;
    riiStampedAt?: string | null;
    riiRemarks?: string | null;
    measurements?: StageMeasurement[];
  }[];
}

// Matches: GenealogyNodeDTO.java (production-service, Module 2 Step 2B)
export interface GenealogyNode {
  serialNumber?: string | null;
  partId?: number | null;
  partNumber?: string | null;
  partName?: string | null;
  batchNumber?: string | null;
  heatLotNumber?: string | null;
  materialIssueNumber?: string | null;
  sourcePoNumber?: string | null;
  builtBy?: string | null;
  builtAt?: string | null;
  quantityUsed?: number | null;
  nodeType: 'ASSEMBLY' | 'SERIAL_COMPONENT' | 'RAW_MATERIAL_LOT';
  operations?: AsBuiltGenealogy['operations'];
  children?: GenealogyNode[];
}

// Step 6B: Finite-Capacity Scheduling & Work-Centre Gantt
export interface GanttTask {
  stageLogId: number;
  productionOrderId: number;
  poNumber: string;
  productName: string;
  partNumber?: string | null;
  stageName: string;
  operationType: string;
  sequenceNumber?: number | null;
  priority: string;
  stageStatus: string;
  scheduleMode: 'RESERVED' | 'SCHEDULED' | 'PRELIMINARY';
  start: string;
  end: string;
  durationMinutes: number;
  orderDueDate?: string | null;
  lateFlag: boolean;
  machineReservationId?: number | null;
}

export interface GanttMachineLane {
  machineId: number;
  machineCode: string;
  machineName: string;
  machineType?: string | null;
  machineStatus: string;
  scheduledMinutes: number;
  capacityMinutes: number;
  utilizationPercent: number;
  tasks: GanttTask[];
}

export interface GanttScheduleResponse {
  windowStart: string;
  windowEnd: string;
  totalScheduledStages: number;
  lateStagesCount: number;
  peakUtilizationPercent: number;
  machineLanes: GanttMachineLane[];
  unassignedTasks: GanttTask[];
  warnings?: string[] | null;
}

// Step 6C: Job & Program Costing + WIP Valuation
export interface OrderCostBreakdown {
  orderId: number;
  poNumber: string;
  productName: string;
  productCode?: string | null;
  status: string;
  plannedQuantity?: number | null;
  producedQuantity?: number | null;
  rejectedQuantity?: number | null;
  programCode?: string | null;
  contractNumber?: string | null;
  standardLabourRate: number;
  standardOverheadRate: number;
  standardMaterialCost: number;
  actualMaterialCost: number;
  scrapCost: number;
  plannedMinutes: number;
  actualMinutes: number;
  standardLabourCost: number;
  actualLabourCost: number;
  standardOverheadCost: number;
  actualOverheadCost: number;
  toolingAmortizationCost: number;
  standardToolingCost?: number;
  totalStandardCost: number;
  totalActualCost: number;
  costVariance: number;
  wipValuation: number;
  unitActualCost: number;
}

export interface CostingSummary {
  totalWipValue: number;
  totalStandardCost: number;
  totalActualCost: number;
  totalVariance: number;
  totalScrapCost: number;
  totalToolingAmortization: number;
  activeWipOrderCount: number;
  orders: OrderCostBreakdown[];
}

export interface UpdateOrderCostConfig {
  programCode?: string;
  contractNumber?: string;
  standardLabourRate?: number;
  standardOverheadRate?: number;
}
