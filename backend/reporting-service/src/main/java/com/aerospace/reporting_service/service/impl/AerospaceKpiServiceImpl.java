package com.aerospace.reporting_service.service.impl;

import com.aerospace.reporting_service.client.AerospaceKpiClient;
import com.aerospace.reporting_service.client.SalesResourceClient;
import com.aerospace.reporting_service.client.dto.SalesReportSummaryDTO;
import com.aerospace.reporting_service.dto.AerospaceKpiDTOs.*;
import com.aerospace.reporting_service.entity.ProductionFact;
import com.aerospace.reporting_service.entity.WorkOrderFact;
import com.aerospace.reporting_service.repository.ProductionFactRepository;
import com.aerospace.reporting_service.repository.WorkOrderFactRepository;
import com.aerospace.reporting_service.service.AerospaceKpiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AerospaceKpiServiceImpl implements AerospaceKpiService {

    private final AerospaceKpiClient kpiClient;
    private final SalesResourceClient salesResourceClient;
    private final ProductionFactRepository productionFactRepository;
    private final WorkOrderFactRepository workOrderFactRepository;

    @Override
    public AerospaceKpiDashboardDTO getDashboard(LocalDate fromDate, LocalDate toDate,
                                                 String programCode, String plant) {
        LocalDate end = toDate != null ? toDate : LocalDate.now();
        LocalDate start = fromDate != null ? fromDate : end.minusDays(90);
        if (start.isAfter(end)) {
            LocalDate tmp = start;
            start = end;
            end = tmp;
        }
        final LocalDate winStart = start;
        final LocalDate winEnd = end;
        String progFilter = normalizeFilter(programCode);
        String plantFilter = normalizeFilter(plant);

        // Fetch live cross-service snapshots in parallelizable/resilient manner
        List<Map<String, Object>> salesOrders = kpiClient.getSalesOrders();
        List<Map<String, Object>> contracts = kpiClient.getProgramContracts();
        List<Map<String, Object>> productionOrders = kpiClient.getProductionOrders();
        Map<String, Object> costingSummary = kpiClient.getCostingSummary();
        Map<String, Object> gantt = kpiClient.getGanttSchedule();
        List<Map<String, Object>> machines = kpiClient.getMachines();
        List<Map<String, Object>> employees = kpiClient.getEmployees();
        List<Map<String, Object>> suppliers = kpiClient.getSuppliers();
        List<Map<String, Object>> ncrs = kpiClient.getNcrs();
        List<Map<String, Object>> plants = kpiClient.getPlants();
        List<Map<String, Object>> customerInvoices = kpiClient.getCustomerInvoices();
        Fx fx = new Fx(resolveBaseCurrency(kpiClient.getOrganizations()), kpiClient.getExchangeRates());

        // Discover filter dropdown options
        Set<String> availablePrograms = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Map<String, Object> c : contracts) {
            String p = str(c.get("programCode"));
            if (!p.isBlank()) availablePrograms.add(p);
        }
        for (Map<String, Object> po : productionOrders) {
            String p = str(po.get("programCode"));
            if (!p.isBlank()) availablePrograms.add(p);
        }

        Set<String> availablePlants = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Map<String, Object> pl : plants) {
            String name = str(pl.get("plantName"));
            String code = str(pl.get("plantCode"));
            if (!name.isBlank()) availablePlants.add(name);
            else if (!code.isBlank()) availablePlants.add(code);
        }
        for (Map<String, Object> po : productionOrders) {
            String line = str(po.get("productionLine"));
            if (!line.isBlank()) availablePlants.add(line);
        }
        for (Map<String, Object> m : machines) {
            String loc = str(m.get("location"));
            if (!loc.isBlank()) availablePlants.add(loc);
        }

        // ── 1. Delivery, OTIF, Book-to-Bill & Backlog ────────────────────────
        int windowDays = (int) Math.max(1, ChronoUnit.DAYS.between(start, end));
        double otifPercent = 0.0;
        long openSales = 0;
        long backordered = 0;
        long dispatched = 0;

        try {
            SalesReportSummaryDTO s = salesResourceClient.getSummary(windowDays);
            if (s != null) {
                otifPercent = s.getOnTimeDeliveryPercent();
                openSales = s.getOpenOrdersCount();
                backordered = s.getBackorderedOrdersCount();
                dispatched = s.getDispatchedCount();
            }
        } catch (Exception ex) {
            log.debug("[KPI] sales summary fallback to salesOrders list: {}", ex.getMessage());
        }

        List<Map<String, Object>> ordersInWindow = new ArrayList<>();
        BigDecimal salesBookings = BigDecimal.ZERO;
        BigDecimal salesBacklog = BigDecimal.ZERO;
        long dispatchedInList = 0;
        long onTimeInList = 0;

        for (Map<String, Object> so : salesOrders) {
            String status = str(so.get("status"));
            LocalDate created = parseDate(so.get("createdAt"));
            BigDecimal totalAmt = bd(so.get("totalAmount"));

            if (created == null || (!created.isBefore(start) && !created.isAfter(end))) {
                ordersInWindow.add(so);
                if (!"CANCELLED".equals(status) && !"REJECTED".equals(status)) {
                    salesBookings = salesBookings.add(totalAmt);
                }
            }
            if (List.of("APPROVED", "CONFIRMED", "ALLOCATED", "IN_FULFILLMENT").contains(status)) {
                salesBacklog = salesBacklog.add(totalAmt);
            }
            if ("DISPATCHED".equals(status) || "DELIVERED".equals(status) || "CLOSED".equals(status)) {
                dispatchedInList++;
                LocalDate promised = parseDate(so.get("promisedDeliveryDate"));
                LocalDate updated = parseDate(so.get("updatedAt"));
                if (promised == null || updated == null || !updated.isAfter(promised)) {
                    onTimeInList++;
                }
            }
        }
        if (otifPercent == 0.0 && dispatchedInList > 0) {
            otifPercent = round1((onTimeInList * 100.0) / dispatchedInList);
        }
        if (dispatched == 0) dispatched = dispatchedInList;
        if (openSales == 0) {
            openSales = salesOrders.stream()
                    .filter(so -> List.of("APPROVED", "CONFIRMED", "ALLOCATED", "IN_FULFILLMENT").contains(str(so.get("status"))))
                    .count();
        }

        // Include Contract backlog / billed / bookings filtered by programCode
        BigDecimal contractBookings = BigDecimal.ZERO;
        BigDecimal contractBacklog = BigDecimal.ZERO;
        BigDecimal contractBilled = BigDecimal.ZERO;
        // A program can carry several contracts: keep all of them (a single map entry lost all but one).
        Map<String, List<Map<String, Object>>> contractsByProgram = new HashMap<>();

        Set<String> matchingContractNums = new HashSet<>();
        for (Map<String, Object> c : contracts) {
            String pCode = str(c.get("programCode"));
            if (progFilter != null && !pCode.equalsIgnoreCase(progFilter)) continue;

            String cNum = str(c.get("contractNumber"));
            if (!cNum.isBlank()) matchingContractNums.add(cNum.toUpperCase());
            contractsByProgram.computeIfAbsent(pCode.toUpperCase(), k -> new ArrayList<>()).add(c);
            LocalDate cDate = parseDate(c.get("startDate"));
            String cCur = str(c.get("currency"));
            if (cDate == null || (!cDate.isBefore(start) && !cDate.isAfter(end))) {
                contractBookings = contractBookings.add(fx.toBase(bd(c.get("totalContractValue")), cCur, cDate, "contract " + cNum));
            }
            if (c.get("evm") instanceof Map<?, ?> evm) {
                contractBacklog = contractBacklog.add(fx.toBase(bd(evm.get("remainingBacklog")), cCur, null, "contract " + cNum));
                contractBilled = contractBilled.add(fx.toBase(bd(evm.get("billedAmount")), cCur, null, "contract " + cNum));
            }
        }

        BigDecimal invoiceBillings = BigDecimal.ZERO;
        for (Map<String, Object> inv : customerInvoices) {
            if ("CANCELLED".equals(str(inv.get("status")))) continue;
            // Milestone invoices (numbered with the milestone's CINV ref) are already counted in contractBilled.
            if (str(inv.get("invoiceNumber")).toUpperCase().startsWith("CINV")) continue;
            if (progFilter != null) {
                String invCtr = str(inv.get("contractNumber")).toUpperCase();
                if (invCtr.isBlank() || !matchingContractNums.contains(invCtr)) continue;
            }
            LocalDate invDate = parseDate(inv.get("invoiceDate"));
            if (invDate == null || (!invDate.isBefore(start) && !invDate.isAfter(end))) {
                invoiceBillings = invoiceBillings.add(fx.toBase(bd(inv.get("totalAmount")), str(inv.get("currency")), invDate,
                        "invoice " + str(inv.get("invoiceNumber"))));
            }
        }

        BigDecimal bookingsValue = progFilter != null
                ? contractBookings
                : salesBookings.add(contractBookings);
        BigDecimal billingsValue = invoiceBillings.compareTo(BigDecimal.ZERO) > 0
                ? invoiceBillings.add(contractBilled)
                : contractBilled;
        if (billingsValue.compareTo(BigDecimal.ZERO) == 0 && dispatched > 0 && progFilter == null) {
            // Fallback to dispatched SO revenue when finance invoices aren't created manually
            for (Map<String, Object> so : ordersInWindow) {
                String st = str(so.get("status"));
                if ("DISPATCHED".equals(st) || "DELIVERED".equals(st) || "CLOSED".equals(st)) {
                    billingsValue = billingsValue.add(bd(so.get("totalAmount")));
                }
            }
        }
        double bookToBill = billingsValue.compareTo(BigDecimal.ZERO) > 0
                ? bookingsValue.divide(billingsValue, 2, RoundingMode.HALF_UP).doubleValue()
                : (bookingsValue.compareTo(BigDecimal.ZERO) > 0 ? 1.0 : 0.0);
        BigDecimal backlogValue = progFilter != null ? contractBacklog : salesBacklog.add(contractBacklog);

        // ── 2. Production, First-Pass Yield, Cost of Poor Quality & MRO Turnaround ─
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> costingOrders = costingSummary.get("orders") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();
        Map<Long, Map<String, Object>> costingByOrderId = new HashMap<>();
        for (Map<String, Object> co : costingOrders) {
            costingByOrderId.put(lng(co.get("orderId")), co);
        }

        long producedUnits = 0;
        long rejectedUnits = 0;
        BigDecimal scrapCost = BigDecimal.ZERO;
        BigDecimal wipValue = BigDecimal.ZERO;
        BigDecimal totalVariance = BigDecimal.ZERO;
        BigDecimal toolingAmort = BigDecimal.ZERO;

        Map<String, List<Map<String, Object>>> ordersByProgram = new HashMap<>();

        for (Map<String, Object> po : productionOrders) {
            String pCode = str(po.get("programCode"));
            String pLine = str(po.get("productionLine"));
            if (progFilter != null && !pCode.equalsIgnoreCase(progFilter)) continue;
            if (plantFilter != null && !pLine.equalsIgnoreCase(plantFilter)) continue;

            LocalDate created = parseDate(po.get("createdAt"));
            if (created != null && (created.isBefore(start) || created.isAfter(end))) {
                // Still count active WIP even if created earlier, only date-filter yield stats
            } else {
                producedUnits += lng(po.get("producedQuantity"));
                rejectedUnits += lng(po.get("rejectedQuantity"));
            }

            Long id = lng(po.get("id"));
            Map<String, Object> costRow = costingByOrderId.get(id);
            if (costRow != null) {
                scrapCost = scrapCost.add(bd(costRow.get("scrapCost")));
                wipValue = wipValue.add(bd(costRow.get("wipValuation")));
                totalVariance = totalVariance.add(bd(costRow.get("costVariance")));
                toolingAmort = toolingAmort.add(bd(costRow.get("toolingAmortizationCost")));
                if (!pCode.isBlank()) {
                    ordersByProgram.computeIfAbsent(pCode.toUpperCase(), k -> new ArrayList<>()).add(costRow);
                }
            }
        }

        // Fallback to reporting_db ProductionFact if production-service had no records or was unreachable
        if (productionOrders.isEmpty()) {
            for (ProductionFact f : productionFactRepository.findAll()) {
                producedUnits += f.getProducedQuantity() != null ? f.getProducedQuantity() : 0;
                rejectedUnits += f.getRejectedQuantity() != null ? f.getRejectedQuantity() : 0;
            }
        }

        double fpyPercent = (producedUnits + rejectedUnits) > 0
                ? round1((producedUnits * 100.0) / (producedUnits + rejectedUnits))
                : 100.0;

        long totalNcrs = ncrs.size();
        long openNcrs = ncrs.stream()
                .filter(n -> !"CLOSED".equals(str(n.get("status"))) && !"DISPOSITIONED".equals(str(n.get("status"))))
                .count();
        long ncrRejectedQty = ncrs.stream()
                .filter(n -> {
                    LocalDate d = parseDate(n.get("createdAt"));
                    return d == null || (!d.isBefore(winStart) && !d.isAfter(winEnd));
                })
                .mapToLong(n -> lng(n.get("quantity")))
                .sum();

        // Rework / non-conformance handling estimate when scrapCost isn't populated directly
        BigDecimal reworkEstimate = BigDecimal.valueOf(openNcrs * 250L + ncrRejectedQty * 45L);
        BigDecimal copq = scrapCost.add(reworkEstimate).setScale(2, RoundingMode.HALF_UP);

        List<WorkOrderFact> wos = workOrderFactRepository.findAll().stream()
                .filter(w -> plantFilter == null || plantFilter.equalsIgnoreCase(str(w.getLocation())))
                .filter(w -> {
                    LocalDate refDate = w.getCompletedAt() != null ? w.getCompletedAt().toLocalDate()
                            : (w.getCreatedAt() != null ? w.getCreatedAt().toLocalDate() : null);
                    return refDate == null || (!refDate.isBefore(winStart) && !refDate.isAfter(winEnd));
                })
                .toList();
        double avgMroDays = wos.stream()
                .filter(w -> w.getDaysToComplete() != null)
                .mapToLong(WorkOrderFact::getDaysToComplete)
                .average()
                .orElse(0.0);
        long completedWos = wos.stream().filter(w -> "COMPLETED".equals(w.getStatus())).count();

        // ── 3. Supplier OTD & Defect PPM Trends ──────────────────────────────
        List<SupplierQualityTrendItem> supplierTrends = new ArrayList<>();
        for (Map<String, Object> s : suppliers) {
            long supId = lng(s.get("id"));
            if (supId <= 0) continue;
            Map<String, Object> sc = kpiClient.getSupplierScorecard(supId);
            if (sc.isEmpty()) continue;

            supplierTrends.add(SupplierQualityTrendItem.builder()
                    .supplierId(supId)
                    .supplierName(str(sc.getOrDefault("supplierName", s.get("name"))))
                    .vendorCode(str(sc.getOrDefault("vendorCode", s.get("vendorCode"))))
                    .totalPosEvaluated((int) lng(sc.get("totalPosEvaluated")))
                    .onTimeDeliveries((int) lng(sc.get("onTimeDeliveries")))
                    .otdPercent(bd(sc.get("otdPercent")))
                    .totalUnitsReceived(lng(sc.get("totalUnitsReceived")))
                    .totalUnitsRejected(lng(sc.get("totalUnitsRejected")))
                    .defectPpm((int) lng(sc.get("defectPpm")))
                    .openScars(lng(sc.get("openScars")))
                    .aslRiskLevel(str(sc.getOrDefault("aslRiskLevel", "LOW")))
                    .aslSuspended(bool(sc.get("aslSuspended")))
                    .build());
        }
        supplierTrends.sort(Comparator.comparingInt(SupplierQualityTrendItem::getDefectPpm).reversed()
                .thenComparing(SupplierQualityTrendItem::getOtdPercent));

        double avgSupOtd = supplierTrends.stream()
                .mapToDouble(t -> t.getOtdPercent().doubleValue())
                .average().orElse(100.0);
        double avgSupPpm = supplierTrends.stream()
                .mapToInt(SupplierQualityTrendItem::getDefectPpm)
                .average().orElse(0.0);
        long atRiskSups = supplierTrends.stream().filter(t -> "AT_RISK".equals(t.getAslRiskLevel())).count();
        long suspendedSups = supplierTrends.stream().filter(SupplierQualityTrendItem::isAslSuspended).count();

        // ── 4. Machine & Skill Utilisation ───────────────────────────────────
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> ganttLanes = gantt.get("machineLanes") instanceof List<?> gl
                ? (List<Map<String, Object>>) gl : List.of();
        Map<Long, Map<String, Object>> laneByMachineId = new HashMap<>();
        for (Map<String, Object> lane : ganttLanes) {
            laneByMachineId.put(lng(lane.get("machineId")), lane);
        }

        List<MachineUtilItem> machineUtils = new ArrayList<>();
        int busyMachines = 0;
        int overdueMachines = 0;

        for (Map<String, Object> m : machines) {
            String loc = str(m.get("location"));
            if (plantFilter != null && !loc.equalsIgnoreCase(plantFilter)) continue;

            Long mId = lng(m.get("id"));
            String occ = str(m.get("occupancy"));
            boolean overdue = bool(m.get("overdue"));
            if ("IN_OPERATION".equals(occ)) busyMachines++;
            if (overdue) overdueMachines++;

            Map<String, Object> lane = laneByMachineId.get(mId);
            double utilPct = lane != null ? dbl(lane.get("utilizationPercent")) : ("IN_OPERATION".equals(occ) ? 100.0 : 0.0);
            int schedMins = lane != null ? (int) lng(lane.get("scheduledMinutes")) : 0;
            int capMins = lane != null ? (int) lng(lane.get("capacityMinutes")) : 480;

            machineUtils.add(MachineUtilItem.builder()
                    .machineId(mId)
                    .machineCode(str(m.get("machineCode")))
                    .machineName(str(m.get("name")))
                    .location(loc)
                    .status(str(m.get("status")))
                    .occupancy(occ)
                    .utilizationPercent(round1(utilPct))
                    .scheduledMinutes(schedMins)
                    .capacityMinutes(capMins)
                    .overdueMaintenance(overdue)
                    .build());
        }
        double avgMachineUtil = machineUtils.stream()
                .mapToDouble(MachineUtilItem::getUtilizationPercent)
                .average().orElse(0.0);

        int activeEmployees = 0;
        int busyEmployees = 0;
        Map<String, int[]> skillCounts = new TreeMap<>(); // [totalCertified, busyNow]

        for (Map<String, Object> emp : employees) {
            if (!"ACTIVE".equals(str(emp.get("status")))) continue;
            activeEmployees++;
            boolean isBusy = "IN_OPERATION".equals(str(emp.get("occupancy")));
            if (isBusy) busyEmployees++;

            if (emp.get("skills") instanceof List<?> skList) {
                for (Object obj : skList) {
                    if (obj instanceof Map<?, ?> sm) {
                        String sName = str(sm.get("skillName"));
                        if (sName.isBlank()) continue;
                        int[] arr = skillCounts.computeIfAbsent(sName, k -> new int[2]);
                        arr[0]++;
                        if (isBusy) arr[1]++;
                    }
                }
            }
        }
        double skillUtilPercent = activeEmployees > 0
                ? round1((busyEmployees * 100.0) / activeEmployees) : 0.0;
        List<SkillUtilItem> skillUtils = skillCounts.entrySet().stream()
                .map(e -> SkillUtilItem.builder()
                        .skillName(e.getKey())
                        .certifiedEmployees(e.getValue()[0])
                        .busyEmployees(e.getValue()[1])
                        .utilizationPercent(e.getValue()[0] > 0 ? round1((e.getValue()[1] * 100.0) / e.getValue()[0]) : 0.0)
                        .build())
                .toList();

        // ── 5. Program Breakdown ─────────────────────────────────────────────
        Set<String> allProgKeys = new TreeSet<>();
        allProgKeys.addAll(contractsByProgram.keySet());
        allProgKeys.addAll(ordersByProgram.keySet());

        List<ProgramKpiItem> programBreakdown = new ArrayList<>();
        for (String pk : allProgKeys) {
            List<Map<String, Object>> progContracts = contractsByProgram.getOrDefault(pk, List.of());
            List<Map<String, Object>> ordList = ordersByProgram.getOrDefault(pk, List.of());

            BigDecimal pWip = BigDecimal.ZERO;
            BigDecimal pAct = BigDecimal.ZERO;
            BigDecimal pVar = BigDecimal.ZERO;
            for (Map<String, Object> o : ordList) {
                pWip = pWip.add(bd(o.get("wipValuation")));
                pAct = pAct.add(bd(o.get("totalActualCost")));
                pVar = pVar.add(bd(o.get("costVariance")));
            }
            BigDecimal cVal = BigDecimal.ZERO;
            BigDecimal bLog = BigDecimal.ZERO;
            BigDecimal sumBcwp = BigDecimal.ZERO, sumBcws = BigDecimal.ZERO, sumAcwp = BigDecimal.ZERO;
            List<String> contractNums = new ArrayList<>();
            for (Map<String, Object> c : progContracts) {
                String cn = str(c.get("contractNumber"));
                String cCur = str(c.get("currency"));
                String what = "contract " + cn;
                cVal = cVal.add(fx.toBase(bd(c.get("totalContractValue")), cCur, null, what));
                if (!cn.isBlank()) contractNums.add(cn);
                if (c.get("evm") instanceof Map<?, ?> evm) {
                    bLog = bLog.add(fx.toBase(bd(evm.get("remainingBacklog")), cCur, null, what));
                    sumBcwp = sumBcwp.add(fx.toBase(bd(evm.get("bcwp")), cCur, null, what));
                    sumBcws = sumBcws.add(fx.toBase(bd(evm.get("bcws")), cCur, null, what));
                    sumAcwp = sumAcwp.add(fx.toBase(bd(evm.get("acwp")), cCur, null, what));
                }
            }
            // Program-level EVM indices roll up from the summed values (same formula as each contract).
            BigDecimal cpi = sumAcwp.signum() > 0 ? sumBcwp.divide(sumAcwp, 3, RoundingMode.HALF_UP) : BigDecimal.ONE;
            BigDecimal spi = sumBcws.signum() > 0 ? sumBcwp.divide(sumBcws, 3, RoundingMode.HALF_UP) : BigDecimal.ONE;

            programBreakdown.add(ProgramKpiItem.builder()
                    .programCode(pk)
                    .contractNumber(contractNums.isEmpty() ? null : String.join(", ", contractNums))
                    .orderCount(ordList.size())
                    .wipValue(pWip.setScale(2, RoundingMode.HALF_UP))
                    .actualCost(pAct.setScale(2, RoundingMode.HALF_UP))
                    .costVariance(pVar.setScale(2, RoundingMode.HALF_UP))
                    .contractValue(cVal.setScale(2, RoundingMode.HALF_UP))
                    .backlogValue(bLog.setScale(2, RoundingMode.HALF_UP))
                    .cpi(cpi)
                    .spi(spi)
                    .build());
        }

        return AerospaceKpiDashboardDTO.builder()
                .fromDate(start)
                .toDate(end)
                .programFilter(progFilter != null ? progFilter : "ALL")
                .plantFilter(plantFilter != null ? plantFilter : "ALL")
                .reportingCurrency(fx.base)
                .currencyWarnings(new ArrayList<>(fx.warnings))
                .availablePrograms(new ArrayList<>(availablePrograms))
                .availablePlants(new ArrayList<>(availablePlants))
                .otifPercent(round1(otifPercent))
                .totalSalesOrders(ordersInWindow.size())
                .openSalesOrders(openSales)
                .backorderedOrders(backordered)
                .dispatchedOrders(dispatched)
                .bookingsValue(bookingsValue.setScale(2, RoundingMode.HALF_UP))
                .billingsValue(billingsValue.setScale(2, RoundingMode.HALF_UP))
                .bookToBillRatio(bookToBill)
                .backlogValue(backlogValue.setScale(2, RoundingMode.HALF_UP))
                .firstPassYieldPercent(fpyPercent)
                .totalProducedUnits(producedUnits)
                .totalRejectedUnits(rejectedUnits)
                .scrapCost(scrapCost.setScale(2, RoundingMode.HALF_UP))
                .reworkEstimateCost(reworkEstimate.setScale(2, RoundingMode.HALF_UP))
                .costOfPoorQuality(copq)
                .toolingAmortizationCost(toolingAmort.setScale(2, RoundingMode.HALF_UP))
                .totalWipValue(wipValue.setScale(2, RoundingMode.HALF_UP))
                .totalCostVariance(totalVariance.setScale(2, RoundingMode.HALF_UP))
                .openNcrsCount(openNcrs)
                .totalNcrsCount(totalNcrs)
                .mroTurnaroundDays(round1(avgMroDays))
                .completedWorkOrdersCount(completedWos)
                .avgSupplierOtdPercent(round1(avgSupOtd))
                .avgSupplierDefectPpm(Math.round(avgSupPpm))
                .atRiskSuppliersCount(atRiskSups)
                .suspendedSuppliersCount(suspendedSups)
                .supplierTrends(supplierTrends)
                .machineUtilizationPercent(round1(avgMachineUtil))
                .totalMachinesCount(machineUtils.size())
                .machinesBusyCount(busyMachines)
                .machinesOverdueMaintCount(overdueMachines)
                .machineUtilisation(machineUtils)
                .skillUtilizationPercent(skillUtilPercent)
                .activeEmployeesCount(activeEmployees)
                .busyEmployeesCount(busyEmployees)
                .skillUtilisation(skillUtils)
                .programBreakdown(programBreakdown)
                .build();
    }

    private String normalizeFilter(String val) {
        if (val == null || val.isBlank() || "ALL".equalsIgnoreCase(val.trim())) return null;
        return val.trim();
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private long lng(Object o) {
        if (o instanceof Number n) return n.longValue();
        try { return o == null ? 0L : Long.parseLong(String.valueOf(o)); } catch (Exception e) { return 0L; }
    }

    private double dbl(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        try { return o == null ? 0.0 : Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return 0.0; }
    }

    private boolean bool(Object o) {
        if (o instanceof Boolean b) return b;
        return o != null && Boolean.parseBoolean(String.valueOf(o));
    }

    private BigDecimal bd(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        try { return new BigDecimal(String.valueOf(o)); } catch (Exception e) { return BigDecimal.ZERO; }
    }

    private LocalDate parseDate(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        if (s.length() >= 10) {
            try { return LocalDate.parse(s.substring(0, 10)); } catch (Exception ignored) {}
        }
        try { return LocalDateTime.parse(s).toLocalDate(); } catch (Exception ignored) {}
        return null;
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    // ── Currency handling ───────────────────────────────────────────────
    static final String DEFAULT_BASE_CURRENCY = "INR";

    /** Base currency of the first active organisation, else the finance default (INR). */
    static String resolveBaseCurrency(List<Map<String, Object>> orgs) {
        if (orgs != null) {
            for (Map<String, Object> o : orgs) {
                Object active = o.get("activeStatus");
                String cur = o.get("baseCurrency") != null ? String.valueOf(o.get("baseCurrency")).trim().toUpperCase() : "";
                if (!cur.isEmpty() && (active == null || Boolean.TRUE.equals(active) || "true".equalsIgnoreCase(String.valueOf(active)))) {
                    return cur;
                }
            }
        }
        return DEFAULT_BASE_CURRENCY;
    }

    /**
     * Converts amounts to the reporting currency with finance's exchange-rate table
     * (1 from = rate to; latest rate effective on/before the document date, inverse pair as fallback).
     * Without a usable rate the amount is left out and a warning is reported — never summed unconverted.
     */
    static final class Fx {
        final String base;
        final List<Map<String, Object>> rates;
        final Set<String> warnings = new LinkedHashSet<>();

        Fx(String base, List<Map<String, Object>> rates) {
            this.base = base;
            this.rates = rates != null ? rates : List.of();
        }

        BigDecimal toBase(BigDecimal amount, String currency, LocalDate asOf, String what) {
            if (amount == null || amount.signum() == 0) return BigDecimal.ZERO;
            String cur = currency == null || currency.isBlank() ? base : currency.trim().toUpperCase();
            if (cur.equals(base)) return amount;
            LocalDate date = asOf != null ? asOf : LocalDate.now();
            BigDecimal direct = rate(cur, base, date);
            if (direct != null) return amount.multiply(direct).setScale(2, RoundingMode.HALF_UP);
            BigDecimal inverse = rate(base, cur, date);
            if (inverse != null && inverse.signum() > 0) return amount.divide(inverse, 2, RoundingMode.HALF_UP);
            warnings.add("No exchange rate " + cur + "->" + base + " on/before " + date + ": " + what + " excluded");
            return BigDecimal.ZERO;
        }

        private BigDecimal rate(String from, String to, LocalDate date) {
            BigDecimal best = null;
            LocalDate bestDate = null;
            for (Map<String, Object> r : rates) {
                if (!from.equalsIgnoreCase(String.valueOf(r.get("fromCurrency"))) || !to.equalsIgnoreCase(String.valueOf(r.get("toCurrency")))) continue;
                LocalDate eff = parseLocalDate(r.get("effectiveDate"));
                if (eff == null || eff.isAfter(date)) continue;
                if (bestDate == null || eff.isAfter(bestDate)) {
                    bestDate = eff;
                    best = r.get("rate") != null ? new BigDecimal(String.valueOf(r.get("rate"))) : null;
                }
            }
            return best;
        }

        @SuppressWarnings("unchecked")
        private static LocalDate parseLocalDate(Object v) {
            if (v == null) return null;
            if (v instanceof List<?> l && l.size() >= 3) {
                return LocalDate.of(((Number) l.get(0)).intValue(), ((Number) l.get(1)).intValue(), ((Number) l.get(2)).intValue());
            }
            try { return LocalDate.parse(String.valueOf(v).substring(0, 10)); } catch (Exception e) { return null; }
        }
    }
}
