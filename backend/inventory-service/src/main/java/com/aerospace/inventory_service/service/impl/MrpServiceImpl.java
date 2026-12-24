package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.client.MrpCrossServiceClient;
import com.aerospace.inventory_service.dto.BomExplodedNodeDTO;
import com.aerospace.inventory_service.dto.MrpDTOs.*;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.*;
import com.aerospace.inventory_service.service.BomService;
import com.aerospace.inventory_service.service.MrpService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MrpServiceImpl implements MrpService {

    private static final int MAX_BOM_DEPTH = 10;

    private final PartRepository partRepository;
    private final StockBalanceRepository balanceRepository;
    private final BomHeaderRepository bomHeaderRepository;
    private final DemandForecastRepository forecastRepository;
    private final MrpRunRepository mrpRunRepository;
    private final MrpPlannedOrderRepository plannedOrderRepository;
    private final DocumentSequenceService sequenceService;
    private final MrpCrossServiceClient crossServiceClient;
    private final BomService bomService;

    @Override
    @Transactional(readOnly = true)
    public List<ForecastResponse> listForecasts() {
        return forecastRepository.findAllByOrderByPeriodDateAscIdAsc().stream()
                .map(this::toForecastDTO)
                .toList();
    }

    @Override
    @Transactional
    public ForecastResponse createForecast(ForecastRequest request, String actor) {
        Part part = partRepository.findById(request.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + request.getPartId()));
        DemandForecast saved = forecastRepository.save(DemandForecast.builder()
                .partId(part.getId())
                .skuCode(part.getSkuCode())
                .partName(part.getName())
                .periodDate(request.getPeriodDate())
                .forecastQuantity(request.getForecastQuantity())
                .notes(request.getNotes() != null && !request.getNotes().isBlank() ? request.getNotes().trim() : null)
                .status("ACTIVE")
                .createdBy(actor)
                .build());
        return toForecastDTO(saved);
    }

    @Override
    @Transactional
    public void cancelForecast(Long id) {
        DemandForecast f = forecastRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Forecast not found: " + id));
        f.setStatus("CANCELLED");
        forecastRepository.save(f);
    }

    @Override
    @Transactional
    public MrpRunResponse runMrp(RunMrpRequest request, String actor) {
        if (request.getHorizonDays() != null && (request.getHorizonDays() < 1 || request.getHorizonDays() > 730)) {
            throw new IllegalArgumentException("horizonDays must be between 1 and 730.");
        }
        int horizonDays = request.getHorizonDays() != null ? request.getHorizonDays() : 90;
        boolean includeDrafts = Boolean.TRUE.equals(request.getIncludeDraftSalesOrders());
        boolean includeForecasts = request.getIncludeForecasts() == null || request.getIncludeForecasts();
        BomType preferredBomType = "EBOM".equalsIgnoreCase(request.getBomType()) ? BomType.EBOM : BomType.MBOM;

        LocalDate today = LocalDate.now();
        LocalDate horizonCutoff = today.plusDays(horizonDays);
        List<String> warnings = new ArrayList<>();

        List<Part> allParts = partRepository.findAll();
        Map<Long, Part> partsById = allParts.stream()
                .collect(Collectors.toMap(Part::getId, Function.identity()));
        Map<String, Part> partsBySku = new HashMap<>();
        for (Part p : allParts) {
            if (p.getSkuCode() != null) partsBySku.put(p.getSkuCode().trim().toUpperCase(), p);
        }

        // 1. Supply pools: Unexpired APPROVED on-hand + Open POs + Open Production Orders
        Map<Long, Integer> onHandByPart = new HashMap<>();
        for (Object[] row : balanceRepository.getUnexpiredApprovedQuantityByPart(LocalDateTime.now())) {
            Long pid = ((Number) row[0]).longValue();
            int qty = ((Number) row[1]).intValue();
            onHandByPart.put(pid, qty);
        }

        Map<Long, Integer> openPoByPart = new HashMap<>();
        for (Map<String, Object> po : crossServiceClient.fetchOpenPoSupply(warnings)) {
            String sku = asString(po.get("skuCode"));
            int qty = asInt(po.get("openQuantity"));
            Part p = sku != null ? partsBySku.get(sku.toUpperCase()) : null;
            if (p != null && qty > 0) {
                openPoByPart.merge(p.getId(), qty, Integer::sum);
            }
        }

        Map<Long, Integer> openProdByPart = new HashMap<>();
        Map<Long, DemandBucket> levelZeroDemand = new LinkedHashMap<>();

        for (Map<String, Object> prod : crossServiceClient.fetchOpenProductionSupply(warnings)) {
            Long pid = asLong(prod.get("partId"));
            String sku = asString(prod.get("skuCode"));
            Part outPart = pid != null ? partsById.get(pid)
                    : (sku != null ? partsBySku.get(sku.toUpperCase()) : null);
            int openQty = asInt(prod.get("openQuantity"));
            if (outPart != null && openQty > 0) {
                openProdByPart.merge(outPart.getId(), openQty, Integer::sum);
            }
            LocalDate expectedDate = parseDate(prod.get("expectedDate"), today);
            if (prod.get("materials") instanceof List<?> mats) {
                for (Object item : mats) {
                    if (item instanceof Map<?, ?> m) {
                        Long mPid = asLong(m.get("partId"));
                        String mSku = asString(m.get("skuCode"));
                        Part matPart = mPid != null ? partsById.get(mPid)
                                : (mSku != null ? partsBySku.get(mSku.toUpperCase()) : null);
                        int reqQty = asInt(m.get("openRequiredQty"));
                        if (matPart != null && reqQty > 0) {
                            addDemand(levelZeroDemand, matPart.getId(), reqQty, expectedDate,
                                    "WIP " + prod.get("poNumber") + " (×" + reqQty + ")", null);
                        }
                    }
                }
            }
        }

        // 2. Top-level Demand: Open Sales Orders + Active Forecasts + Safety Stock
        for (Map<String, Object> so : crossServiceClient.fetchSalesDemand(includeDrafts, warnings)) {
            Long pid = asLong(so.get("partId"));
            String sku = asString(so.get("skuCode"));
            Part p = pid != null ? partsById.get(pid) : (sku != null ? partsBySku.get(sku.toUpperCase()) : null);
            int openQty = asInt(so.get("openQuantity"));
            LocalDate reqDate = parseDate(so.get("requiredDate"), today);
            if (p != null && openQty > 0 && !reqDate.isAfter(horizonCutoff)) {
                addDemand(levelZeroDemand, p.getId(), openQty, reqDate,
                        so.get("orderNumber") + " (×" + openQty + ")", null);
            }
        }

        if (includeForecasts) {
            for (DemandForecast f : forecastRepository.findByStatusOrderByPeriodDateAsc("ACTIVE")) {
                if (!f.getPeriodDate().isAfter(horizonCutoff) && f.getForecastQuantity() > 0) {
                    addDemand(levelZeroDemand, f.getPartId(), f.getForecastQuantity(), f.getPeriodDate(),
                            "Forecast " + f.getPeriodDate() + " (×" + f.getForecastQuantity() + ")", null);
                }
            }
        }

        // Any active part with safety stock (or min stock) must also be evaluated at Level 0
        for (Part p : allParts) {
            if (p.getStatus() != null && !"ACTIVE".equalsIgnoreCase(p.getStatus())) continue;
            if (safetyTarget(p) > 0 && !levelZeroDemand.containsKey(p.getId())) {
                addDemand(levelZeroDemand, p.getId(), 0, today, "Safety stock replenishment", null);
            }
        }

        // 3. Remaining net supply pool per part (consumed sequentially so nothing is double-counted)
        Map<Long, Integer> remainingSupply = new HashMap<>();
        for (Part p : allParts) {
            int total = onHandByPart.getOrDefault(p.getId(), 0)
                    + openPoByPart.getOrDefault(p.getId(), 0)
                    + openProdByPart.getOrDefault(p.getId(), 0);
            remainingSupply.put(p.getId(), total);
        }

        MrpRun run = MrpRun.builder()
                .runNumber(sequenceService.generate("MRP"))
                .horizonDays(horizonDays)
                .includeDraftSalesOrders(includeDrafts)
                .includeForecasts(includeForecasts)
                .bomType(preferredBomType.name())
                .executedBy(actor)
                .executedAt(LocalDateTime.now())
                .build();

        Set<Long> evaluatedPartIds = new HashSet<>();
        Set<Long> safetyChecked = new HashSet<>();
        List<MrpPlannedOrder> plannedOrders = new ArrayList<>();
        int seq = 1;

        Map<Long, DemandBucket> currentLevel = levelZeroDemand;
        for (int level = 0; level <= MAX_BOM_DEPTH && !currentLevel.isEmpty(); level++) {
            Map<Long, DemandBucket> nextLevel = new LinkedHashMap<>();

            for (Map.Entry<Long, DemandBucket> entry : currentLevel.entrySet()) {
                Long partId = entry.getKey();
                DemandBucket bucket = entry.getValue();
                Part part = partsById.get(partId);
                if (part == null || (part.getStatus() != null && !"ACTIVE".equalsIgnoreCase(part.getStatus()))) {
                    continue;
                }
                evaluatedPartIds.add(partId);

                int safety = safetyChecked.add(partId) ? safetyTarget(part) : 0;
                int pool = remainingSupply.getOrDefault(partId, 0);
                int totalNeeded = bucket.grossQty + safety;
                int netShortage = Math.max(0, totalNeeded - pool);
                remainingSupply.put(partId, Math.max(0, pool - totalNeeded));

                if (netShortage <= 0) continue;

                int leadDays = part.getLeadTimeDays() != null ? Math.max(0, part.getLeadTimeDays()) : 0;
                LocalDate reqDate = bucket.earliestRequired != null ? bucket.earliestRequired : today;
                LocalDate releaseDate = reqDate.minusDays(leadDays);
                ProcurementType pt = part.getProcurementType() != null ? part.getProcurementType() : ProcurementType.BUY;
                String actionType = pt == ProcurementType.BUY ? "PURCHASE_REQUISITION" : "PRODUCTION_ORDER";

                String sources = String.join("; ", bucket.sources);
                if (sources.length() > 990) sources = sources.substring(0, 987) + "...";

                plannedOrders.add(MrpPlannedOrder.builder()
                        .mrpRun(run)
                        .plannedOrderNumber(String.format("PLN-%03d", seq++))
                        .partId(part.getId())
                        .skuCode(part.getSkuCode())
                        .partName(part.getName())
                        .procurementType(pt.name())
                        .actionType(actionType)
                        .bomLevel(level)
                        .parentSkuCode(bucket.parentSku)
                        .grossRequirement(bucket.grossQty)
                        .safetyStock(safety)
                        .onHandStock(onHandByPart.getOrDefault(partId, 0))
                        .openPoSupply(openPoByPart.getOrDefault(partId, 0))
                        .openProductionSupply(openProdByPart.getOrDefault(partId, 0))
                        .netRequirement(netShortage)
                        .leadTimeDays(leadDays)
                        .requiredDate(reqDate)
                        .suggestedReleaseDate(releaseDate)
                        .lateFlag(releaseDate.isBefore(today))
                        .demandSources(sources)
                        .status("PLANNED")
                        .build());

                // Explode net shortage down 1 BOM level if part is MAKE or MAKE_OR_BUY
                if (pt != ProcurementType.BUY) {
                    explodeDirectChildrenIntoNextLevel(part, netShortage, releaseDate, preferredBomType,
                            nextLevel, partsById, new HashSet<>(Set.of(part.getId())));
                }
            }
            currentLevel = nextLevel;
        }

        run.setTotalPartsEvaluated(evaluatedPartIds.size());
        run.setTotalShortages(plannedOrders.size());
        run.setWarnings(warnings.isEmpty() ? null : String.join(" | ", warnings));
        run.setPlannedOrders(plannedOrders);

        return toRunDTO(mrpRunRepository.save(run));
    }

    private void explodeDirectChildrenIntoNextLevel(Part parent, int parentShortage, LocalDate childRequiredDate,
                                                    BomType preferredBomType, Map<Long, DemandBucket> nextLevel,
                                                    Map<Long, Part> partsById, Set<Long> path) {
        Optional<BomHeader> bom = resolveActiveBom(parent.getId(), preferredBomType)
                .or(() -> resolveActiveBom(parent.getId(),
                        preferredBomType == BomType.MBOM ? BomType.EBOM : BomType.MBOM));
        if (bom.isEmpty()) return;

        for (BomLine line : bom.get().getLines()) {
            Long compId = line.getComponentPartId();
            if (!path.add(compId)) continue;
            BigDecimal scrapMul = BigDecimal.ONE.add(
                    line.getScrapFactorPercent().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal yieldDiv = line.getYieldPercent().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            BigDecimal raw = BigDecimal.valueOf(parentShortage)
                    .multiply(line.getQuantityPer())
                    .multiply(scrapMul)
                    .divide(yieldDiv, 4, RoundingMode.HALF_UP);
            int qtyNeeded = Math.max(1, (int) Math.ceil(raw.doubleValue()));

            Part child = partsById.get(compId);
            if (line.isPhantom() && child != null && resolveAnyActiveBom(child.getId(), preferredBomType).isPresent()) {
                explodeDirectChildrenIntoNextLevel(child, qtyNeeded, childRequiredDate, preferredBomType,
                        nextLevel, partsById, new HashSet<>(path));
            } else {
                addDemand(nextLevel, compId, qtyNeeded, childRequiredDate,
                        "BOM of " + parent.getSkuCode() + " (×" + qtyNeeded + ")", parent.getSkuCode());
            }
            path.remove(compId);
        }
    }

    private Optional<BomHeader> resolveAnyActiveBom(Long partId, BomType preferred) {
        return resolveActiveBom(partId, preferred)
                .or(() -> resolveActiveBom(partId, preferred == BomType.MBOM ? BomType.EBOM : BomType.MBOM));
    }

    private Optional<BomHeader> resolveActiveBom(Long partId, BomType type) {
        Part p = partRepository.findById(partId).orElse(null);
        String rev = p != null && p.getRevision() != null ? p.getRevision() : "A";
        List<BomHeader> active = bomHeaderRepository
                .findByParentPartIdAndBomTypeAndStatusOrderByIdDesc(partId, type, BomStatus.ACTIVE);
        return active.stream().filter(b -> rev.equalsIgnoreCase(b.getBomRevision())).findFirst()
                .or(() -> active.stream().findFirst());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MrpRunResponse> listRuns() {
        return mrpRunRepository.findTop20ByOrderByExecutedAtDesc().stream()
                .map(this::toRunDTO)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public MrpRunResponse getRun(Long id) {
        return toRunDTO(mrpRunRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MRP run not found: " + id)));
    }

    @Override
    @Transactional
    public MrpPlannedOrderResponse convertPlannedOrder(Long plannedOrderId) {
        MrpPlannedOrder order = plannedOrderRepository.lockById(plannedOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Planned order not found: " + plannedOrderId));
        if (!"PLANNED".equals(order.getStatus())) {
            throw new IllegalStateException("Planned order " + order.getPlannedOrderNumber()
                    + " is already " + order.getStatus() + ".");
        }

        String runNum = order.getMrpRun() != null ? order.getMrpRun().getRunNumber() : "MRP";
        String ref;
        if ("PURCHASE_REQUISITION".equals(order.getActionType())) {
            ref = crossServiceClient.createPurchaseRequisition(
                    order.getPartId(),
                    order.getPartName(),
                    order.getSkuCode(),
                    order.getNetRequirement(),
                    order.getRequiredDate(),
                    "Auto-converted from " + runNum + " (" + order.getPlannedOrderNumber() + "): "
                            + (order.getDemandSources() != null ? order.getDemandSources() : "")
            );
        } else {
            List<Map<String, Object>> materials = buildProductionMaterials(
                    order.getPartId(), order.getNetRequirement(), order.getMrpRun() != null ? order.getMrpRun().getBomType() : "MBOM");
            ref = crossServiceClient.createProductionOrder(
                    order.getPartId(),
                    order.getSkuCode(),
                    order.getPartName(),
                    order.getNetRequirement(),
                    order.getSuggestedReleaseDate(),
                    order.getRequiredDate(),
                    order.isLateFlag(),
                    "Auto-converted from " + runNum + " (" + order.getPlannedOrderNumber() + ")",
                    materials
            );
        }

        order.setStatus("CONVERTED");
        order.setConvertedRef(ref);
        return toPlannedDTO(plannedOrderRepository.save(order));
    }

    private List<Map<String, Object>> buildProductionMaterials(Long partId, int qty, String bomType) {
        List<Map<String, Object>> mats = new ArrayList<>();
        try {
            List<BomExplodedNodeDTO> nodes = bomService.explodeBom(partId, bomType, BigDecimal.valueOf(qty), true);
            for (BomExplodedNodeDTO n : nodes) {
                if (n.getLevel() != 1) continue; // direct BOM inputs for this production run
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("partId", n.getPartId());
                m.put("partNumber", n.getSkuCode());
                m.put("partName", n.getPartName());
                m.put("quantityRequired", Math.max(1, (int) Math.ceil(n.getExtendedQuantity().doubleValue())));
                mats.add(m);
            }
        } catch (Exception ignored) {
            // Part may not have a BOM yet; ProductionOrder can still be created cleanly without pre-filled lines
        }
        return mats;
    }

    @Override
    @Transactional
    public MrpPlannedOrderResponse dismissPlannedOrder(Long plannedOrderId) {
        MrpPlannedOrder order = plannedOrderRepository.lockById(plannedOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Planned order not found: " + plannedOrderId));
        if (!"PLANNED".equals(order.getStatus())) {
            throw new IllegalStateException("Only PLANNED orders can be dismissed.");
        }
        order.setStatus("DISMISSED");
        return toPlannedDTO(plannedOrderRepository.save(order));
    }

    private static int safetyTarget(Part p) {
        int s = p.getSafetyStock() != null ? Math.max(0, p.getSafetyStock()) : 0;
        int m = p.getMinStock() != null ? Math.max(0, p.getMinStock()) : 0;
        return Math.max(s, m);
    }

    private static void addDemand(Map<Long, DemandBucket> map, Long partId, int qty, LocalDate reqDate,
                                  String sourceLabel, String parentSku) {
        DemandBucket bucket = map.computeIfAbsent(partId, k -> new DemandBucket());
        bucket.grossQty += qty;
        if (reqDate != null && (bucket.earliestRequired == null || reqDate.isBefore(bucket.earliestRequired))) {
            bucket.earliestRequired = reqDate;
        }
        if (sourceLabel != null && !sourceLabel.isBlank()) bucket.sources.add(sourceLabel);
        if (bucket.parentSku == null && parentSku != null) bucket.parentSku = parentSku;
    }

    private ForecastResponse toForecastDTO(DemandForecast f) {
        return ForecastResponse.builder()
                .id(f.getId()).partId(f.getPartId()).skuCode(f.getSkuCode()).partName(f.getPartName())
                .periodDate(f.getPeriodDate()).forecastQuantity(f.getForecastQuantity())
                .notes(f.getNotes()).status(f.getStatus()).createdBy(f.getCreatedBy()).createdAt(f.getCreatedAt())
                .build();
    }

    private MrpRunResponse toRunDTO(MrpRun r) {
        return MrpRunResponse.builder()
                .id(r.getId()).runNumber(r.getRunNumber()).horizonDays(r.getHorizonDays())
                .includeDraftSalesOrders(r.isIncludeDraftSalesOrders()).includeForecasts(r.isIncludeForecasts())
                .bomType(r.getBomType()).totalPartsEvaluated(r.getTotalPartsEvaluated())
                .totalShortages(r.getTotalShortages()).warnings(r.getWarnings())
                .executedBy(r.getExecutedBy()).executedAt(r.getExecutedAt())
                .plannedOrders(r.getPlannedOrders() == null ? List.of()
                        : r.getPlannedOrders().stream().map(this::toPlannedDTO).toList())
                .build();
    }

    private MrpPlannedOrderResponse toPlannedDTO(MrpPlannedOrder o) {
        return MrpPlannedOrderResponse.builder()
                .id(o.getId()).plannedOrderNumber(o.getPlannedOrderNumber())
                .partId(o.getPartId()).skuCode(o.getSkuCode()).partName(o.getPartName())
                .procurementType(o.getProcurementType()).actionType(o.getActionType())
                .bomLevel(o.getBomLevel()).parentSkuCode(o.getParentSkuCode())
                .grossRequirement(o.getGrossRequirement()).safetyStock(o.getSafetyStock())
                .onHandStock(o.getOnHandStock()).openPoSupply(o.getOpenPoSupply())
                .openProductionSupply(o.getOpenProductionSupply()).netRequirement(o.getNetRequirement())
                .leadTimeDays(o.getLeadTimeDays()).requiredDate(o.getRequiredDate())
                .suggestedReleaseDate(o.getSuggestedReleaseDate()).lateFlag(o.isLateFlag())
                .demandSources(o.getDemandSources()).status(o.getStatus()).convertedRef(o.getConvertedRef())
                .build();
    }

    private static String asString(Object o) { return o != null ? String.valueOf(o).trim() : null; }
    private static Long asLong(Object o) { return o instanceof Number n ? n.longValue() : null; }
    private static int asInt(Object o) { return o instanceof Number n ? n.intValue() : 0; }
    private static LocalDate parseDate(Object o, LocalDate fallback) {
        if (o == null) return fallback;
        try {
            String s = String.valueOf(o);
            if (s.length() >= 10) return LocalDate.parse(s.substring(0, 10));
        } catch (Exception ignored) {}
        return fallback;
    }

    private static class DemandBucket {
        int grossQty = 0;
        LocalDate earliestRequired;
        Set<String> sources = new LinkedHashSet<>();
        String parentSku;
    }
}
