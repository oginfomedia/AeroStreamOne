package com.aerospace.production_service.service.impl;

import com.aerospace.production_service.client.ProductionResourceClient;
import com.aerospace.production_service.client.QaServiceClient;
import com.aerospace.production_service.client.dto.CalibrationUsabilityInfo;
import com.aerospace.production_service.client.dto.EmployeeInfo;
import com.aerospace.production_service.client.dto.EmployeeSkillInfo;
import com.aerospace.production_service.client.dto.MachineInfo;
import com.aerospace.production_service.client.dto.ReservationConflictInfo;
import com.aerospace.production_service.client.dto.ToolingInfo;
import com.aerospace.production_service.dto.*;
import com.aerospace.production_service.entity.*;
import com.aerospace.production_service.entity.ProductionMaterial.MaterialStatus;
import com.aerospace.production_service.entity.ProductionStageLog.StageStatus;
import com.aerospace.production_service.event.ProductionOrderCreatedEvent;
import com.aerospace.production_service.event.ProductionOrderCompletedEvent;
import com.aerospace.production_service.event.WorkOrderStatusChangedEvent;
import com.aerospace.production_service.event.producer.ProductionProducer;
import com.aerospace.production_service.exception.ResourceNotFoundException;
import com.aerospace.production_service.mapper.ProductionOrderMapper;
import com.aerospace.production_service.mapper.ShopFloorNcrMapper;
import com.aerospace.production_service.repository.*;
import com.aerospace.production_service.security.RiiSignOffVerifier;
import com.aerospace.production_service.service.ProductionOrderService;
import com.aerospace.common.numbering.DocumentSequenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductionOrderServiceImpl implements ProductionOrderService {

    private final ProductionOrderRepository orderRepository;
    private final ProductionMaterialRepository materialRepository;
    private final ProductionStageLogRepository stageLogRepository;
    private final RoutingTemplateRepository routingTemplateRepository;
    private final RoutingOperationRepository routingOperationRepository;
    private final ShopFloorNcrRepository shopFloorNcrRepository;
    private final SerializedUnitRepository serializedUnitRepository;
    private final SerialGenealogyLinkRepository genealogyLinkRepository;
    private final ProductionOrderMapper mapper;
    private final ShopFloorNcrMapper ncrMapper;
    private final ProductionProducer producer;
    private final DocumentSequenceService documentSequenceService;
    private final ProductionResourceClient productionResourceClient;
    private final QaServiceClient qaServiceClient;
    private final RiiSignOffVerifier riiSignOffVerifier;

    // ── CREATE ────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public ProductionOrderResponseDTO createOrder(ProductionOrderRequestDTO dto) {
        ProductionOrder order = mapper.toEntity(dto);
        order.setPoNumber(documentSequenceService.generate("PROD_ORDER"));

        // Persist order first so we have an ID
        ProductionOrder saved = orderRepository.save(order);

        // Attach bill of materials
        if (dto.getMaterials() != null && !dto.getMaterials().isEmpty()) {
            List<ProductionMaterial> materials = dto.getMaterials().stream()
                    .map(m -> ProductionMaterial.builder()
                            .productionOrder(saved)
                            .partId(m.getPartId())
                            .partName(m.getPartName())
                            .partNumber(m.getPartNumber())
                            .batchNumber(m.getBatchNumber())
                            .quantityRequired(m.getQuantityRequired())
                            .quantityConsumed(0)
                            .quantityWasted(0)
                            .status(MaterialStatus.PENDING)
                            .remarks(m.getRemarks())
                            .build())
                    .toList();
            materialRepository.saveAll(materials);
            // saved.materials is EAGER-fetched and was already initialized empty at the
            // first orderRepository.save() above — findById() below returns the SAME
            // managed instance from the persistence context (JPA identity map) rather
            // than re-querying, so without this the response would report an empty
            // materials list even though the rows are correctly persisted.
            saved.setMaterials(materials);
        }

        // Reload with associations
        ProductionOrder reloaded = orderRepository.findById(saved.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found after save"));

        // Publish Kafka event
        try {
            producer.sendProductionOrderCreated(
                ProductionOrderCreatedEvent.builder()
                    .productionOrderId(reloaded.getId())
                    .poNumber(reloaded.getPoNumber())
                    .productName(reloaded.getProductName())
                    .productCode(reloaded.getProductCode())
                    .aircraftType(reloaded.getAircraftType())
                    .plannedQuantity(reloaded.getPlannedQuantity())
                    .priority(reloaded.getPriority().name())
                    .productionLine(reloaded.getProductionLine())
                    .assignedTeam(reloaded.getAssignedTeam())
                    .createdBy(reloaded.getCreatedBy())
                    .batchNumber(reloaded.getBatchNumber())
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] PRODUCTION_ORDER_CREATED publish failed for poNumber={}: {}",
                    saved.getPoNumber(), ex.getMessage());
        }

        log.info("ERP: Production order created — poNumber={}", saved.getPoNumber());
        return mapper.toDTO(reloaded);
    }

    // Auto-BOM: fires on a WorkOrder's OPEN→IN_PROGRESS transition (all material
    // lines issued). Idempotent — skips if a ProductionOrder already exists for this
    // workOrderId, so a redelivered/duplicate Kafka message can't create a second one.
    @Override
    @Transactional
    public void createFromWorkOrderIssuance(WorkOrderStatusChangedEvent event) {
        if (event.getWorkOrderId() == null) {
            return;
        }
        if (!orderRepository.findByWorkOrderId(event.getWorkOrderId()).isEmpty()) {
            log.info("[AUTO-BOM] ProductionOrder already exists for workOrderId={} — skipping",
                    event.getWorkOrderId());
            return;
        }

        ProductionOrder order = ProductionOrder.builder()
                .poNumber(documentSequenceService.generate("PROD_ORDER"))
                .woNumber(event.getWoNumber())
                .workOrderId(event.getWorkOrderId())
                .productName(event.getTaskDescription())
                .productCode(event.getTaskCode())
                .aircraftType(event.getAircraftType())
                .outputPartId(event.getOutputPartId())
                .outputPartNumber(event.getOutputPartNumber())
                .plannedQuantity(1) // WorkOrder has no finished-goods quantity field — see plan's open questions
                .status(ProductionOrderStatus.RELEASED) // material's already committed — skip the manual "Release" step
                .priority(ProductionPriority.MEDIUM)
                .build();
        ProductionOrder saved = orderRepository.save(order);

        if (event.getMaterialLineItems() != null) {
            List<ProductionMaterial> materials = event.getMaterialLineItems().stream()
                    .map(l -> ProductionMaterial.builder()
                            .productionOrder(saved)
                            .partId(l.getPartId())
                            .partName(l.getPartName())
                            .partNumber(l.getPartNumber())
                            .batchNumber(l.getBatchNumber())
                            .quantityRequired(l.getQuantityRequired())
                            .quantityConsumed(l.getQuantityIssued())
                            .quantityWasted(0)
                            .status(MaterialStatus.PENDING)
                            .build())
                    .toList();
            materialRepository.saveAll(materials);
        }

        try {
            producer.sendProductionOrderCreated(
                ProductionOrderCreatedEvent.builder()
                    .productionOrderId(saved.getId())
                    .poNumber(saved.getPoNumber())
                    .productName(saved.getProductName())
                    .productCode(saved.getProductCode())
                    .aircraftType(saved.getAircraftType())
                    .plannedQuantity(saved.getPlannedQuantity())
                    .priority(saved.getPriority().name())
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] PRODUCTION_ORDER_CREATED publish failed for auto-created poNumber={}: {}",
                    saved.getPoNumber(), ex.getMessage());
        }

        log.info("[AUTO-BOM] ProductionOrder {} auto-created from WorkOrder {} ({} BOM lines)",
                saved.getPoNumber(), event.getWoNumber(),
                event.getMaterialLineItems() != null ? event.getMaterialLineItems().size() : 0);
    }

    // ── READ ──────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public ProductionOrderResponseDTO getById(Long id) {
        return mapper.toDTO(findOrThrow(id));
    }

    @Override
    @Transactional(readOnly = true)
    public ProductionOrderResponseDTO getByPoNumber(String poNumber) {
        return mapper.toDTO(orderRepository.findByPoNumber(poNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Production order not found: " + poNumber)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductionOrderResponseDTO> getAll() {
        return orderRepository.findAll().stream().map(mapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductionOrderResponseDTO> getByWorkOrderId(Long workOrderId) {
        return orderRepository.findByWorkOrderId(workOrderId).stream().map(mapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductionOrderNeedingPartResponse> findProductionOrdersNeedingPart(Long partId) {
        return materialRepository.findByPartId(partId).stream()
                .filter(m -> m.getStatus() == MaterialStatus.PENDING)
                .filter(m -> m.getProductionOrder().getWorkOrderId() == null)
                .filter(m -> m.getProductionOrder().getStatus() != ProductionOrderStatus.COMPLETED
                        && m.getProductionOrder().getStatus() != ProductionOrderStatus.CANCELLED)
                .map(m -> ProductionOrderNeedingPartResponse.builder()
                        .productionOrderId(m.getProductionOrder().getId())
                        .poNumber(m.getProductionOrder().getPoNumber())
                        .materialId(m.getId())
                        .partName(m.getPartName())
                        .quantityRequired(m.getQuantityRequired())
                        .quantityConsumed(m.getQuantityConsumed())
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.aerospace.production_service.dto.ActiveOrderUsingPartResponse> findActiveOrdersUsingPart(Long partId) {
        // Unlike needing-part, this includes Work-Order-linked orders and lines already issued:
        // an engineering change affects every open order building with this part.
        return materialRepository.findByPartId(partId).stream()
                .map(ProductionMaterial::getProductionOrder)
                .filter(o -> o.getStatus() != ProductionOrderStatus.COMPLETED
                        && o.getStatus() != ProductionOrderStatus.CANCELLED)
                .collect(Collectors.toMap(ProductionOrder::getId, o -> o, (a, b) -> a, java.util.LinkedHashMap::new))
                .values().stream()
                .map(o -> com.aerospace.production_service.dto.ActiveOrderUsingPartResponse.builder()
                        .productionOrderId(o.getId())
                        .poNumber(o.getPoNumber())
                        .status(o.getStatus().name())
                        .woNumber(o.getWoNumber())
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductionOrderResponseDTO> getAllPaged(Pageable pageable) {
        return orderRepository.findAll(pageable).map(mapper::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductionOrderResponseDTO> getByStatus(ProductionOrderStatus status) {
        return orderRepository.findByStatus(status).stream().map(mapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductionOrderResponseDTO> searchByProductName(String name) {
        return orderRepository.findByProductNameContainingIgnoreCase(name)
                .stream().map(mapper::toDTO).toList();
    }

    @Override
    public List<ProductionOrderResponseDTO> getOverdueOrders() {
        return orderRepository.findOverdueOrders(LocalDateTime.now())
                .stream().map(mapper::toDTO).toList();
    }

    // ── UPDATE ────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public ProductionOrderResponseDTO updateOrder(Long id, ProductionOrderRequestDTO dto) {
        ProductionOrder order = findOrThrow(id);
        if (order.getStatus() == ProductionOrderStatus.COMPLETED ||
            order.getStatus() == ProductionOrderStatus.CANCELLED) {
            throw new IllegalStateException("Cannot update a " + order.getStatus() + " order");
        }

        order.setProductName(dto.getProductName());
        order.setProductCode(dto.getProductCode());
        order.setOutputPartId(dto.getOutputPartId());
        order.setOutputPartNumber(dto.getOutputPartNumber());
        order.setAircraftType(dto.getAircraftType());
        order.setPlannedQuantity(dto.getPlannedQuantity());
        order.setPriority(dto.getPriority());
        order.setPlannedStartDate(dto.getPlannedStartDate());
        order.setPlannedEndDate(dto.getPlannedEndDate());
        order.setProductionLine(dto.getProductionLine());
        order.setAssignedTeam(dto.getAssignedTeam());
        order.setSupervisorName(dto.getSupervisorName());
        order.setQualityStandard(dto.getQualityStandard());
        order.setQualityNotes(dto.getQualityNotes());
        order.setBatchNumber(dto.getBatchNumber());
        order.setRemarks(dto.getRemarks());

        return mapper.toDTO(orderRepository.save(order));
    }

    @Override
    @Transactional
    public void deleteOrder(Long id) {
        ProductionOrder order = findOrThrow(id);
        if (order.getStatus() == ProductionOrderStatus.IN_PRODUCTION) {
            throw new IllegalStateException("Cannot delete an order that is IN_PRODUCTION");
        }
        if (!shopFloorNcrRepository.findByProductionOrderId(id).isEmpty()) {
            throw new IllegalStateException(
                "Cannot delete: this order has Non-Conformance Records (NCRs) that must be " +
                "preserved for quality traceability. Cancel the order instead if it's no longer needed.");
        }
        // Deleting cascades the stage logs away — free whatever a still-running stage holds
        // first, or the machine/employee/tool stay IN_OPERATION against a stage that no longer exists.
        releaseResourcesOfRunningStages(id);
        orderRepository.delete(order);
        log.info("ERP: Production order deleted — id={}", id);
    }

    // Frees the machine, employee and tool held by any IN_PROGRESS stage of the order without
    // recording output — used when the order is cancelled or deleted mid-stage. No tool shots
    // are added because the operation never completed.
    private void releaseResourcesOfRunningStages(Long orderId) {
        for (ProductionStageLog stage : stageLogRepository.findByProductionOrderIdAndStatus(orderId, StageStatus.IN_PROGRESS)) {
            if (stage.getMachineId() != null) {
                productionResourceClient.releaseMachine(stage.getMachineId());
            }
            if (stage.getEmployeeId() != null) {
                productionResourceClient.releaseEmployee(stage.getEmployeeId());
            }
            if (stage.getToolingId() != null) {
                productionResourceClient.releaseTooling(stage.getToolingId(), 0);
            }
            log.info("ERP: Released resources of running stage {} ('{}') on order {}",
                    stage.getId(), stage.getStageName(), orderId);
        }
    }


    // ── LIFECYCLE TRANSITIONS ─────────────────────────────────────────────────

    @Override
    @Transactional
    public ProductionOrderResponseDTO releaseOrder(Long id) {
        ProductionOrder order = findOrThrow(id);
        assertStatus(order, ProductionOrderStatus.PLANNED, "release");
        order.setStatus(ProductionOrderStatus.RELEASED);
        log.info("ERP: Order RELEASED — poNumber={}", order.getPoNumber());
        return mapper.toDTO(orderRepository.save(order));
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO startProduction(Long id, List<Long> skipRoutingForMaterialIds) {
        ProductionOrder order = findOrThrow(id);
        if (order.getStatus() != ProductionOrderStatus.RELEASED &&
            order.getStatus() != ProductionOrderStatus.ON_HOLD) {
            throw new IllegalStateException(
                    "Order must be RELEASED or ON_HOLD to start production");
        }

        // Routing expansion — generate the whole ordered PENDING skeleton per BOM line
        // upfront (not lazily), so the per-line stepper UI can show the full remaining
        // sequence and the final-assembly gate is a simple "last sequence COMPLETED" check.
        List<Long> skipIds = skipRoutingForMaterialIds != null ? skipRoutingForMaterialIds : List.of();
        for (ProductionMaterial material : order.getMaterials()) {
            if (skipIds.contains(material.getId())) {
                continue; // supervisor override — e.g. a bought-complete part needs no routing
            }
            RoutingTemplate template = routingTemplateRepository
                    .findFirstByPartNumberAndIsActiveTrueAndIsCurrentRevisionTrue(material.getPartNumber())
                    .orElseThrow(() -> new IllegalStateException(
                            "No active Routing Template found for part '" + material.getPartNumber()
                            + "' (BOM line id " + material.getId() + "). Create one, or pass its id in "
                            + "?skipRoutingForMaterialIds= to skip routing for this line."));

            List<RoutingOperation> ops = template.getOperations().stream()
                    .sorted(Comparator.comparing(RoutingOperation::getSequenceNumber))
                    .toList();
            for (RoutingOperation op : ops) {
                ProductionStageLog stage = ProductionStageLog.builder()
                        .productionOrder(order)
                        .productionMaterial(material)
                        .sequenceNumber(op.getSequenceNumber())
                        .attemptNumber(1)
                        .routingOperationId(op.getId())
                        .operationType(op.getOperationType())
                        .stageName(op.getOperationName())
                        .stageCode(op.getOperationCode())
                        .status(StageStatus.PENDING)
                        .instructionsSnapshot(op.getInstructions())
                        .controlledDocumentId(op.getControlledDocumentId())
                        .drawingNumber(op.getDrawingNumber())
                        .cadFileRef(op.getCadFileRef())
                        .cncProgramRef(op.getCncProgramRef())
                        .cncProgramRevision(op.getCncProgramRevision())
                        .specialProcessType(op.getSpecialProcessType())
                        .acceptanceSpec(op.getAcceptanceSpec())
                        .witnessCouponRequired(Boolean.TRUE.equals(op.getWitnessCouponRequired()))
                        .riiRequired(Boolean.TRUE.equals(op.getRiiRequired()))
                        .build();
                if (op.getParameters() != null) {
                    for (RoutingOperationParameter p : op.getParameters()) {
                        stage.getMeasurements().add(ProductionStageMeasurement.builder()
                                .stageLog(stage)
                                .parameterId(p.getId())
                                .sequenceNo(p.getSequenceNo())
                                .paramName(p.getParamName())
                                .nominalValue(p.getNominalValue())
                                .tolerancePlus(p.getTolerancePlus())
                                .toleranceMinus(p.getToleranceMinus())
                                .unit(p.getUnit())
                                .critical(p.isCritical())
                                .build());
                    }
                }
                stageLogRepository.save(stage);
            }
        }

        order.setStatus(ProductionOrderStatus.IN_PRODUCTION);
        order.setActualStartDate(LocalDateTime.now());
        orderRepository.save(order);

        try {
            producer.sendProductionOrderStarted(order.getId(),
                    order.getPoNumber(), order.getProductName());
        } catch (Exception ex) {
            log.warn("[KAFKA] PRODUCTION_ORDER_STARTED publish failed: {}", ex.getMessage());
        }

        log.info("ERP: Order IN_PRODUCTION — poNumber={}", order.getPoNumber());
        return mapper.toDTO(orderRepository.findById(id).orElse(order));
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO moveToQualityCheck(Long id, Integer producedQty,
                                                          Integer rejectedQty) {
        ProductionOrder order = findOrThrow(id);
        // IN_ASSEMBLY: the routing-driven path (Final Assembly stage just ran).
        // IN_PRODUCTION: kept for orders created the old way, with no BOM/routing at
        // all, that never go through the assembly gate.
        if (order.getStatus() != ProductionOrderStatus.IN_PRODUCTION
                && order.getStatus() != ProductionOrderStatus.IN_ASSEMBLY) {
            throw new IllegalStateException(
                    "Cannot move to QA. Order must be IN_PRODUCTION or IN_ASSEMBLY but is " + order.getStatus());
        }

        // startAssembly() opens an order-level "Final Assembly" stage log (no
        // productionMaterial — it isn't tied to any one BOM line) but nothing ever closed
        // it out, so it sat IN_PROGRESS forever on the Stages tab even after the order
        // itself completed. Close it here, since this is the point where assembly is done.
        ProductionStageLog closedAssemblyStage = null;
        if (order.getStatus() == ProductionOrderStatus.IN_ASSEMBLY) {
            for (ProductionStageLog s : stageLogRepository.findByProductionOrderIdAndProductionMaterialIsNull(id)) {
                if (s.getStatus() == StageStatus.IN_PROGRESS) {
                    s.setStatus(StageStatus.COMPLETED);
                    s.setCompletedAt(LocalDateTime.now());
                    s.setQuantityOut(producedQty);
                    s.setOperatorUsername(currentUsername());
                    closedAssemblyStage = stageLogRepository.save(s);
                }
            }
        }

        order.setStatus(ProductionOrderStatus.QUALITY_CHECK);
        order.setProducedQuantity(producedQty != null ? producedQty : order.getProducedQuantity());
        order.setRejectedQuantity(rejectedQty != null ? rejectedQty : 0);

        // Finished-goods reject — same traceability pattern as shop-floor scrap
        // (completeInspectionStage), but not tied to any one BOM line, so
        // productionMaterial stays null. Nothing to disposition here (no single
        // material's quantityWasted applies to a whole-unit reject) — this is purely a
        // record that N finished units didn't pass.
        if (rejectedQty != null && rejectedQty > 0) {
            shopFloorNcrRepository.save(ShopFloorNcr.builder()
                    .productionOrderId(order.getId())
                    .productionMaterial(null)
                    .stageLog(closedAssemblyStage)
                    .rejectedQuantity(rejectedQty)
                    .disposition(ShopFloorDisposition.FINISHED_GOODS_REJECT)
                    .description("Finished-goods reject recorded at Send to QA (produced "
                            + (producedQty != null ? producedQty : 0) + ", rejected " + rejectedQty + ")")
                    .reportedBy(order.getSupervisorName())
                    .build());
            log.info("[NCR] Finished-goods reject recorded — order={} qty={}", order.getPoNumber(), rejectedQty);
        }

        log.info("ERP: Order moved to QUALITY_CHECK — poNumber={}", order.getPoNumber());
        return mapper.toDTO(orderRepository.save(order));
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO completeOrder(Long id, Boolean qualityPassed,
                                                     String qualityNotes, String closureNotes,
                                                     String outputLocationCode) {
        ProductionOrder order = findOrThrow(id);
        assertStatus(order, ProductionOrderStatus.QUALITY_CHECK, "complete");
        if(order.getOutputPartId() == null) {
            throw new IllegalStateException(
                "Cannot complete: no output part set on this order. Edit the order and select which " +
                "Part this run produces before completing."
            );
        }
        // Don't just trust the caller's flag — a "quality passed" claim must be backed
        // by every BOM line actually having a completed, passing final QA inspection
        // (readyForAssembly is only ever set true by completeInspectionStage on a real
        // passing result, so this is the same signal that gate already relies on).
        if (Boolean.TRUE.equals(qualityPassed)) {
            boolean allInspected = order.getMaterials().stream()
                    .allMatch(m -> Boolean.TRUE.equals(m.getReadyForAssembly()));
            if (!allInspected) {
                throw new IllegalStateException(
                        "Cannot mark this order as quality-passed — not every BOM line has a completed, " +
                        "passing final QA inspection yet.");
            }
        }
        List<ShopFloorNcr> openNcrs = shopFloorNcrRepository.findByProductionOrderIdAndStatus(id, NcrStatus.OPEN);
        if (!openNcrs.isEmpty()) {
            ShopFloorNcr first = openNcrs.get(0);
            throw new IllegalStateException(
                "Cannot complete: " + openNcrs.size() + " unresolved NCR(s) exist (e.g. " + first.getDisposition() +
                (first.getProductionMaterial() != null ? " on " + first.getProductionMaterial().getPartName() : "") +
                "). Resolve them first.");
        }

        order.setStatus(ProductionOrderStatus.COMPLETED);
        order.setActualEndDate(LocalDateTime.now());
        order.setQualityPassed(qualityPassed);
        order.setQualityNotes(qualityNotes);
        order.setClosureNotes(closureNotes);
        orderRepository.save(order);

        List<String> builtSerials = serializeUnits(order);

        try {
            producer.sendProductionOrderCompleted(
                ProductionOrderCompletedEvent.builder()
                    .productionOrderId(order.getId())
                    .poNumber(order.getPoNumber())
                    .productName(order.getProductName())
                    .productCode(order.getProductCode())
                    .outputPartId(order.getOutputPartId())
                    .outputPartNumber(order.getOutputPartNumber())
                    .outputLocationCode(outputLocationCode)
                    .aircraftType(order.getAircraftType())
                    .plannedQuantity(order.getPlannedQuantity())
                    .producedQuantity(order.getProducedQuantity())
                    .rejectedQuantity(order.getRejectedQuantity())
                    .qualityPassed(qualityPassed)
                    .qualityNotes(qualityNotes)
                    .supervisorName(order.getSupervisorName())
                    .closureNotes(closureNotes)
                    .batchNumber(order.getBatchNumber())
                    .serialNumbers(builtSerials)
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] PRODUCTION_ORDER_COMPLETED publish failed: {}", ex.getMessage());
        }

        log.info("ERP: Order COMPLETED — poNumber={}, qualityPassed={}", order.getPoNumber(), qualityPassed);
        return mapper.toDTO(order);
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO putOnHold(Long id, String reason) {
        ProductionOrder order = findOrThrow(id);
        if (order.getStatus() == ProductionOrderStatus.COMPLETED ||
            order.getStatus() == ProductionOrderStatus.CANCELLED) {
            throw new IllegalStateException("Cannot put a " + order.getStatus() + " order on hold");
        }
        order.setStatus(ProductionOrderStatus.ON_HOLD);
        order.setRemarks(reason);
        orderRepository.save(order);

        try {
            producer.sendProductionOrderOnHold(order.getId(), order.getPoNumber(), reason);
        } catch (Exception ex) {
            log.warn("[KAFKA] PRODUCTION_ORDER_ON_HOLD publish failed: {}", ex.getMessage());
        }
        return mapper.toDTO(order);
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO cancelOrder(Long id, String reason) {
        ProductionOrder order = findOrThrow(id);
        if (order.getStatus() == ProductionOrderStatus.COMPLETED) {
            throw new IllegalStateException("Cannot cancel a COMPLETED order");
        }
        order.setStatus(ProductionOrderStatus.CANCELLED);
        order.setClosureNotes(reason);
        orderRepository.save(order);
        releaseResourcesOfRunningStages(order.getId());

        try {
            producer.sendProductionOrderCancelled(order.getId(), order.getPoNumber(), reason);
        } catch (Exception ex) {
            log.warn("[KAFKA] PRODUCTION_ORDER_CANCELLED publish failed: {}", ex.getMessage());
        }
        return mapper.toDTO(order);
    }

    // ── MATERIAL MANAGEMENT ───────────────────────────────────────────────────

    @Override
    @Transactional
    public ProductionOrderResponseDTO consumeMaterial(Long orderId, Long materialId,
                                                      int consumed, int wasted, String remarks,
                                                      String batchNumber, String materialIssueNumber,
                                                      String serialNumbers, String heatLotNumber) {
        findOrThrow(orderId); // validate order exists
        ProductionMaterial material = materialRepository.findById(materialId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Material not found: " + materialId));

        if (material.getQuantityRequired() != null &&
                (consumed + wasted) > material.getQuantityRequired()) {
            throw new IllegalStateException("Consumed + Wasted exceeds required quantity");
        }

        material.setQuantityConsumed(consumed);
        material.setQuantityWasted(wasted);
        material.setStatus(MaterialStatus.CONSUMED);
        if (remarks != null && !remarks.isBlank()) {
            material.setRemarks(remarks);
        }
        if (batchNumber != null && !batchNumber.isBlank()) {
            material.setBatchNumber(mergeCommaTokens(material.getBatchNumber(), batchNumber, 255));
        }
        if (materialIssueNumber != null && !materialIssueNumber.isBlank()) {
            material.setMaterialIssueNumber(mergeCommaTokens(material.getMaterialIssueNumber(), materialIssueNumber, 255));
        }
        if (serialNumbers != null && !serialNumbers.isBlank()) {
            material.setSerialNumbers(mergeCommaTokens(material.getSerialNumbers(), serialNumbers, 2000));
        }
        if (heatLotNumber != null && !heatLotNumber.isBlank()) {
            material.setHeatLotNumber(mergeCommaTokens(material.getHeatLotNumber(), heatLotNumber, 255));
        }
        materialRepository.save(material);

        log.info("ERP: Material consumed — orderId={}, partId={}, qty={}",
                orderId, material.getPartId(), consumed);
        return mapper.toDTO(findOrThrow(orderId));
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO returnMaterial(Long orderId, Long materialId, String remarks) {
        findOrThrow(orderId);
        ProductionMaterial material = materialRepository.findById(materialId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Material not found: " + materialId));
        material.setStatus(MaterialStatus.RETURNED);
        material.setRemarks(remarks);
        materialRepository.save(material);
        return mapper.toDTO(findOrThrow(orderId));
    }

    // ── STAGE LOGGING ─────────────────────────────────────────────────────────

    @Override
    @Transactional
    public ProductionOrderResponseDTO addStageLog(Long orderId, StageLogRequestDTO dto) {
        ProductionOrder order = findOrThrow(orderId);

        ProductionStageLog stageLog = ProductionStageLog.builder()
                .productionOrder(order)
                .stageName(dto.getStageName())
                .stageCode(dto.getStageCode())
                .status(dto.getStatus())
                .quantityIn(dto.getQuantityIn())
                .quantityOut(dto.getQuantityOut())
                .scrapCount(dto.getScrapCount())
                .operatorName(dto.getOperatorName())
                .operatorUsername(currentUsername())
                .calibratedToolTag(verifiedCalibratedToolTag(dto.getCalibratedToolTag()))
                .remarks(dto.getRemarks())
                .startedAt(dto.getStartedAt())
                .completedAt(dto.getCompletedAt())
                .build();

        stageLogRepository.save(stageLog);

        try {
            producer.sendStageLogAdded(orderId, order.getPoNumber(),
                    dto.getStageName(), dto.getStatus().name());
        } catch (Exception ex) {
            log.warn("[KAFKA] STAGE_LOG_ADDED publish failed: {}", ex.getMessage());
        }

        log.info("ERP: Stage log added — orderId={}, stage={}, status={}",
                orderId, dto.getStageName(), dto.getStatus());
        return mapper.toDTO(findOrThrow(orderId));
    }

    // ── ROUTING-DRIVEN PER-BOM-LINE STAGES ───────────────────────────────────

    @Override
    @Transactional
    public StageLogResponseDTO startStage(Long orderId, Long materialId, Long stageId, StartStageRequestDTO dto) {
        findOrThrow(orderId); // validate order exists
        ProductionMaterial material = findMaterialOrThrow(materialId);
        ProductionStageLog stage = findStageForUpdateOrThrow(stageId);

        if (stage.getProductionMaterial() == null || !stage.getProductionMaterial().getId().equals(materialId)) {
            throw new IllegalStateException("Stage " + stageId + " does not belong to material " + materialId);
        }
        if (stage.getStatus() != StageStatus.PENDING) {
            throw new IllegalStateException("Stage must be PENDING to start (current: " + stage.getStatus() + ")");
        }
        if (dto.getMachineId() == null || dto.getEmployeeId() == null) {
            throw new IllegalArgumentException("A machine and an employee must be selected to start this stage");
        }

        int quantityIn;
        if (stage.getSequenceNumber() != null && stage.getSequenceNumber() == 1) {
            quantityIn = material.getQuantityRequired() != null ? material.getQuantityRequired() : 0;
        } else {
            ProductionStageLog prior = stageLogRepository
                    .findFirstByProductionMaterial_IdAndSequenceNumberOrderByAttemptNumberDesc(
                            materialId, stage.getSequenceNumber() - 1)
                    .orElseThrow(() -> new IllegalStateException("Prior operation not found for sequence "
                            + (stage.getSequenceNumber() - 1)));
            if (prior.getStatus() != StageStatus.COMPLETED) {
                throw new IllegalStateException(
                        "Prior operation (" + prior.getStageName() + ") is not complete yet");
            }
            quantityIn = prior.getQuantityOut() != null ? prior.getQuantityOut() : 0;
        }

        // Real eligibility check — not a UI dropdown filter — then lock both so nothing
        // else can start using them while this stage is running.
        MachineInfo machine = productionResourceClient.getMachine(dto.getMachineId());
        if (!"ACTIVE".equals(machine.getStatus())) {
            throw new IllegalStateException(
                    "Machine " + machine.getMachineCode() + " is not ACTIVE (current: " + machine.getStatus() + ")");
        }
        if (machine.isOverdue()) {
            throw new IllegalStateException(
                    "Machine " + machine.getMachineCode() + " is overdue for maintenance and cannot be assigned");
        }
        EmployeeInfo employee = productionResourceClient.getEmployee(dto.getEmployeeId());
        if (!"ACTIVE".equals(employee.getStatus())) {
            throw new IllegalStateException(
                    "Employee " + employee.getEmployeeCode() + " is not ACTIVE (current: " + employee.getStatus() + ")");
        }

        // Reservations are advance bookings, separate from occupancy — but a stage
        // must not start on a machine/employee someone else has reserved for the
        // exact time it's trying to start. excludeProductionOrderId=orderId means a
        // reservation that DOES belong to this order never blocks its own stage.
        ReservationConflictInfo machineConflict = productionResourceClient.getMachineReservationConflict(dto.getMachineId(), orderId);
        if (machineConflict != null) {
            throw new IllegalStateException(
                    "Machine " + machine.getMachineCode() + " is reserved by another order ("
                            + machineConflict.getReservedFrom() + " to " + machineConflict.getReservedTo()
                            + ", booked by " + machineConflict.getCreatedBy() + ")");
        }
        ReservationConflictInfo employeeConflict = productionResourceClient.getEmployeeReservationConflict(dto.getEmployeeId(), orderId);
        if (employeeConflict != null) {
            throw new IllegalStateException(
                    "Employee " + employee.getEmployeeCode() + " is reserved by another order ("
                            + employeeConflict.getReservedFrom() + " to " + employeeConflict.getReservedTo()
                            + ", booked by " + employeeConflict.getCreatedBy() + ")");
        }

        // Formal skill/tooling requirements — only enforced if the routing step
        // actually set one (both optional; a step with neither accepts any active
        // employee and needs no tool). Looked up once and reused by both checks below.
        RoutingOperation routingOp = stage.getRoutingOperationId() != null
                ? routingOperationRepository.findById(stage.getRoutingOperationId()).orElse(null)
                : null;

        if (stage.getOperationType() == OperationType.SPECIAL_PROCESS
                && (routingOp == null || routingOp.getRequiredSkillId() == null)) {
            throw new IllegalStateException(
                    "Special process stage '" + stage.getStageName()
                            + "' has no required NADCAP skill configured on its routing step.");
        }

        if (routingOp != null && routingOp.getRequiredSkillId() != null) {
            int minLevel = routingOp.getMinimumSkillLevel() != null ? routingOp.getMinimumSkillLevel() : 1;
            EmployeeSkillInfo matchedSkill = employee.getSkills() == null ? null : employee.getSkills().stream()
                    .filter(s -> routingOp.getRequiredSkillId().equals(s.getSkillId()))
                    .findFirst().orElse(null);

            boolean notExpired = matchedSkill != null
                    && !"EXPIRED".equals(matchedSkill.getStatus())
                    && !"REVOKED".equals(matchedSkill.getStatus())
                    && (matchedSkill.getExpiryDate() == null || matchedSkill.getExpiryDate().isBlank()
                            || !LocalDate.parse(matchedSkill.getExpiryDate()).isBefore(LocalDate.now()));

            String skillLabel = (routingOp.getRequiredSkillName() != null && !routingOp.getRequiredSkillName().isBlank())
                    ? routingOp.getRequiredSkillName()
                    : (matchedSkill != null && matchedSkill.getSkillName() != null && !matchedSkill.getSkillName().isBlank()
                            ? matchedSkill.getSkillName()
                            : "Skill #" + routingOp.getRequiredSkillId());

            if (matchedSkill == null || !notExpired
                    || matchedSkill.getLevel() == null || matchedSkill.getLevel() < minLevel) {
                throw new IllegalStateException(
                        "Employee " + employee.getEmployeeCode() + " does not hold an ACTIVE, non-expired '"
                                + skillLabel
                                + "' qualification at level " + minLevel + " or higher (required for this operation)");
            }

            if (stage.getOperationType() == OperationType.SPECIAL_PROCESS && !matchedSkill.isNadcapAccredited()) {
                throw new IllegalStateException(
                        "NADCAP qualification gate: Skill '" + skillLabel
                                + "' held by " + employee.getEmployeeCode() + " is not NADCAP-accredited.");
            }

            boolean certRequired = stage.getOperationType() == OperationType.SPECIAL_PROCESS
                    || matchedSkill.isCertificationRequired()
                    || matchedSkill.isNadcapAccredited();
            if (certRequired && (matchedSkill.getCertificateNumber() == null || matchedSkill.getCertificateNumber().isBlank())) {
                throw new IllegalStateException(
                        "NADCAP qualification gate: Employee " + employee.getEmployeeCode()
                                + " has no active Certificate Number recorded for '" + skillLabel + "'");
            }
            if (matchedSkill.getCertificateNumber() != null && !matchedSkill.getCertificateNumber().isBlank()) {
                String snap = "Cert #" + matchedSkill.getCertificateNumber().trim()
                        + (matchedSkill.getExpiryDate() != null ? " (exp " + matchedSkill.getExpiryDate() + ")" : "")
                        + (matchedSkill.getNadcapProcessCode() != null ? " [" + matchedSkill.getNadcapProcessCode() + "]" : "");
                stage.setNadcapCertSnapshot(snap);
            }
        }

        // A required tool is a specific instance (unlike the skill category match
        // above) — resolved from the routing step itself, not chosen by the operator.
        Long requiredToolingId = routingOp != null ? routingOp.getRequiredToolingId() : null;
        if (requiredToolingId != null) {
            ToolingInfo tooling = productionResourceClient.getTooling(requiredToolingId);
            if (!"ACTIVE".equals(tooling.getStatus())) {
                throw new IllegalStateException(
                        "Tool " + tooling.getToolCode() + " (required for this operation) is not ACTIVE (current: "
                                + tooling.getStatus() + ")");
            }
            if ("IN_OPERATION".equals(tooling.getOccupancy())) {
                throw new IllegalStateException(
                        "Tool " + tooling.getToolCode() + " (required for this operation) is currently in use on another operation");
            }
            if (tooling.getMaxShotLimit() != null && tooling.getCurrentShotCount() != null
                    && tooling.getCurrentShotCount() >= tooling.getMaxShotLimit()) {
                throw new IllegalStateException(
                        "Tool " + tooling.getToolCode() + " has reached its shot limit (" + tooling.getMaxShotLimit()
                                + ") — send for regrind before assigning");
            }
            ReservationConflictInfo toolingConflict = productionResourceClient.getToolingReservationConflict(requiredToolingId, orderId);
            if (toolingConflict != null) {
                throw new IllegalStateException(
                        "Tool " + tooling.getToolCode() + " is reserved by another order ("
                                + toolingConflict.getReservedFrom() + " to " + toolingConflict.getReservedTo()
                                + ", booked by " + toolingConflict.getCreatedBy() + ")");
            }
        }

        // Verified BEFORE any machine/employee/tool is locked, so a rejected tag never
        // leaves resources held.
        String calibratedToolTag = verifiedCalibratedToolTag(dto.getCalibratedToolTag());

        productionResourceClient.occupyMachine(dto.getMachineId(), stage.getId());
        try {
            productionResourceClient.occupyEmployee(dto.getEmployeeId(), stage.getId());
        } catch (RuntimeException ex) {
            // Employee lock failed after the machine lock succeeded — release the machine
            // rather than leave it falsely held for a stage that never actually started.
            productionResourceClient.releaseMachine(dto.getMachineId());
            throw ex;
        }
        if (requiredToolingId != null) {
            try {
                productionResourceClient.occupyTooling(requiredToolingId, stage.getId());
            } catch (RuntimeException ex) {
                // Tooling lock failed after machine+employee locks succeeded — release
                // both rather than leave them falsely held for a stage that never started.
                productionResourceClient.releaseEmployee(dto.getEmployeeId());
                productionResourceClient.releaseMachine(dto.getMachineId());
                throw ex;
            }
        }

        stage.setQuantityIn(quantityIn);
        stage.setStatus(StageStatus.IN_PROGRESS);
        stage.setStartedAt(LocalDateTime.now());
        stage.setMachineId(dto.getMachineId());
        stage.setEmployeeId(dto.getEmployeeId());
        stage.setToolingId(requiredToolingId);
        stage.setOperatorName(dto.getOperatorName() != null && !dto.getOperatorName().isBlank()
                ? dto.getOperatorName() : employee.getName());
        stage.setOperatorUsername(currentUsername());
        stage.setCalibratedToolTag(calibratedToolTag);
        log.info("[STAGE] Started — order={} material={} stage={} (seq {}) qtyIn={} machine={} employee={}{}",
                orderId, materialId, stage.getStageName(), stage.getSequenceNumber(), quantityIn,
                machine.getMachineCode(), employee.getEmployeeCode(),
                requiredToolingId != null ? " tooling=" + requiredToolingId : "");
        return mapper.toStageLogDTO(stageLogRepository.save(stage));
    }

    // A PRODUCTION-type stage (Cutting, Drilling, ...) — reports quantity produced
    // only. No accept/reject decision here; that's the following QA_INSPECTION
    // stage's job. Always completes successfully (a production step doesn't reject).
    @Override
    @Transactional
    public StageLogResponseDTO completeProductionStage(Long orderId, Long materialId, Long stageId,
                                                        CompleteProductionStageRequestDTO dto) {
        ProductionOrder order = findOrThrow(orderId);
        ProductionMaterial material = findMaterialOrThrow(materialId);
        ProductionStageLog stage = findStageForUpdateOrThrow(stageId);

        if (stage.getOperationType() != null
                && stage.getOperationType() != OperationType.PRODUCTION
                && stage.getOperationType() != OperationType.SPECIAL_PROCESS) {
            throw new IllegalArgumentException("Stage " + stageId + " is a " + stage.getOperationType()
                    + " stage — use complete-inspection instead.");
        }
        if (stage.getStatus() != StageStatus.IN_PROGRESS) {
            throw new IllegalStateException("Stage must be IN_PROGRESS to complete (current: " + stage.getStatus() + ")");
        }

        int rawQtyProduced = dto.getQuantityProduced() != null ? dto.getQuantityProduced() : 0;
        if (rawQtyProduced < 0) {
            throw new IllegalArgumentException("Quantity produced cannot be negative.");
        }
        if (stage.getQuantityIn() != null && rawQtyProduced > stage.getQuantityIn()) {
            throw new IllegalArgumentException("Quantity produced (" + rawQtyProduced
                    + ") cannot exceed stage input quantity (" + stage.getQuantityIn() + ").");
        }

        boolean isSpecial = stage.getOperationType() == OperationType.SPECIAL_PROCESS;
        boolean couponFailed = false;
        if (isSpecial) {
            if (dto.getRunBatchRef() == null || dto.getRunBatchRef().isBlank()) {
                throw new IllegalArgumentException(
                        "Furnace / Autoclave / NDT Run Batch # is required to complete a SPECIAL_PROCESS stage.");
            }
            if (dto.getTemperatureC() != null && dto.getTemperatureC().compareTo(new BigDecimal("-273.15")) < 0) {
                throw new IllegalArgumentException("Temperature cannot be below absolute zero (-273.15 °C).");
            }
            if (dto.getPressureBar() != null && dto.getPressureBar().signum() < 0) {
                throw new IllegalArgumentException("Pressure (bar) cannot be negative.");
            }
            if (dto.getSoakDurationMinutes() != null && dto.getSoakDurationMinutes() < 0) {
                throw new IllegalArgumentException("Soak duration (minutes) cannot be negative.");
            }
            SpecialProcessType spt = stage.getSpecialProcessType();
            if (spt == SpecialProcessType.HEAT_TREATMENT) {
                if (dto.getTemperatureC() == null) {
                    throw new IllegalArgumentException("Temperature (°C) is required for HEAT_TREATMENT.");
                }
                if (dto.getSoakDurationMinutes() == null || dto.getSoakDurationMinutes() <= 0) {
                    throw new IllegalArgumentException("Positive soak duration (minutes) is required for HEAT_TREATMENT.");
                }
            } else if (spt == SpecialProcessType.COMPOSITE_CURE) {
                if (dto.getTemperatureC() == null || dto.getPressureBar() == null
                        || dto.getSoakDurationMinutes() == null || dto.getSoakDurationMinutes() <= 0) {
                    throw new IllegalArgumentException(
                            "Temperature, non-negative pressure, and positive soak duration are required for COMPOSITE_CURE.");
                }
            } else if (spt == SpecialProcessType.NDT_ULTRASONIC || spt == SpecialProcessType.NDT_XRAY
                    || spt == SpecialProcessType.NDT_MPI || spt == SpecialProcessType.NDT_DYE_PENETRANT) {
                if (dto.getNdtMethod() == null || dto.getNdtMethod().isBlank()) {
                    throw new IllegalArgumentException("NDT method / standard is required for NDT operations.");
                }
            }
            if (Boolean.TRUE.equals(stage.getWitnessCouponRequired())
                    && dto.getWitnessCouponResult() != WitnessCouponResult.PASS
                    && dto.getWitnessCouponResult() != WitnessCouponResult.FAIL) {
                throw new IllegalArgumentException(
                        "Witness Coupon Result must be PASS or FAIL for this special process.");
            }
            if ((dto.getWitnessCouponResult() == WitnessCouponResult.PASS
                    || dto.getWitnessCouponResult() == WitnessCouponResult.FAIL)
                    && (dto.getWitnessCouponRef() == null || dto.getWitnessCouponRef().isBlank())) {
                throw new IllegalArgumentException(
                        "Enter the Witness Coupon reference / sample ID when recording a PASS or FAIL result.");
            }
            stage.setRunBatchRef(dto.getRunBatchRef().trim());
            stage.setTemperatureC(dto.getTemperatureC());
            stage.setPressureBar(dto.getPressureBar());
            stage.setSoakDurationMinutes(dto.getSoakDurationMinutes());
            stage.setNdtMethod(dto.getNdtMethod() != null && !dto.getNdtMethod().isBlank()
                    ? dto.getNdtMethod().trim() : null);
            stage.setWitnessCouponRef(dto.getWitnessCouponRef() != null && !dto.getWitnessCouponRef().isBlank()
                    ? dto.getWitnessCouponRef().trim() : null);
            stage.setWitnessCouponResult(dto.getWitnessCouponResult());
            couponFailed = dto.getWitnessCouponResult() == WitnessCouponResult.FAIL;
        }

        int quantityProduced = couponFailed ? 0 : rawQtyProduced;
        stage.setQuantityOut(quantityProduced);
        stage.setStatus(couponFailed ? StageStatus.FAILED : StageStatus.COMPLETED);
        stage.setCompletedAt(LocalDateTime.now());
        stage.setRemarks(dto.getRemarks());
        if (dto.getOperatorName() != null && !dto.getOperatorName().isBlank()) {
            stage.setOperatorName(dto.getOperatorName());
        }
        String starterUsername = stage.getOperatorUsername();
        if (!couponFailed && quantityProduced > 0) {
            applyRiiSecondStamp(stage, orderId, stageId, dto.getRiiSignOffToken(), dto.getRiiRemarks(), starterUsername);
        }
        // The person completing the stage is the one signing off its result.
        stage.setOperatorUsername(currentUsername());
        String completionToolTag = verifiedCalibratedToolTag(dto.getCalibratedToolTag());
        if (completionToolTag != null) {
            stage.setCalibratedToolTag(completionToolTag);
        }

        List<String> criticalOot = recordStageMeasurements(stage, dto.getMeasurements(),
                stage.getCalibratedToolTag(), !couponFailed && quantityProduced > 0);
        // A production step can't reject parts itself (the next QA_INSPECTION stage does), but an
        // out-of-tolerance critical characteristic must be documented, not passed silently.
        if (!couponFailed && !criticalOot.isEmpty() && (dto.getRemarks() == null || dto.getRemarks().isBlank())) {
            throw new IllegalArgumentException("Critical characteristic out of tolerance: "
                    + String.join("; ", criticalOot)
                    + ". Enter a remark describing the deviation; the parts must be dispositioned at QA inspection.");
        }

        recordStageCosts(order, stage, Math.max(1, stage.getQuantityIn() != null ? stage.getQuantityIn() : quantityProduced));
        ProductionStageLog saved = stageLogRepository.save(stage);
        releaseResourcesAfterCommit(saved);

        if (couponFailed) {
            int qtyForRedo = saved.getQuantityIn() != null ? saved.getQuantityIn() : 0;
            ProductionStageLog reworkAttempt = cloneStageWithSpecs(order, material, saved,
                    saved.getSequenceNumber(), saved.getAttemptNumber() + 1, qtyForRedo);
            String desc = (dto.getRemarks() != null && !dto.getRemarks().isBlank())
                    ? dto.getRemarks()
                    : "Witness coupon FAILED for run " + saved.getRunBatchRef()
                            + " (coupon " + saved.getWitnessCouponRef() + ")";
            shopFloorNcrRepository.save(ShopFloorNcr.builder()
                    .productionOrderId(orderId)
                    .productionMaterial(material)
                    .stageLog(saved)
                    .rejectedQuantity(qtyForRedo)
                    .disposition(ShopFloorDisposition.REWORK)
                    .reasonCode("WITNESS_COUPON_FAIL")
                    .description(desc)
                    .reportedBy(currentUsername())
                    .reworkStageLogId(reworkAttempt.getId())
                    .build());
            log.warn("[NADCAP] Special process witness coupon FAILED — order={} stage={} run={} reworkAttemptId={}",
                    order.getPoNumber(), saved.getStageName(), saved.getRunBatchRef(), reworkAttempt.getId());
            return mapper.toStageLogDTO(saved);
        }

        autoResolveReworkNcr(saved.getId());
        log.info("[STAGE] {} completed — order={} material={} stage={} qtyProduced={}",
                isSpecial ? "Special Process" : "Production", orderId, materialId, saved.getStageName(), quantityProduced);
        return mapper.toStageLogDTO(saved);
    }

    // A REWORK NCR names the redo stage that would clear it (reworkStageLogId) — once
    // that redo stage actually finishes successfully, the reject it was raised for has
    // genuinely been dealt with, so auto-close it rather than make someone click Resolve
    // for a real, already-completed signal. SCRAP/FINISHED_GOODS_REJECT have no such
    // signal and stay OPEN until a manual Resolve.
    private void autoResolveReworkNcr(Long completedStageId) {
        shopFloorNcrRepository.findByReworkStageLogId(completedStageId).ifPresent(ncr -> {
            if (ncr.getStatus() == NcrStatus.OPEN) {
                ncr.setStatus(NcrStatus.RESOLVED);
                ncr.setResolvedBy("SYSTEM (rework completed)");
                ncr.setResolvedAt(LocalDateTime.now());
                shopFloorNcrRepository.save(ncr);
                log.info("[NCR] Auto-resolved on rework completion — ncrId={} reworkStageLogId={}",
                        ncr.getId(), completedStageId);
            }
        });
    }

    private void releaseResourcesAfterCommit(ProductionStageLog stage) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    releaseResources(stage);
                }
            });
        } else {
            releaseResources(stage);
        }
    }

    // Frees the machine/employee this stage was holding — called on every exit path
    // (success and failure alike), so a rejected inspection still releases resources
    // for the next job. Best-effort: see ProductionResourceClient.releaseMachine/Employee.
    private void releaseResources(ProductionStageLog stage) {
        if (stage.getMachineId() != null) {
            productionResourceClient.releaseMachine(stage.getMachineId());
        }
        if (stage.getEmployeeId() != null) {
            productionResourceClient.releaseEmployee(stage.getEmployeeId());
        }
        if (stage.getToolingId() != null) {
            int shots = (stage.getQuantityOut() != null && stage.getQuantityOut() > 0)
                    ? stage.getQuantityOut()
                    : (stage.getQuantityIn() != null && stage.getQuantityIn() > 0 ? stage.getQuantityIn() : 1);
            productionResourceClient.releaseTooling(stage.getToolingId(), shots);
        }
    }

    /** Captures actual stage elapsed minutes, labour, overhead & tooling amortisation cost at sign-off. */
    private void recordStageCosts(ProductionOrder order, ProductionStageLog stage, int processedUnits) {
        int actualMins;
        if (stage.getStartedAt() != null && stage.getCompletedAt() != null) {
            long diff = ChronoUnit.MINUTES.between(stage.getStartedAt(), stage.getCompletedAt());
            actualMins = (int) Math.max(1, diff);
        } else {
            actualMins = stage.getDurationMinutes() != null && stage.getDurationMinutes() > 0
                    ? stage.getDurationMinutes() : 30;
        }
        stage.setActualMinutes(actualMins);

        BigDecimal hours = BigDecimal.valueOf(actualMins)
                .divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
        BigDecimal labourRate = order.getStandardLabourRate() != null
                ? order.getStandardLabourRate() : new BigDecimal("45.00");
        BigDecimal overheadRate = order.getStandardOverheadRate() != null
                ? order.getStandardOverheadRate() : new BigDecimal("60.00");

        stage.setLabourCost(hours.multiply(labourRate).setScale(2, RoundingMode.HALF_UP));
        stage.setOverheadCost(hours.multiply(overheadRate).setScale(2, RoundingMode.HALF_UP));

        BigDecimal toolingCost = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (stage.getToolingId() != null) {
            try {
                ToolingInfo tool = productionResourceClient.getTooling(stage.getToolingId());
                if (tool != null && tool.getAmortizationPerUnit() != null) {
                    toolingCost = tool.getAmortizationPerUnit()
                            .multiply(BigDecimal.valueOf(Math.max(1, processedUnits)))
                            .setScale(2, RoundingMode.HALF_UP);
                }
            } catch (Exception ex) {
                log.warn("[COSTING] Could not resolve tooling amortisation for toolId={}: {}",
                        stage.getToolingId(), ex.getMessage());
            }
        }
        stage.setToolingAmortizationCost(toolingCost);
    }

    // The quality gate — splits quantityIn into good/rework/scrap, raises a
    // ShopFloorNcr for any non-zero rejected bucket, and (only once a BOM line's LAST
    // sequence step completes with output > 0) flips readyForAssembly and re-checks
    // the order-level final-assembly gate. Role-gated to QA_INSPECTOR/MANAGER/ADMIN.
    @Override
    @Transactional
    public StageLogResponseDTO completeInspectionStage(Long orderId, Long materialId, Long stageId, CompleteStageRequestDTO dto) {
        requireAnyRole("QA_INSPECTOR", "MANAGER", "ADMIN");

        ProductionOrder order = findOrThrow(orderId);
        ProductionMaterial material = findMaterialOrThrow(materialId);
        ProductionStageLog stage = findStageForUpdateOrThrow(stageId);

        if (stage.getOperationType() != null && stage.getOperationType() != OperationType.QA_INSPECTION) {
            throw new IllegalArgumentException("Stage " + stageId + " is a " + stage.getOperationType()
                    + " stage — use complete-production instead.");
        }
        if (stage.getStatus() != StageStatus.IN_PROGRESS) {
            throw new IllegalStateException("Stage must be IN_PROGRESS to complete (current: " + stage.getStatus() + ")");
        }

        int quantityIn = stage.getQuantityIn() != null ? stage.getQuantityIn() : 0;
        int good = dto.getQuantityGood() != null ? dto.getQuantityGood() : 0;
        int rework = dto.getQuantityRework() != null ? dto.getQuantityRework() : 0;
        int scrap = dto.getQuantityScrap() != null ? dto.getQuantityScrap() : 0;
        if (good + rework + scrap != quantityIn) {
            throw new IllegalArgumentException("quantityGood + quantityRework + quantityScrap ("
                    + (good + rework + scrap) + ") must equal this stage's quantityIn (" + quantityIn + ")");
        }

        stage.setQuantityOut(good);
        stage.setScrapCount(scrap);
        stage.setStatus(good > 0 ? StageStatus.COMPLETED : StageStatus.FAILED);
        stage.setCompletedAt(LocalDateTime.now());
        stage.setRemarks(dto.getRemarks());
        if (dto.getInspectedBy() != null && !dto.getInspectedBy().isBlank()) {
            stage.setOperatorName(dto.getInspectedBy());
        }
        String starterUsername = stage.getOperatorUsername();
        if (good > 0) {
            applyRiiSecondStamp(stage, orderId, stageId, dto.getRiiSignOffToken(), dto.getRiiRemarks(), starterUsername);
        }
        stage.setOperatorUsername(currentUsername()); // the inspector's own login
        String inspectionToolTag = verifiedCalibratedToolTag(dto.getCalibratedToolTag());
        if (inspectionToolTag != null) {
            stage.setCalibratedToolTag(inspectionToolTag);
        }
        // AS9100 §7.1.5: accepting product at an inspection stage needs a traceable,
        // in-calibration gauge (given at stage start or now). Without it the result is
        // not traceable and the lot escapes out-of-tolerance recall.
        if (good > 0 && (stage.getCalibratedToolTag() == null || stage.getCalibratedToolTag().isBlank())) {
            throw new IllegalArgumentException("A calibrated gauge asset tag is required to accept parts at a "
                    + "QA_INSPECTION stage. Enter the asset tag of the instrument used.");
        }
        List<String> criticalOot = recordStageMeasurements(stage, dto.getMeasurements(),
                stage.getCalibratedToolTag(), good > 0);
        // A critical characteristic out of tolerance means the lot cannot be accepted in full.
        if (!criticalOot.isEmpty() && rework + scrap == 0) {
            throw new IllegalArgumentException("Critical characteristic out of tolerance: "
                    + String.join("; ", criticalOot)
                    + ". Parts cannot all be accepted as good: record the non-conforming quantity as rework or scrap.");
        }
        recordStageCosts(order, stage, Math.max(1, quantityIn));
        ProductionStageLog savedStage = stageLogRepository.save(stage);
        releaseResourcesAfterCommit(savedStage); // release on both COMPLETED and FAILED — not just success
        if (savedStage.getStatus() == StageStatus.COMPLETED) {
            autoResolveReworkNcr(savedStage.getId());
        }

        if (scrap > 0) {
            shopFloorNcrRepository.save(ShopFloorNcr.builder()
                    .productionOrderId(orderId)
                    .productionMaterial(material)
                    .stageLog(savedStage)
                    .rejectedQuantity(scrap)
                    .disposition(ShopFloorDisposition.SCRAP)
                    .description(dto.getRemarks())
                    .reportedBy(dto.getInspectedBy())
                    .build());
            int alreadyWasted = material.getQuantityWasted() != null ? material.getQuantityWasted() : 0;
            material.setQuantityWasted(alreadyWasted + scrap);
            materialRepository.save(material);
            log.info("[NCR] Shop-floor SCRAP raised — order={} material={} stage={} qty={}",
                    order.getPoNumber(), materialId, savedStage.getStageName(), scrap);
        }

        if (rework > 0) {
            // QA can't itself "redo" a production operation — send the rework qty back
            // to the PRECEDING production stage for the operator to redo, and queue a
            // new attempt of THIS inspection stage to pick up that redo's output once
            // it completes (startStage already always reads "the latest attempt of
            // sequenceNumber - 1", so no other change is needed for that hand-off).
            Integer priorSequence = savedStage.getSequenceNumber() != null ? savedStage.getSequenceNumber() - 1 : null;
            ProductionStageLog priorLatestAttempt = priorSequence != null
                    ? stageLogRepository.findFirstByProductionMaterial_IdAndSequenceNumberOrderByAttemptNumberDesc(
                            materialId, priorSequence).orElse(null)
                    : null;

            ProductionStageLog reworkAttempt;
            if (priorLatestAttempt != null) {
                reworkAttempt = cloneStageWithSpecs(order, material, priorLatestAttempt,
                        priorLatestAttempt.getSequenceNumber(), priorLatestAttempt.getAttemptNumber() + 1, rework);

                // Queue the next attempt of THIS inspection stage — PENDING until the
                // redo above completes and starts it (quantityIn filled in then).
                cloneStageWithSpecs(order, material, savedStage,
                        savedStage.getSequenceNumber(), savedStage.getAttemptNumber() + 1, null);
            } else {
                // No preceding production stage (this QA_INSPECTION is sequence 1) —
                // fall back to retrying the inspection stage itself from scratch.
                reworkAttempt = cloneStageWithSpecs(order, material, savedStage,
                        savedStage.getSequenceNumber(), savedStage.getAttemptNumber() + 1, rework);
            }

            shopFloorNcrRepository.save(ShopFloorNcr.builder()
                    .productionOrderId(orderId)
                    .productionMaterial(material)
                    .stageLog(savedStage)
                    .rejectedQuantity(rework)
                    .disposition(ShopFloorDisposition.REWORK)
                    .description(dto.getRemarks())
                    .reportedBy(dto.getInspectedBy())
                    .reworkStageLogId(reworkAttempt.getId())
                    .build());
            log.info("[NCR] Shop-floor REWORK raised — order={} material={} stage={} qty={} reworkAttemptId={}",
                    order.getPoNumber(), materialId, savedStage.getStageName(), rework, reworkAttempt.getId());
        }

        boolean isLastSequenceForMaterial = savedStage.getSequenceNumber() != null
                && savedStage.getSequenceNumber().equals(
                        stageLogRepository.findByProductionMaterial_IdOrderBySequenceNumberAscAttemptNumberAsc(materialId)
                                .stream().mapToInt(ProductionStageLog::getSequenceNumber).max().orElse(Integer.MIN_VALUE));

        if (isLastSequenceForMaterial && good > 0) {
            material.setReadyForAssembly(true);
            materialRepository.save(material);
            checkFinalAssemblyGate(orderId);
        }

        return mapper.toStageLogDTO(savedStage);
    }

    // Throws AccessDeniedException (→ 403 via Spring Security's default handling,
    // since it propagates out of MVC's exception resolution to ExceptionTranslationFilter)
    // unless the caller's JWT authorities include one of the given roles.
    private void requireAnyRole(String... allowedRoles) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        java.util.Set<String> allowed = java.util.Set.of(allowedRoles);
        boolean hasRole = auth != null && auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replace("ROLE_", ""))
                .anyMatch(allowed::contains);
        if (!hasRole) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Requires one of roles: " + String.join(", ", allowedRoles));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<StageLogResponseDTO> getStagesForMaterial(Long orderId, Long materialId) {
        return stageLogRepository.findByProductionMaterial_IdOrderBySequenceNumberAscAttemptNumberAsc(materialId)
                .stream().map(mapper::toStageLogDTO).toList();
    }

    // ── FINAL ASSEMBLY ────────────────────────────────────────────────────────

    // Runs after every stage completion — flips the order to READY_FOR_ASSEMBLY the
    // moment every BOM line has finished its own routing (in parallel), never
    // auto-advancing past that: starting/completing the assembly itself is a human action.
    private void checkFinalAssemblyGate(Long orderId) {
        ProductionOrder order = findOrThrow(orderId);
        if (order.getStatus() != ProductionOrderStatus.IN_PRODUCTION || order.getMaterials().isEmpty()) {
            return;
        }
        boolean allReady = order.getMaterials().stream()
                .allMatch(m -> Boolean.TRUE.equals(m.getReadyForAssembly()));
        if (allReady) {
            order.setStatus(ProductionOrderStatus.READY_FOR_ASSEMBLY);
            orderRepository.save(order);
            log.info("[ASSEMBLY-GATE] Order {} is READY_FOR_ASSEMBLY — all {} BOM lines ready",
                    order.getPoNumber(), order.getMaterials().size());
        }
    }

    @Override
    @Transactional
    public ProductionOrderResponseDTO startAssembly(Long orderId) {
        ProductionOrder order = findOrThrow(orderId);
        assertStatus(order, ProductionOrderStatus.READY_FOR_ASSEMBLY, "start final assembly");
        order.setStatus(ProductionOrderStatus.IN_ASSEMBLY);
        orderRepository.save(order);

        stageLogRepository.save(ProductionStageLog.builder()
                .productionOrder(order)
                .productionMaterial(null) // order-level stage — the only kind that's ever null
                .stageName("Final Assembly")
                .operatorUsername(currentUsername())
                .status(StageStatus.IN_PROGRESS)
                .startedAt(LocalDateTime.now())
                .build());

        log.info("ERP: Order IN_ASSEMBLY — poNumber={}", order.getPoNumber());
        return mapper.toDTO(orderRepository.findById(orderId).orElse(order));
    }

    // ── SHOP-FLOOR NCRs ───────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ShopFloorNcrResponseDTO> getNcrsForOrder(Long orderId) {
        return shopFloorNcrRepository.findByProductionOrderId(orderId).stream().map(ncrMapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShopFloorNcrResponseDTO> getNcrsForMaterial(Long materialId) {
        return shopFloorNcrRepository.findByProductionMaterial_Id(materialId).stream().map(ncrMapper::toDTO).toList();
    }

    @Override
    @Transactional
    public ShopFloorNcrResponseDTO resolveNcr(Long ncrId, String resolvedBy, String resolutionRemarks) {
        ShopFloorNcr ncr = shopFloorNcrRepository.findById(ncrId)
                .orElseThrow(() -> new ResourceNotFoundException("NCR not found: " + ncrId));
        if (ncr.getStatus() == NcrStatus.RESOLVED) {
            throw new IllegalStateException("NCR " + ncrId + " is already resolved");
        }
        ncr.setStatus(NcrStatus.RESOLVED);
        ncr.setResolvedBy(resolvedBy);
        ncr.setResolvedAt(LocalDateTime.now());
        ncr.setResolutionRemarks(resolutionRemarks);
        ShopFloorNcr saved = shopFloorNcrRepository.save(ncr);
        log.info("[NCR] Resolved manually — ncrId={} resolvedBy={}", ncrId, resolvedBy);
        return ncrMapper.toDTO(saved);
    }

    // ── SERIALIZED UNITS (serial genealogy) ──────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<SerializedUnitResponseDTO> getSerializedUnits(Long orderId) {
        findOrThrow(orderId);
        return serializedUnitRepository.findByProductionOrderIdOrderBySerialNumberAsc(orderId)
                .stream().map(mapper::toSerializedUnitDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SerializedUnitResponseDTO getSerializedUnit(String serialNumber) {
        return serializedUnitRepository.findBySerialNumber(serialNumber)
                .map(mapper::toSerializedUnitDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Serial number not found: " + serialNumber));
    }

    @Override
    @Transactional(readOnly = true)
    public AsBuiltGenealogyDTO getAsBuiltGenealogy(Long orderId) {
        ProductionOrder order = findOrThrow(orderId);
        return buildGenealogy(order, serializedUnitRepository.findByProductionOrderIdOrderBySerialNumberAsc(orderId));
    }

    @Override
    @Transactional(readOnly = true)
    public AsBuiltGenealogyDTO getGenealogyBySerial(String serialNumber) {
        SerializedUnit unit = serializedUnitRepository.findBySerialNumber(serialNumber.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Serial number not found: " + serialNumber));
        return buildGenealogy(unit.getProductionOrder(), List.of(unit), unit.getSerialNumber());
    }

    @Override
    @Transactional
    public AsBuiltGenealogyDTO linkChildSerials(Long orderId, String parentSerialNumber, SerialGenealogyLinkRequestDTO dto) {
        ProductionOrder order = findOrThrow(orderId);
        String targetParent = parentSerialNumber.trim();
        SerializedUnit unit = serializedUnitRepository.findBySerialNumber(targetParent)
                .orElseThrow(() -> new ResourceNotFoundException("Serial number not found: " + targetParent));
        if (unit.getProductionOrder() == null || !unit.getProductionOrder().getId().equals(orderId)) {
            throw new IllegalArgumentException("Serial " + targetParent + " does not belong to order " + order.getPoNumber());
        }

        Map<Long, ProductionMaterial> materialsById = order.getMaterials().stream()
                .collect(Collectors.toMap(ProductionMaterial::getId, m -> m, (a, b) -> a));

        genealogyLinkRepository.deleteByProductionOrderIdAndParentSerialNumberIgnoreCase(orderId, targetParent);
        List<SerialGenealogyLink> toSave = new ArrayList<>();
        String actor = currentUsername();
        LocalDateTime now = LocalDateTime.now();

        if (dto != null && dto.getChildren() != null) {
            for (SerialGenealogyLinkRequestDTO.ChildAllocation c : dto.getChildren()) {
                ProductionMaterial mat = c.getMaterialId() != null ? materialsById.get(c.getMaterialId()) : null;
                String childSn = c.getChildSerialNumber() != null && !c.getChildSerialNumber().isBlank()
                        ? c.getChildSerialNumber().trim() : null;
                String childBatch = c.getChildBatchNumber() != null && !c.getChildBatchNumber().isBlank()
                        ? c.getChildBatchNumber().trim() : (mat != null ? mat.getBatchNumber() : null);
                String heatLot = c.getHeatLotNumber() != null && !c.getHeatLotNumber().isBlank()
                        ? c.getHeatLotNumber().trim() : (mat != null ? mat.getHeatLotNumber() : null);

                toSave.add(SerialGenealogyLink.builder()
                        .productionOrder(order)
                        .parentSerialNumber(unit.getSerialNumber())
                        .parentPartId(order.getOutputPartId())
                        .parentPartNumber(order.getOutputPartNumber())
                        .childMaterialId(mat != null ? mat.getId() : c.getMaterialId())
                        .childPartId(mat != null ? mat.getPartId() : null)
                        .childPartNumber(mat != null ? mat.getPartNumber() : null)
                        .childPartName(mat != null ? mat.getPartName() : null)
                        .childSerialNumber(childSn)
                        .childBatchNumber(childBatch)
                        .heatLotNumber(heatLot)
                        .materialIssueNumber(mat != null ? mat.getMaterialIssueNumber() : null)
                        .quantityUsed(c.getQuantityUsed() != null && c.getQuantityUsed() > 0 ? c.getQuantityUsed() : 1)
                        .linkedBy(actor)
                        .linkedAt(now)
                        .build());
            }
        }
        if (!toSave.isEmpty()) {
            genealogyLinkRepository.saveAll(toSave);
        }
        return getAsBuiltGenealogy(orderId);
    }

    @Override
    @Transactional(readOnly = true)
    public GenealogyNodeDTO getGenealogyTree(String serialNumber) {
        return buildGenealogyNode(serialNumber.trim(), new java.util.HashSet<>());
    }

    private GenealogyNodeDTO buildGenealogyNode(String serialNumber, java.util.Set<String> visited) {
        if (!visited.add(serialNumber.toUpperCase())) {
            throw new IllegalStateException("Circular serial genealogy detected at " + serialNumber);
        }
        SerializedUnit unit = serializedUnitRepository.findBySerialNumber(serialNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Serial number not found: " + serialNumber));
        ProductionOrder order = unit.getProductionOrder();
        List<SerialGenealogyLink> links = genealogyLinkRepository
                .findByParentSerialNumberIgnoreCaseOrderByIdAsc(unit.getSerialNumber());

        List<GenealogyNodeDTO> children = new ArrayList<>();
        for (SerialGenealogyLink link : links) {
            if (link.getChildSerialNumber() != null && !link.getChildSerialNumber().isBlank()
                    && serializedUnitRepository.findBySerialNumber(link.getChildSerialNumber()).isPresent()) {
                GenealogyNodeDTO subTree = buildGenealogyNode(link.getChildSerialNumber(), new java.util.HashSet<>(visited));
                subTree.setQuantityUsed(link.getQuantityUsed());
                if (subTree.getHeatLotNumber() == null) subTree.setHeatLotNumber(link.getHeatLotNumber());
                if (subTree.getBatchNumber() == null) subTree.setBatchNumber(link.getChildBatchNumber());
                if (subTree.getMaterialIssueNumber() == null) subTree.setMaterialIssueNumber(link.getMaterialIssueNumber());
                children.add(subTree);
            } else {
                children.add(GenealogyNodeDTO.builder()
                        .serialNumber(link.getChildSerialNumber())
                        .partId(link.getChildPartId())
                        .partNumber(link.getChildPartNumber())
                        .partName(link.getChildPartName())
                        .batchNumber(link.getChildBatchNumber())
                        .heatLotNumber(link.getHeatLotNumber())
                        .materialIssueNumber(link.getMaterialIssueNumber())
                        .quantityUsed(link.getQuantityUsed())
                        .nodeType(link.getChildSerialNumber() != null ? "SERIAL_COMPONENT" : "RAW_MATERIAL_LOT")
                        .build());
            }
        }

        return GenealogyNodeDTO.builder()
                .serialNumber(unit.getSerialNumber())
                .partId(unit.getPartId())
                .partNumber(unit.getPartNumber())
                .partName(order.getProductName())
                .batchNumber(unit.getOutputBatchNumber())
                .sourcePoNumber(order.getPoNumber())
                .builtBy(unit.getBuiltBy())
                .builtAt(unit.getBuiltAt())
                .nodeType("ASSEMBLY")
                .operations(buildOperationTraceItems(order))
                .children(children)
                .build();
    }

    private AsBuiltGenealogyDTO buildGenealogy(ProductionOrder order, List<SerializedUnit> units) {
        return buildGenealogy(order, units, null);
    }

    private AsBuiltGenealogyDTO buildGenealogy(ProductionOrder order, List<SerializedUnit> units, String filterParentSerial) {
        List<SerialGenealogyLink> rawLinks = (filterParentSerial != null && !filterParentSerial.isBlank())
                ? genealogyLinkRepository.findByParentSerialNumberIgnoreCaseOrderByIdAsc(filterParentSerial)
                : genealogyLinkRepository.findByProductionOrderIdOrderByIdAsc(order.getId());

        return AsBuiltGenealogyDTO.builder()
                .productionOrderId(order.getId())
                .poNumber(order.getPoNumber())
                .woNumber(order.getWoNumber())
                .productName(order.getProductName())
                .productCode(order.getProductCode())
                .outputPartId(order.getOutputPartId())
                .outputPartNumber(order.getOutputPartNumber())
                .outputBatchNumber(order.getBatchNumber())
                .plannedQuantity(order.getPlannedQuantity())
                .producedQuantity(order.getProducedQuantity())
                .rejectedQuantity(order.getRejectedQuantity())
                .qualityStandard(order.getQualityStandard())
                .qualityPassed(order.getQualityPassed())
                .status(order.getStatus() != null ? order.getStatus().name() : null)
                .startedAt(order.getActualStartDate())
                .completedAt(order.getActualEndDate())
                .serializedUnits(units.stream().map(u -> AsBuiltGenealogyDTO.SerializedUnitItem.builder()
                        .id(u.getId())
                        .serialNumber(u.getSerialNumber())
                        .status(u.getStatus() != null ? u.getStatus().name() : null)
                        .builtBy(u.getBuiltBy())
                        .builtAt(u.getBuiltAt())
                        .build()).toList())
                .consumedMaterials(order.getMaterials().stream().map(m -> AsBuiltGenealogyDTO.ConsumedMaterialItem.builder()
                        .materialId(m.getId())
                        .partId(m.getPartId())
                        .partName(m.getPartName())
                        .partNumber(m.getPartNumber())
                        .batchNumber(m.getBatchNumber())
                        .materialIssueNumber(m.getMaterialIssueNumber())
                        .serialNumbers(m.getSerialNumbers())
                        .heatLotNumber(m.getHeatLotNumber())
                        .quantityRequired(m.getQuantityRequired())
                        .quantityConsumed(m.getQuantityConsumed())
                        .quantityWasted(m.getQuantityWasted())
                        .build()).toList())
                .genealogyLinks(rawLinks.stream().map(l -> AsBuiltGenealogyDTO.GenealogyLinkItem.builder()
                        .id(l.getId())
                        .parentSerialNumber(l.getParentSerialNumber())
                        .childMaterialId(l.getChildMaterialId())
                        .childPartId(l.getChildPartId())
                        .childPartNumber(l.getChildPartNumber())
                        .childPartName(l.getChildPartName())
                        .childSerialNumber(l.getChildSerialNumber())
                        .childBatchNumber(l.getChildBatchNumber())
                        .heatLotNumber(l.getHeatLotNumber())
                        .materialIssueNumber(l.getMaterialIssueNumber())
                        .quantityUsed(l.getQuantityUsed())
                        .linkedBy(l.getLinkedBy())
                        .linkedAt(l.getLinkedAt())
                        .build()).toList())
                .operations(buildOperationTraceItems(order))
                .build();
    }

    private List<AsBuiltGenealogyDTO.OperationTraceItem> buildOperationTraceItems(ProductionOrder order) {
        // Operations in traveler order: per BOM line by sequence/attempt, order-level
        // (Final Assembly) last — same ordering the routing UI uses.
        List<ProductionStageLog> stages = order.getStageLogs().stream()
                .sorted(Comparator
                        .comparing((ProductionStageLog s) -> s.getProductionMaterial() == null)
                        .thenComparing(s -> s.getProductionMaterial() != null ? s.getProductionMaterial().getId() : 0L)
                        .thenComparing(s -> s.getSequenceNumber() != null ? s.getSequenceNumber() : Integer.MAX_VALUE)
                        .thenComparing(s -> s.getAttemptNumber() != null ? s.getAttemptNumber() : 1)
                        .thenComparing(ProductionStageLog::getId))
                .toList();

        return stages.stream().map(s -> AsBuiltGenealogyDTO.OperationTraceItem.builder()
                .stageId(s.getId())
                .materialId(s.getProductionMaterial() != null ? s.getProductionMaterial().getId() : null)
                .materialPartNumber(s.getProductionMaterial() != null ? s.getProductionMaterial().getPartNumber() : null)
                .sequenceNumber(s.getSequenceNumber())
                .attemptNumber(s.getAttemptNumber())
                .stageName(s.getStageName())
                .operationType(s.getOperationType() != null ? s.getOperationType().name() : null)
                .status(s.getStatus() != null ? s.getStatus().name() : null)
                .quantityIn(s.getQuantityIn())
                .quantityOut(s.getQuantityOut())
                .scrapCount(s.getScrapCount())
                .machineId(s.getMachineId())
                .employeeId(s.getEmployeeId())
                .toolingId(s.getToolingId())
                .calibratedToolTag(s.getCalibratedToolTag())
                .operatorName(s.getOperatorName())
                .operatorUsername(s.getOperatorUsername())
                .startedAt(s.getStartedAt())
                .completedAt(s.getCompletedAt())
                .remarks(s.getRemarks())
                .drawingNumber(s.getDrawingNumber())
                .cncProgramRef(s.getCncProgramRef())
                .cncProgramRevision(s.getCncProgramRevision())
                .specialProcessType(s.getSpecialProcessType() != null ? s.getSpecialProcessType().name() : null)
                .acceptanceSpec(s.getAcceptanceSpec())
                .runBatchRef(s.getRunBatchRef())
                .temperatureC(s.getTemperatureC())
                .pressureBar(s.getPressureBar())
                .soakDurationMinutes(s.getSoakDurationMinutes())
                .ndtMethod(s.getNdtMethod())
                .witnessCouponRef(s.getWitnessCouponRef())
                .witnessCouponResult(s.getWitnessCouponResult() != null ? s.getWitnessCouponResult().name() : null)
                .nadcapCertSnapshot(s.getNadcapCertSnapshot())
                .riiRequired(s.getRiiRequired())
                .riiInspectorUsername(s.getRiiInspectorUsername())
                .riiInspectorFullName(s.getRiiInspectorFullName())
                .riiInspectorBadge(s.getRiiInspectorBadge())
                .riiStampedAt(s.getRiiStampedAt())
                .riiRemarks(s.getRiiRemarks())
                .measurements(mapper.mapMeasurements(s.getMeasurements()))
                .build()).toList();
    }

    // One SerializedUnit per finished unit, created when an order completes with QA
    // passed — the same quantity inventory-service credits to finished-goods stock.
    // Each unit points back to its ProductionOrder, from which the genealogy
    // (materials + batches + issue numbers, stage logs + operators + calibrated tools)
    // is reachable. Idempotent: an order that already has units is never re-serialized.
    private List<String> serializeUnits(ProductionOrder order) {
        if (!Boolean.TRUE.equals(order.getQualityPassed())) {
            return List.of(); // failed QA — nothing goes to stock, so nothing gets a serial
        }
        int qty = order.getProducedQuantity() != null ? order.getProducedQuantity() : 0;
        if (qty <= 0) {
            return List.of();
        }
        List<SerializedUnit> existing = serializedUnitRepository.findByProductionOrderIdOrderBySerialNumberAsc(order.getId());
        if (!existing.isEmpty()) {
            log.warn("[SERIAL] Order {} already has serialized units — skipping", order.getPoNumber());
            return existing.stream().map(SerializedUnit::getSerialNumber).toList();
        }

        String builtBy = currentUsername();
        LocalDateTime builtAt = order.getActualEndDate() != null ? order.getActualEndDate() : LocalDateTime.now();
        List<SerializedUnit> units = new ArrayList<>(qty);
        for (int i = 0; i < qty; i++) {
            units.add(SerializedUnit.builder()
                    .serialNumber(documentSequenceService.generate("SN"))
                    .productionOrder(order)
                    .partId(order.getOutputPartId())
                    .partNumber(order.getOutputPartNumber())
                    .outputBatchNumber(order.getBatchNumber())
                    .status(SerializedUnit.UnitStatus.BUILT)
                    .builtBy(builtBy)
                    .builtAt(builtAt)
                    .build());
        }
        serializedUnitRepository.saveAll(units);
        autoLinkGenealogyOnSerialize(order, units, builtBy, builtAt);
        log.info("[SERIAL] Order {} — {} unit(s) serialized ({} … {})", order.getPoNumber(), qty,
                units.get(0).getSerialNumber(), units.get(qty - 1).getSerialNumber());
        return units.stream().map(SerializedUnit::getSerialNumber).toList();
    }

    private void autoLinkGenealogyOnSerialize(ProductionOrder order, List<SerializedUnit> units,
                                              String actor, LocalDateTime builtAt) {
        if (units.isEmpty() || order.getMaterials() == null || order.getMaterials().isEmpty()) {
            return;
        }
        if (!genealogyLinkRepository.findByProductionOrderIdOrderByIdAsc(order.getId()).isEmpty()) {
            return;
        }
        List<SerialGenealogyLink> links = new ArrayList<>();
        for (ProductionMaterial m : order.getMaterials()) {
            if (m.getStatus() == MaterialStatus.RETURNED) continue;
            List<String> childSerials = new ArrayList<>();
            if (m.getSerialNumbers() != null && !m.getSerialNumbers().isBlank()) {
                for (String token : m.getSerialNumbers().split(",")) {
                    if (!token.trim().isEmpty()) childSerials.add(token.trim());
                }
            }
            if (!childSerials.isEmpty() && childSerials.size() % units.size() == 0) {
                int perUnit = childSerials.size() / units.size();
                for (int uIdx = 0; uIdx < units.size(); uIdx++) {
                    SerializedUnit parent = units.get(uIdx);
                    for (int k = 0; k < perUnit; k++) {
                        links.add(SerialGenealogyLink.builder()
                                .productionOrder(order)
                                .parentSerialNumber(parent.getSerialNumber())
                                .parentPartId(order.getOutputPartId())
                                .parentPartNumber(order.getOutputPartNumber())
                                .childMaterialId(m.getId())
                                .childPartId(m.getPartId())
                                .childPartNumber(m.getPartNumber())
                                .childPartName(m.getPartName())
                                .childSerialNumber(childSerials.get(uIdx * perUnit + k))
                                .childBatchNumber(m.getBatchNumber())
                                .heatLotNumber(m.getHeatLotNumber())
                                .materialIssueNumber(m.getMaterialIssueNumber())
                                .quantityUsed(1)
                                .linkedBy(actor)
                                .linkedAt(builtAt)
                                .build());
                    }
                }
            } else {
                int qtyPerUnit = m.getQuantityConsumed() != null && m.getQuantityConsumed() > 0
                        ? Math.max(1, m.getQuantityConsumed() / units.size())
                        : Math.max(1, (m.getQuantityRequired() != null ? m.getQuantityRequired() : 1) / units.size());
                for (SerializedUnit parent : units) {
                    links.add(SerialGenealogyLink.builder()
                            .productionOrder(order)
                            .parentSerialNumber(parent.getSerialNumber())
                            .parentPartId(order.getOutputPartId())
                            .parentPartNumber(order.getOutputPartNumber())
                            .childMaterialId(m.getId())
                            .childPartId(m.getPartId())
                            .childPartNumber(m.getPartNumber())
                            .childPartName(m.getPartName())
                            .childBatchNumber(m.getBatchNumber())
                            .heatLotNumber(m.getHeatLotNumber())
                            .materialIssueNumber(m.getMaterialIssueNumber())
                            .quantityUsed(qtyPerUnit)
                            .linkedBy(actor)
                            .linkedAt(builtAt)
                            .build());
                }
            }
        }
        if (!links.isEmpty()) {
            genealogyLinkRepository.saveAll(links);
        }
    }

    private static String mergeCommaTokens(String existing, String incoming, int maxLen) {
        if (incoming == null || incoming.isBlank()) return existing;
        String result = existing != null && !existing.isBlank() ? existing.trim() : "";
        for (String raw : incoming.split(",")) {
            String token = raw.trim();
            if (token.isEmpty()) continue;
            if (result.isEmpty()) {
                result = token;
                continue;
            }
            boolean exists = false;
            for (String p : result.split(",")) {
                if (p.trim().equals(token)) {
                    exists = true;
                    break;
                }
            }
            if (exists) continue;
            String combined = result + "," + token;
            if (combined.length() > maxLen) return result;
            result = combined;
        }
        return result;
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    // eDHR sign-off: the authenticated login from the JWT (set as the principal by
    // JwtAuthenticationFilter) — unlike operatorName, it can't be typed in freely.
    // Null when there is no authenticated user (e.g. a Kafka-triggered path).
    private String currentUsername() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null
                || "anonymousUser".equals(auth.getName())) {
            return null;
        }
        return auth.getName();
    }
    // Step 3B: Enforces an independent second stamp when riiRequired=true and parts are
    // moving forward. Checks both the stage starter and the current submitter against
    // the verified RII inspector so nobody can ever RII-stamp their own work.
    private void applyRiiSecondStamp(ProductionStageLog stage, Long orderId, Long stageId,
                                        String token, String riiRemarks, String startedByUsername) {
        if (!Boolean.TRUE.equals(stage.getRiiRequired())) return;
        String currentUser = currentUsername();
        RiiSignOffVerifier.VerifiedRiiInspector verified =
                riiSignOffVerifier.verify(token, currentUser, orderId, stageId);
        if (startedByUsername != null && startedByUsername.equalsIgnoreCase(verified.username())) {
            throw new IllegalStateException(
                    "RII Separation of Duties: @" + startedByUsername
                            + " started this stage and cannot provide its independent RII second stamp.");
        }
        stage.setRiiInspectorUsername(verified.username());
        stage.setRiiInspectorFullName(verified.fullName());
        stage.setRiiInspectorBadge(verified.badgeNumber());
        stage.setRiiStampedAt(LocalDateTime.now());
        stage.setRiiRemarks(riiRemarks != null && !riiRemarks.isBlank() ? riiRemarks.trim() : null);
    }

    private ProductionStageLog cloneStageWithSpecs(ProductionOrder order, ProductionMaterial material,
                                                   ProductionStageLog source, Integer seq, int attempt, Integer qtyIn) {
        ProductionStageLog copy = ProductionStageLog.builder()
                .productionOrder(order)
                .productionMaterial(material)
                .sequenceNumber(seq)
                .attemptNumber(attempt)
                .routingOperationId(source.getRoutingOperationId())
                .operationType(source.getOperationType())
                .stageName(source.getStageName())
                .stageCode(source.getStageCode())
                .status(StageStatus.PENDING)
                .quantityIn(qtyIn)
                .instructionsSnapshot(source.getInstructionsSnapshot())
                .controlledDocumentId(source.getControlledDocumentId())
                .drawingNumber(source.getDrawingNumber())
                .cadFileRef(source.getCadFileRef())
                .cncProgramRef(source.getCncProgramRef())
                .cncProgramRevision(source.getCncProgramRevision())
                .specialProcessType(source.getSpecialProcessType())
                .acceptanceSpec(source.getAcceptanceSpec())
                .witnessCouponRequired(source.getWitnessCouponRequired())
                .riiRequired(source.getRiiRequired())
                .build();
        if (source.getMeasurements() != null) {
            for (ProductionStageMeasurement m : source.getMeasurements()) {
                copy.getMeasurements().add(ProductionStageMeasurement.builder()
                        .stageLog(copy)
                        .parameterId(m.getParameterId())
                        .sequenceNo(m.getSequenceNo())
                        .paramName(m.getParamName())
                        .nominalValue(m.getNominalValue())
                        .tolerancePlus(m.getTolerancePlus())
                        .toleranceMinus(m.getToleranceMinus())
                        .unit(m.getUnit())
                        .critical(m.isCritical())
                        .build());
            }
        }
        return stageLogRepository.save(copy);
    }

    /**
     * Records actual values against the stage's nominal ± tolerance characteristics.
     *
     * @param outputClaimed true when the stage is reporting good output (produced > 0 or
     *                      accepted > 0); critical characteristics must then be measured.
     * @return names of CRITICAL characteristics that are out of tolerance (empty if none).
     */
    private List<String> recordStageMeasurements(ProductionStageLog stage, List<StageMeasurementInputDTO> inputs,
                                                 String defaultToolTag, boolean outputClaimed) {
        if (stage.getMeasurements() == null || stage.getMeasurements().isEmpty()) return List.of();
        Map<Long, StageMeasurementInputDTO> byId = inputs == null ? Map.of() : inputs.stream()
                .filter(i -> i.getMeasurementId() != null && i.getActualValue() != null)
                .collect(Collectors.toMap(StageMeasurementInputDTO::getMeasurementId, i -> i, (a, b) -> b));
        String actor = currentUsername();
        LocalDateTime now = LocalDateTime.now();
        List<String> criticalOutOfTolerance = new ArrayList<>();
        for (ProductionStageMeasurement m : stage.getMeasurements()) {
            StageMeasurementInputDTO in = byId.get(m.getId());
            if (in == null) {
                if (m.isCritical() && outputClaimed) {
                    throw new IllegalArgumentException("Critical characteristic '" + m.getParamName()
                            + "' must be measured before this stage can be completed.");
                }
                continue;
            }
            BigDecimal actual = in.getActualValue();
            BigDecimal min = m.getNominalValue().subtract(m.getToleranceMinus());
            BigDecimal max = m.getNominalValue().add(m.getTolerancePlus());
            boolean pass = actual.compareTo(min) >= 0 && actual.compareTo(max) <= 0;
            // A gauge named on a row must pass the same calibration lockout as the stage tag (AS9100 §7.1.5).
            String rowTag = in.getGaugeAssetTag() != null && !in.getGaugeAssetTag().isBlank()
                    ? verifiedCalibratedToolTag(in.getGaugeAssetTag())
                    : defaultToolTag;
            m.setActualValue(actual);
            m.setInTolerance(pass);
            m.setGaugeAssetTag(rowTag);
            m.setMeasuredBy(actor);
            m.setMeasuredAt(now);
            if (!pass && m.isCritical()) {
                criticalOutOfTolerance.add(m.getParamName() + " = " + actual.stripTrailingZeros().toPlainString()
                        + " (allowed " + min.stripTrailingZeros().toPlainString() + " to "
                        + max.stripTrailingZeros().toPlainString() + ")");
            }
        }
        return criticalOutOfTolerance;
    }

    // A tag goes into the eDHR only once qa-service confirms the gauge is usable right
    // now (known, ACTIVE, calibrated, not overdue) — the same lockout rules qa-service
    // applies to its own inspections and FAI. Blank tag → null, nothing to verify.
    private String verifiedCalibratedToolTag(String rawTag) {
        String tag = trimToNull(rawTag);
        if (tag == null) {
            return null;
        }
        CalibrationUsabilityInfo verdict = qaServiceClient.checkCalibration(tag);
        if (verdict == null) {
            throw new IllegalStateException("Could not verify calibration of tool " + tag + " — empty response from qa-service.");
        }
        if (!verdict.isUsable()) {
            throw new IllegalStateException(verdict.getReason() != null
                    ? verdict.getReason() : "Tool " + tag + " is not usable for measurement.");
        }
        return verdict.getAssetTag() != null ? verdict.getAssetTag() : tag;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private ProductionOrder findOrThrow(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Production order not found with id: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public Integer getPlannedQuantity(String productCode) {
        return orderRepository.findByProductCodeAndStatusIn(productCode,
                        List.of(ProductionOrderStatus.RELEASED, ProductionOrderStatus.IN_PRODUCTION, ProductionOrderStatus.IN_ASSEMBLY))
                .stream()
                .mapToInt(o -> (o.getPlannedQuantity() != null ? o.getPlannedQuantity() : 0)
                        - (o.getProducedQuantity() != null ? o.getProducedQuantity() : 0))
                .sum();
    }

    @Override
    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> getMrpSupply() {
        List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (ProductionOrder o : orderRepository.findAll()) {
            if (o.getStatus() == ProductionOrderStatus.COMPLETED || o.getStatus() == ProductionOrderStatus.CANCELLED) {
                continue;
            }
            int planned = o.getPlannedQuantity() != null ? o.getPlannedQuantity() : 0;
            int produced = o.getProducedQuantity() != null ? o.getProducedQuantity() : 0;
            int openQty = Math.max(0, planned - produced);
            if (openQty <= 0) continue;

            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("poNumber", o.getPoNumber());
            row.put("status", o.getStatus().name());
            row.put("partId", o.getOutputPartId());
            row.put("skuCode", o.getOutputPartNumber() != null ? o.getOutputPartNumber() : o.getProductCode());
            row.put("openQuantity", openQty);
            row.put("expectedDate", o.getPlannedEndDate() != null ? o.getPlannedEndDate().toLocalDate() : null);
            List<java.util.Map<String, Object>> mats = new java.util.ArrayList<>();
            if (o.getMaterials() != null) {
                for (ProductionMaterial m : o.getMaterials()) {
                    int req = m.getQuantityRequired() != null ? m.getQuantityRequired() : 0;
                    int cons = m.getQuantityConsumed() != null ? m.getQuantityConsumed() : 0;
                    int openMat = Math.max(0, req - cons);
                    if (openMat > 0) {
                        java.util.Map<String, Object> mm = new java.util.LinkedHashMap<>();
                        mm.put("partId", m.getPartId());
                        mm.put("skuCode", m.getPartNumber());
                        mm.put("openRequiredQty", openMat);
                        mats.add(mm);
                    }
                }
            }
            row.put("materials", mats);
            out.add(row);
        }
        return out;
    }

    private ProductionMaterial findMaterialOrThrow(Long materialId) {
        return materialRepository.findById(materialId)
                .orElseThrow(() -> new ResourceNotFoundException("Material not found: " + materialId));
    }

    private ProductionStageLog findStageOrThrow(Long stageId) {
        return stageLogRepository.findById(stageId)
                .orElseThrow(() -> new ResourceNotFoundException("Stage not found: " + stageId));
    }

    private ProductionStageLog findStageForUpdateOrThrow(Long stageId) {
        return stageLogRepository.findByIdForUpdate(stageId)
                .orElseThrow(() -> new ResourceNotFoundException("Stage not found: " + stageId));
    }

    private void assertStatus(ProductionOrder order, ProductionOrderStatus required, String action) {
        if (order.getStatus() != required) {
            throw new IllegalStateException(
                    "Cannot " + action + ". Order must be in " + required
                    + " status but is " + order.getStatus());
        }
    }

}
