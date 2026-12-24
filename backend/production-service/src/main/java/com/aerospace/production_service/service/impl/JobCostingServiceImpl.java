package com.aerospace.production_service.service.impl;

import com.aerospace.production_service.client.InventoryCostClient;
import com.aerospace.production_service.client.ProductionResourceClient;
import com.aerospace.production_service.client.dto.ToolingInfo;
import com.aerospace.production_service.dto.JobCostingDTOs.ContractActualCostDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.CostingSummaryDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.OrderCostBreakdownDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.UpdateOrderCostConfigRequest;
import com.aerospace.production_service.entity.ProductionMaterial;
import com.aerospace.production_service.entity.ProductionOrder;
import com.aerospace.production_service.entity.ProductionOrderStatus;
import com.aerospace.production_service.entity.ProductionStageLog;
import com.aerospace.production_service.entity.OperationType;
import com.aerospace.production_service.entity.RoutingOperation;
import com.aerospace.production_service.repository.RoutingOperationRepository;
import com.aerospace.production_service.exception.ResourceNotFoundException;
import com.aerospace.production_service.repository.ProductionOrderRepository;
import com.aerospace.production_service.repository.ProductionStageLogRepository;
import com.aerospace.production_service.service.JobCostingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Computes Standard vs Actual Material, Labour, Overhead, Tooling Amortisation and WIP value. */
@Service
@RequiredArgsConstructor
@Slf4j
public class JobCostingServiceImpl implements JobCostingService {

    private static final BigDecimal DEFAULT_LABOUR_RATE = new BigDecimal("45.00");
    private static final BigDecimal DEFAULT_OVERHEAD_RATE = new BigDecimal("60.00");

    private final ProductionOrderRepository orderRepository;
    private final ProductionStageLogRepository stageLogRepository;
    private final InventoryCostClient inventoryCostClient;
    private final ProductionResourceClient productionResourceClient;
    private final RoutingOperationRepository routingOperationRepository;

    @Override
    @Transactional(readOnly = true)
    public CostingSummaryDTO getCostingSummary() {
        List<ProductionOrder> orders = orderRepository.findAll().stream()
                .sorted(Comparator.comparing(ProductionOrder::getId).reversed())
                .toList();

        Map<Long, BigDecimal> partPriceCache = new HashMap<>();
        Map<Long, BigDecimal> toolingAmortCache = new HashMap<>();

        List<OrderCostBreakdownDTO> breakdowns = orders.stream()
                .map(o -> computeBreakdown(o, partPriceCache, toolingAmortCache))
                .toList();

        BigDecimal totalWip = BigDecimal.ZERO;
        BigDecimal totalStd = BigDecimal.ZERO;
        BigDecimal totalAct = BigDecimal.ZERO;
        BigDecimal totalScrap = BigDecimal.ZERO;
        BigDecimal totalToolAmort = BigDecimal.ZERO;
        int activeWipCount = 0;

        for (OrderCostBreakdownDTO b : breakdowns) {
            totalWip = totalWip.add(b.getWipValuation());
            totalStd = totalStd.add(b.getTotalStandardCost());
            totalAct = totalAct.add(b.getTotalActualCost());
            totalScrap = totalScrap.add(b.getScrapCost());
            totalToolAmort = totalToolAmort.add(b.getToolingAmortizationCost());
            if (b.getWipValuation().compareTo(BigDecimal.ZERO) > 0
                    || (!"COMPLETED".equals(b.getStatus()) && !"CANCELLED".equals(b.getStatus()))) {
                activeWipCount++;
            }
        }

        return CostingSummaryDTO.builder()
                .totalWipValue(totalWip.setScale(2, RoundingMode.HALF_UP))
                .totalStandardCost(totalStd.setScale(2, RoundingMode.HALF_UP))
                .totalActualCost(totalAct.setScale(2, RoundingMode.HALF_UP))
                .totalVariance(totalAct.subtract(totalStd).setScale(2, RoundingMode.HALF_UP))
                .totalScrapCost(totalScrap.setScale(2, RoundingMode.HALF_UP))
                .totalToolingAmortization(totalToolAmort.setScale(2, RoundingMode.HALF_UP))
                .activeWipOrderCount(activeWipCount)
                .orders(breakdowns)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public OrderCostBreakdownDTO getOrderCosting(Long orderId) {
        ProductionOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Production order not found: " + orderId));
        return computeBreakdown(order, new HashMap<>(), new HashMap<>());
    }

    @Override
    @Transactional
    public OrderCostBreakdownDTO updateOrderCostConfig(Long orderId, UpdateOrderCostConfigRequest request) {
        ProductionOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Production order not found: " + orderId));
        if ((request.getStandardLabourRate() != null && request.getStandardLabourRate().signum() < 0)
                || (request.getStandardOverheadRate() != null && request.getStandardOverheadRate().signum() < 0)) {
            throw new IllegalArgumentException("Standard labour and overhead rates cannot be negative.");
        }
        if (request.getProgramCode() != null) {
            order.setProgramCode(request.getProgramCode().isBlank() ? null : request.getProgramCode().trim());
        }
        if (request.getContractNumber() != null) {
            order.setContractNumber(request.getContractNumber().isBlank() ? null : request.getContractNumber().trim());
        }
        if (request.getStandardLabourRate() != null && request.getStandardLabourRate().compareTo(BigDecimal.ZERO) >= 0) {
            order.setStandardLabourRate(request.getStandardLabourRate());
        }
        if (request.getStandardOverheadRate() != null && request.getStandardOverheadRate().compareTo(BigDecimal.ZERO) >= 0) {
            order.setStandardOverheadRate(request.getStandardOverheadRate());
        }
        ProductionOrder saved = orderRepository.save(order);
        return computeBreakdown(saved, new HashMap<>(), new HashMap<>());
    }

    @Override
    @Transactional(readOnly = true)
    public ContractActualCostDTO getContractActualCost(String contractNumber) {
        List<ProductionOrder> linked = orderRepository.findByContractNumberIgnoreCase(contractNumber);
        Map<Long, BigDecimal> partCache = new HashMap<>();
        Map<Long, BigDecimal> toolCache = new HashMap<>();

        BigDecimal totalAct = BigDecimal.ZERO;
        BigDecimal totalWip = BigDecimal.ZERO;
        for (ProductionOrder order : linked) {
            OrderCostBreakdownDTO b = computeBreakdown(order, partCache, toolCache);
            totalAct = totalAct.add(b.getTotalActualCost());
            totalWip = totalWip.add(b.getWipValuation());
        }
        return ContractActualCostDTO.builder()
                .contractNumber(contractNumber)
                .orderCount(linked.size())
                .totalActualCost(totalAct.setScale(2, RoundingMode.HALF_UP))
                .totalWipValue(totalWip.setScale(2, RoundingMode.HALF_UP))
                .build();
    }

    /**
     * Standard (planned) minutes of a stage, taken from its routing operation so the standard
     * does not move when the finite scheduler writes, or clears, durationMinutes. Same per-unit
     * rule as the scheduler: production operations scale with quantity, QA inspection is once.
     * Stages without a routing standard keep the previous behaviour (scheduled duration, else 30).
     */
    private int standardStageMinutes(ProductionStageLog s, int plannedQty, Map<Long, Integer> cache) {
        if (s.getRoutingOperationId() != null) {
            int perUnit = cache.computeIfAbsent(s.getRoutingOperationId(), id -> routingOperationRepository.findById(id)
                    .map(RoutingOperation::getExpectedDurationMinutes)
                    .filter(m -> m != null && m > 0)
                    .orElse(0));
            if (perUnit > 0) {
                return Math.max(5, s.getOperationType() == OperationType.QA_INSPECTION ? perUnit : perUnit * plannedQty);
            }
        }
        return s.getDurationMinutes() != null && s.getDurationMinutes() > 0 ? s.getDurationMinutes() : 30;
    }

    // Standard tool wear for one planned operation: the tool on its routing step × the units that
    // step is planned to process (the BOM line's required qty, else the order's planned qty).
    // Read from the routing step, not the stage, so it is known before the stage starts.
    private BigDecimal standardStageTooling(ProductionStageLog s, int plannedQty, Map<Long, BigDecimal> toolingAmortCache) {
        if (s.getRoutingOperationId() == null) return BigDecimal.ZERO;
        Long toolId = routingOperationRepository.findById(s.getRoutingOperationId())
                .map(RoutingOperation::getRequiredToolingId)
                .orElse(null);
        if (toolId == null) return BigDecimal.ZERO;
        BigDecimal perUnit = resolveToolingAmort(toolId, toolingAmortCache);
        int units = (s.getProductionMaterial() != null && s.getProductionMaterial().getQuantityRequired() != null
                && s.getProductionMaterial().getQuantityRequired() > 0)
                ? s.getProductionMaterial().getQuantityRequired()
                : plannedQty;
        return perUnit.multiply(BigDecimal.valueOf(units));
    }

    private OrderCostBreakdownDTO computeBreakdown(
            ProductionOrder order,
            Map<Long, BigDecimal> partPriceCache,
            Map<Long, BigDecimal> toolingAmortCache) {

        BigDecimal labourRate = order.getStandardLabourRate() != null ? order.getStandardLabourRate() : DEFAULT_LABOUR_RATE;
        BigDecimal overheadRate = order.getStandardOverheadRate() != null ? order.getStandardOverheadRate() : DEFAULT_OVERHEAD_RATE;

        // 1. Material cost: standard = requiredQty * unitPrice; actual = (consumed + wasted) * unitPrice; scrap = wasted * unitPrice
        BigDecimal stdMat = BigDecimal.ZERO;
        BigDecimal actMat = BigDecimal.ZERO;
        BigDecimal scrapMat = BigDecimal.ZERO;

        if (order.getMaterials() != null) {
            for (ProductionMaterial mat : order.getMaterials()) {
                BigDecimal unitPrice = resolvePartPrice(mat.getPartId(), partPriceCache);
                int req = mat.getQuantityRequired() != null ? mat.getQuantityRequired() : 0;
                int consumed = mat.getQuantityConsumed() != null ? mat.getQuantityConsumed() : 0;
                int wasted = mat.getQuantityWasted() != null ? mat.getQuantityWasted() : 0;

                stdMat = stdMat.add(unitPrice.multiply(BigDecimal.valueOf(req)));
                actMat = actMat.add(unitPrice.multiply(BigDecimal.valueOf(consumed + wasted)));
                scrapMat = scrapMat.add(unitPrice.multiply(BigDecimal.valueOf(wasted)));
            }
        }

        // 2. Stages: planned minutes vs actual minutes, labour, overhead, tooling amortisation
        List<ProductionStageLog> stages = stageLogRepository.findByProductionOrderIdOrderByLoggedAtAsc(order.getId());
        int plannedMinutes = 0;
        int actualMinutes = 0;
        BigDecimal actLabour = BigDecimal.ZERO;
        BigDecimal actOverhead = BigDecimal.ZERO;
        BigDecimal toolingAmort = BigDecimal.ZERO;
        BigDecimal stdTooling = BigDecimal.ZERO;

        Map<Long, Integer> routingMinutesCache = new HashMap<>();
        int plannedQty = Math.max(1, order.getPlannedQuantity() != null ? order.getPlannedQuantity() : 1);
        for (ProductionStageLog s : stages) {
            int dur = standardStageMinutes(s, plannedQty, routingMinutesCache);
            // Only count planned duration on first attempt (attemptNumber == null or 1)
            if (s.getAttemptNumber() == null || s.getAttemptNumber() <= 1) {
                plannedMinutes += dur;
                // Planned tool wear belongs in the standard too — otherwise every tooled job shows its
                // whole amortisation as an unfavourable variance. Rework attempts stay actual-only.
                stdTooling = stdTooling.add(standardStageTooling(s, plannedQty, toolingAmortCache));
            }

            if (s.getActualMinutes() != null) {
                actualMinutes += s.getActualMinutes();
            } else if (s.getStartedAt() != null) {
                LocalDateTime end = s.getCompletedAt() != null ? s.getCompletedAt() : LocalDateTime.now();
                actualMinutes += (int) Math.max(1, ChronoUnit.MINUTES.between(s.getStartedAt(), end));
            }

            if (s.getLabourCost() != null) {
                actLabour = actLabour.add(s.getLabourCost());
            } else if (s.getStartedAt() != null) {
                LocalDateTime end = s.getCompletedAt() != null ? s.getCompletedAt() : LocalDateTime.now();
                long mins = Math.max(1, ChronoUnit.MINUTES.between(s.getStartedAt(), end));
                actLabour = actLabour.add(hoursFromMinutes((int) mins).multiply(labourRate));
            }

            if (s.getOverheadCost() != null) {
                actOverhead = actOverhead.add(s.getOverheadCost());
            } else if (s.getStartedAt() != null) {
                LocalDateTime end = s.getCompletedAt() != null ? s.getCompletedAt() : LocalDateTime.now();
                long mins = Math.max(1, ChronoUnit.MINUTES.between(s.getStartedAt(), end));
                actOverhead = actOverhead.add(hoursFromMinutes((int) mins).multiply(overheadRate));
            }

            if (s.getToolingAmortizationCost() != null) {
                toolingAmort = toolingAmort.add(s.getToolingAmortizationCost());
            } else if (s.getToolingId() != null && s.getStartedAt() != null) {
                BigDecimal perUnit = resolveToolingAmort(s.getToolingId(), toolingAmortCache);
                int units = s.getQuantityIn() != null && s.getQuantityIn() > 0 ? s.getQuantityIn()
                        : (order.getPlannedQuantity() != null ? order.getPlannedQuantity() : 1);
                toolingAmort = toolingAmort.add(perUnit.multiply(BigDecimal.valueOf(units)));
            }
        }

        BigDecimal plannedHours = hoursFromMinutes(plannedMinutes);
        BigDecimal stdLabour = plannedHours.multiply(labourRate);
        BigDecimal stdOverhead = plannedHours.multiply(overheadRate);

        BigDecimal totalStd = stdMat.add(stdLabour).add(stdOverhead).add(stdTooling);
        BigDecimal totalAct = actMat.add(actLabour).add(actOverhead).add(toolingAmort);
        BigDecimal variance = totalAct.subtract(totalStd);

        boolean isClosed = order.getStatus() == ProductionOrderStatus.COMPLETED
                || order.getStatus() == ProductionOrderStatus.CANCELLED;
        BigDecimal wipValue = isClosed ? BigDecimal.ZERO : totalAct;

        int unitDivisor = (order.getProducedQuantity() != null && order.getProducedQuantity() > 0)
                ? order.getProducedQuantity()
                : (order.getPlannedQuantity() != null && order.getPlannedQuantity() > 0 ? order.getPlannedQuantity() : 1);
        BigDecimal unitActual = totalAct.divide(BigDecimal.valueOf(unitDivisor), 2, RoundingMode.HALF_UP);

        return OrderCostBreakdownDTO.builder()
                .orderId(order.getId())
                .poNumber(order.getPoNumber())
                .productName(order.getProductName())
                .productCode(order.getProductCode())
                .status(order.getStatus().name())
                .plannedQuantity(order.getPlannedQuantity())
                .producedQuantity(order.getProducedQuantity())
                .rejectedQuantity(order.getRejectedQuantity())
                .programCode(order.getProgramCode())
                .contractNumber(order.getContractNumber())
                .standardLabourRate(labourRate)
                .standardOverheadRate(overheadRate)
                .standardMaterialCost(stdMat.setScale(2, RoundingMode.HALF_UP))
                .actualMaterialCost(actMat.setScale(2, RoundingMode.HALF_UP))
                .scrapCost(scrapMat.setScale(2, RoundingMode.HALF_UP))
                .plannedMinutes(plannedMinutes)
                .actualMinutes(actualMinutes)
                .standardLabourCost(stdLabour.setScale(2, RoundingMode.HALF_UP))
                .actualLabourCost(actLabour.setScale(2, RoundingMode.HALF_UP))
                .standardOverheadCost(stdOverhead.setScale(2, RoundingMode.HALF_UP))
                .actualOverheadCost(actOverhead.setScale(2, RoundingMode.HALF_UP))
                .toolingAmortizationCost(toolingAmort.setScale(2, RoundingMode.HALF_UP))
                .standardToolingCost(stdTooling.setScale(2, RoundingMode.HALF_UP))
                .totalStandardCost(totalStd.setScale(2, RoundingMode.HALF_UP))
                .totalActualCost(totalAct.setScale(2, RoundingMode.HALF_UP))
                .costVariance(variance.setScale(2, RoundingMode.HALF_UP))
                .wipValuation(wipValue.setScale(2, RoundingMode.HALF_UP))
                .unitActualCost(unitActual)
                .build();
    }

    private BigDecimal hoursFromMinutes(int minutes) {
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
    }

    private BigDecimal resolvePartPrice(Long partId, Map<Long, BigDecimal> cache) {
        if (partId == null) return BigDecimal.ZERO;
        return cache.computeIfAbsent(partId, inventoryCostClient::getPartUnitPrice);
    }

    private BigDecimal resolveToolingAmort(Long toolingId, Map<Long, BigDecimal> cache) {
        if (toolingId == null) return BigDecimal.ZERO;
        return cache.computeIfAbsent(toolingId, id -> {
            try {
                ToolingInfo info = productionResourceClient.getTooling(id);
                return info != null && info.getAmortizationPerUnit() != null
                        ? info.getAmortizationPerUnit() : BigDecimal.ZERO;
            } catch (Exception ex) {
                return BigDecimal.ZERO;
            }
        });
    }
}
