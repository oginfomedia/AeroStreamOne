package com.aerospace.production_service.service.impl;

import com.aerospace.production_service.client.ProductionResourceClient;
import com.aerospace.production_service.client.dto.MachineInfo;
import com.aerospace.production_service.dto.SchedulingDTOs.*;
import com.aerospace.production_service.entity.*;
import com.aerospace.production_service.exception.ResourceNotFoundException;
import com.aerospace.production_service.repository.ProductionOrderRepository;
import com.aerospace.production_service.repository.ProductionStageLogRepository;
import com.aerospace.production_service.repository.RoutingOperationRepository;
import com.aerospace.production_service.service.SchedulingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SchedulingServiceImpl implements SchedulingService {

    private static final int DEFAULT_PROD_DURATION_MIN = 30;
    private static final int DEFAULT_QA_DURATION_MIN = 15;

    private final ProductionOrderRepository orderRepository;
    private final ProductionStageLogRepository stageLogRepository;
    private final RoutingOperationRepository routingOperationRepository;
    private final ProductionResourceClient resourceClient;

    @Override
    @Transactional
    public GanttScheduleResponseDTO autoSchedule(AutoScheduleRequestDTO request, String actor) {
        AutoScheduleRequestDTO req = request != null ? request : new AutoScheduleRequestDTO();
        boolean respectHours = req.getRespectWorkingHours() == null || req.getRespectWorkingHours();
        int startHour = req.getWorkDayStartHour() != null ? Math.max(0, Math.min(23, req.getWorkDayStartHour())) : 8;
        int endHour = req.getWorkDayEndHour() != null ? Math.max(startHour + 1, Math.min(24, req.getWorkDayEndHour())) : 17;
        boolean reserveMachines = req.getReserveMachines() == null || req.getReserveMachines();

        LocalDateTime anchor = req.getStartAnchor() != null
                ? req.getStartAnchor()
                : LocalDateTime.now().plusMinutes(15).withSecond(0).withNano(0);

        List<String> warnings = new ArrayList<>();
        List<MachineInfo> activeMachines = fetchActiveMachines(warnings);
        Map<Long, MachineInfo> machinesById = activeMachines.stream()
                .collect(Collectors.toMap(MachineInfo::getId, Function.identity()));

        // Fetch existing external ACTIVE reservations (that we're not about to replace)
        Map<Long, List<TimeWindow>> busyByMachine = new HashMap<>();
        Set<Long> replaceableReservationIds = new HashSet<>();

        List<ProductionOrder> targetOrders = selectTargetOrders(req.getProductionOrderIds());
        for (ProductionOrder po : targetOrders) {
            if (po.getStageLogs() == null) continue;
            for (ProductionStageLog stage : po.getStageLogs()) {
                if (stage.getStatus() == ProductionStageLog.StageStatus.PENDING && stage.getMachineReservationId() != null) {
                    replaceableReservationIds.add(stage.getMachineReservationId());
                }
            }
        }

        // Previous auto-reservations of the re-scheduled stages are replaced regardless of reserveMachines
        // (each stage drops its old reservation id below). They are excluded from the busy map now and only
        // cancelled once this transaction commits; reservations created by this run are cancelled again
        // if it rolls back (e.g. a concurrent schedule wins the optimistic lock) — no orphan reservations.
        List<Long> createdReservationIds = new ArrayList<>();
        reconcileReservationsOnCompletion(new ArrayList<>(replaceableReservationIds), createdReservationIds);

        try {
            for (Map<String, Object> r : resourceClient.getActiveMachineReservations()) {
                Long resId = r.get("id") instanceof Number n ? n.longValue() : null;
                if (resId != null && replaceableReservationIds.contains(resId)) continue;
                Long mId = r.get("machineId") instanceof Number n ? n.longValue() : null;
                LocalDateTime from = parseIsoDateTime(r.get("reservedFrom"));
                LocalDateTime to = parseIsoDateTime(r.get("reservedTo"));
                if (mId != null && from != null && to != null && to.isAfter(from)) {
                    busyByMachine.computeIfAbsent(mId, k -> new ArrayList<>()).add(new TimeWindow(from, to));
                }
            }
        } catch (Exception ex) {
            warnings.add("Existing reservations check partial (" + ex.getMessage() + ")");
        }

        // Also seed IN_PROGRESS stages as locked capacity windows
        for (ProductionOrder po : orderRepository.findAll()) {
            if (po.getStageLogs() == null) continue;
            for (ProductionStageLog st : po.getStageLogs()) {
                if (st.getStatus() == ProductionStageLog.StageStatus.IN_PROGRESS && st.getMachineId() != null) {
                    LocalDateTime s = st.getStartedAt() != null ? st.getStartedAt() : anchor;
                    int dur = st.getDurationMinutes() != null && st.getDurationMinutes() > 0 ? st.getDurationMinutes() : DEFAULT_PROD_DURATION_MIN;
                    LocalDateTime e = st.getScheduledEnd() != null && st.getScheduledEnd().isAfter(s)
                            ? st.getScheduledEnd() : s.plusMinutes(dur);
                    busyByMachine.computeIfAbsent(st.getMachineId(), k -> new ArrayList<>()).add(new TimeWindow(s, e));
                }
            }
        }

        // Sort orders: Priority DESC, then Earliest Due Date ASC
        targetOrders.sort(Comparator
                .comparingInt((ProductionOrder o) -> priorityRank(o.getPriority())).reversed()
                .thenComparing(o -> o.getPlannedEndDate() != null ? o.getPlannedEndDate() : LocalDateTime.MAX)
                .thenComparing(ProductionOrder::getId));

        for (ProductionOrder order : targetOrders) {
            if (order.getStageLogs() == null || order.getStageLogs().isEmpty()) {
                if (order.getStatus() == ProductionOrderStatus.PLANNED || order.getStatus() == ProductionOrderStatus.RELEASED) {
                    warnings.add(order.getPoNumber() + " (" + order.getStatus()
                            + ") has no expanded stages yet — Start Production first to finite-schedule its operations.");
                }
                continue;
            }

            // Group pending stages by ProductionMaterial (or null for Final Assembly) ordered by sequenceNumber
            Map<Long, List<ProductionStageLog>> stagesByMaterial = new LinkedHashMap<>();
            List<ProductionStageLog> sorted = order.getStageLogs().stream()
                    .filter(s -> s.getStatus() == ProductionStageLog.StageStatus.PENDING)
                    .sorted(Comparator
                            .comparing((ProductionStageLog s) -> s.getProductionMaterial() != null ? s.getProductionMaterial().getId() : Long.MAX_VALUE)
                            .thenComparing(s -> s.getSequenceNumber() != null ? s.getSequenceNumber() : Integer.MAX_VALUE)
                            .thenComparing(ProductionStageLog::getId))
                    .toList();

            for (ProductionStageLog s : sorted) {
                Long key = s.getProductionMaterial() != null ? s.getProductionMaterial().getId() : -1L;
                stagesByMaterial.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
            }

            LocalDateTime maxMaterialEnd = anchor;
            int remainingQty = Math.max(1, (order.getPlannedQuantity() != null ? order.getPlannedQuantity() : 1)
                    - (order.getProducedQuantity() != null ? order.getProducedQuantity() : 0));

            for (Map.Entry<Long, List<ProductionStageLog>> entry : stagesByMaterial.entrySet()) {
                LocalDateTime chainCursor = entry.getKey() == -1L ? maxMaterialEnd : anchor;

                for (ProductionStageLog stage : entry.getValue()) {
                    RoutingOperation op = stage.getRoutingOperationId() != null
                            ? routingOperationRepository.findById(stage.getRoutingOperationId()).orElse(null)
                            : null;

                    int perUnit = op != null && op.getExpectedDurationMinutes() != null && op.getExpectedDurationMinutes() > 0
                            ? op.getExpectedDurationMinutes()
                            : (stage.getOperationType() == OperationType.QA_INSPECTION ? DEFAULT_QA_DURATION_MIN : DEFAULT_PROD_DURATION_MIN);
                    int durMinutes = Math.max(5, stage.getOperationType() == OperationType.QA_INSPECTION
                            ? perUnit : perUnit * remainingQty);

                    MachineInfo chosenMachine = resolveMachine(stage, op, machinesById, activeMachines);
                    TimeWindow slot;
                    Long reservationId = null;

                    if (chosenMachine != null) {
                        slot = findEarliestSlot(
                                chainCursor, durMinutes,
                                busyByMachine.computeIfAbsent(chosenMachine.getId(), k -> new ArrayList<>()),
                                respectHours, startHour, endHour);
                        busyByMachine.get(chosenMachine.getId()).add(slot);

                        if (reserveMachines) {
                            try {
                                reservationId = resourceClient.createMachineReservation(
                                        chosenMachine.getId(), slot.start, slot.end, order.getId(), actor);
                                if (reservationId != null) createdReservationIds.add(reservationId);
                            } catch (Exception ex) {
                                warnings.add("Could not reserve " + chosenMachine.getMachineCode()
                                        + " for " + order.getPoNumber() + ": " + ex.getMessage());
                            }
                        }
                        stage.setScheduledMachineId(chosenMachine.getId());
                        stage.setScheduledMachineCode(chosenMachine.getMachineCode());
                    } else {
                        LocalDateTime s = respectHours ? snapToWorkingHours(chainCursor, durMinutes, startHour, endHour) : chainCursor;
                        slot = new TimeWindow(s, s.plusMinutes(durMinutes));
                        stage.setScheduledMachineId(null);
                        stage.setScheduledMachineCode(null);
                    }

                    stage.setScheduledStart(slot.start);
                    stage.setScheduledEnd(slot.end);
                    stage.setDurationMinutes(durMinutes);
                    stage.setMachineReservationId(reservationId);
                    stageLogRepository.save(stage);

                    chainCursor = slot.end;
                    if (entry.getKey() != -1L && slot.end.isAfter(maxMaterialEnd)) {
                        maxMaterialEnd = slot.end;
                    }
                }
            }
        }

        GanttScheduleResponseDTO response = getGanttSchedule(LocalDate.now(), LocalDate.now().plusDays(13));
        if (!warnings.isEmpty()) {
            response.setWarnings(warnings);
        }
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public GanttScheduleResponseDTO getGanttSchedule(LocalDate from, LocalDate to) {
        LocalDate windowStart = from != null ? from : LocalDate.now();
        LocalDate windowEnd = to != null && !to.isBefore(windowStart) ? to : windowStart.plusDays(13);
        LocalDateTime winStartDt = windowStart.atStartOfDay();
        LocalDateTime winEndDt = windowEnd.plusDays(1).atStartOfDay();

        List<String> warnings = new ArrayList<>();
        List<MachineInfo> activeMachines = fetchActiveMachines(warnings);

        // Compute working-day capacity across window (9h/day, Mon-Sat)
        long workingDays = 0;
        for (LocalDate d = windowStart; !d.isAfter(windowEnd); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SUNDAY) workingDays++;
        }
        long capacityMinutesPerMachine = Math.max(1, workingDays) * 9L * 60L;

        Map<Long, List<GanttTaskDTO>> tasksByMachine = new LinkedHashMap<>();
        for (MachineInfo m : activeMachines) {
            tasksByMachine.put(m.getId(), new ArrayList<>());
        }
        List<GanttTaskDTO> unassigned = new ArrayList<>();
        int totalStages = 0;
        int lateCount = 0;

        for (ProductionOrder order : orderRepository.findAll()) {
            if (order.getStatus() == ProductionOrderStatus.COMPLETED || order.getStatus() == ProductionOrderStatus.CANCELLED) {
                continue;
            }
            if (order.getStageLogs() == null) continue;
            for (ProductionStageLog st : order.getStageLogs()) {
                if (st.getScheduledStart() == null || st.getScheduledEnd() == null) continue;
                if (st.getScheduledEnd().isBefore(winStartDt) || st.getScheduledStart().isAfter(winEndDt)) continue;

                boolean late = order.getPlannedEndDate() != null && st.getScheduledEnd().isAfter(order.getPlannedEndDate());
                if (late) lateCount++;
                totalStages++;

                int dur = st.getDurationMinutes() != null ? st.getDurationMinutes()
                        : (int) Math.max(1, Duration.between(st.getScheduledStart(), st.getScheduledEnd()).toMinutes());

                String mode = st.getMachineReservationId() != null ? "RESERVED" : "SCHEDULED";
                GanttTaskDTO task = GanttTaskDTO.builder()
                        .stageLogId(st.getId())
                        .productionOrderId(order.getId())
                        .poNumber(order.getPoNumber())
                        .productName(order.getProductName())
                        .partNumber(st.getProductionMaterial() != null ? st.getProductionMaterial().getPartNumber() : order.getProductCode())
                        .stageName(st.getStageName())
                        .operationType(st.getOperationType() != null ? st.getOperationType().name() : "PRODUCTION")
                        .sequenceNumber(st.getSequenceNumber())
                        .priority(order.getPriority() != null ? order.getPriority().name() : "MEDIUM")
                        .stageStatus(st.getStatus().name())
                        .scheduleMode(mode)
                        .start(st.getScheduledStart())
                        .end(st.getScheduledEnd())
                        .durationMinutes(dur)
                        .orderDueDate(order.getPlannedEndDate())
                        .lateFlag(late)
                        .machineReservationId(st.getMachineReservationId())
                        .build();

                Long machineKey = st.getScheduledMachineId() != null ? st.getScheduledMachineId() : st.getMachineId();
                if (machineKey != null && tasksByMachine.containsKey(machineKey)) {
                    tasksByMachine.get(machineKey).add(task);
                } else {
                    unassigned.add(task);
                }
            }
        }

        List<GanttMachineLaneDTO> lanes = new ArrayList<>();
        double peakUtil = 0.0;

        for (MachineInfo m : activeMachines) {
            List<GanttTaskDTO> laneTasks = tasksByMachine.getOrDefault(m.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(GanttTaskDTO::getStart))
                    .toList();
            long scheduledMin = 0;
            for (GanttTaskDTO t : laneTasks) {
                LocalDateTime clippedStart = t.getStart().isBefore(winStartDt) ? winStartDt : t.getStart();
                LocalDateTime clippedEnd = t.getEnd().isAfter(winEndDt) ? winEndDt : t.getEnd();
                if (clippedEnd.isAfter(clippedStart)) {
                    scheduledMin += Duration.between(clippedStart, clippedEnd).toMinutes();
                }
            }
            double util = Math.min(200.0, Math.round((scheduledMin * 1000.0) / capacityMinutesPerMachine) / 10.0);
            if (util > peakUtil) peakUtil = util;

            lanes.add(GanttMachineLaneDTO.builder()
                    .machineId(m.getId())
                    .machineCode(m.getMachineCode())
                    .machineName(m.getName() != null ? m.getName() : m.getMachineCode())
                    .machineType(m.getMachineType())
                    .machineStatus(m.getStatus())
                    .scheduledMinutes(scheduledMin)
                    .capacityMinutes(capacityMinutesPerMachine)
                    .utilizationPercent(util)
                    .tasks(laneTasks)
                    .build());
        }

        return GanttScheduleResponseDTO.builder()
                .windowStart(windowStart)
                .windowEnd(windowEnd)
                .totalScheduledStages(totalStages)
                .lateStagesCount(lateCount)
                .peakUtilizationPercent(peakUtil)
                .machineLanes(lanes)
                .unassignedTasks(unassigned.stream().sorted(Comparator.comparing(GanttTaskDTO::getStart)).toList())
                .warnings(warnings)
                .build();
    }

    @Override
    @Transactional
    public void clearOrderSchedule(Long orderId) {
        ProductionOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Production order not found: " + orderId));
        if (order.getStageLogs() == null) return;
        List<Long> toCancel = new ArrayList<>();
        for (ProductionStageLog st : order.getStageLogs()) {
            if (st.getMachineReservationId() != null) {
                toCancel.add(st.getMachineReservationId()); // cancelled after commit
                st.setMachineReservationId(null);
            }
            st.setScheduledStart(null);
            st.setScheduledEnd(null);
            st.setScheduledMachineId(null);
            st.setScheduledMachineCode(null);
            st.setDurationMinutes(null);
            stageLogRepository.save(st);
        }
        reconcileReservationsOnCompletion(toCancel, List.of());
    }

    private List<ProductionOrder> selectTargetOrders(List<Long> ids) {
        if (ids != null && !ids.isEmpty()) {
            return orderRepository.findAllById(ids).stream()
                    .filter(o -> o.getStatus() != ProductionOrderStatus.COMPLETED
                            && o.getStatus() != ProductionOrderStatus.CANCELLED)
                    .collect(Collectors.toCollection(ArrayList::new));
        }
        return orderRepository.findAll().stream()
                .filter(o -> o.getStatus() != ProductionOrderStatus.COMPLETED
                        && o.getStatus() != ProductionOrderStatus.CANCELLED)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private List<MachineInfo> fetchActiveMachines(List<String> warnings) {
        try {
            return resourceClient.getAllMachines().stream()
                    .filter(m -> "ACTIVE".equalsIgnoreCase(m.getStatus()))
                    .sorted(Comparator.comparing(MachineInfo::getMachineCode, Comparator.nullsLast(String::compareTo)))
                    .toList();
        } catch (Exception ex) {
            warnings.add("Machines registry unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    private static MachineInfo resolveMachine(ProductionStageLog stage, RoutingOperation op,
                                              Map<Long, MachineInfo> byId, List<MachineInfo> allActive) {
        if (op != null && op.getPreferredMachineId() != null && byId.containsKey(op.getPreferredMachineId())) {
            return byId.get(op.getPreferredMachineId());
        }
        if (stage.getOperationType() == OperationType.QA_INSPECTION) {
            return null; // QA inspection steps without an explicitly preferred machine don't occupy machining centres
        }
        if (op != null && op.getWorkstation() != null && !op.getWorkstation().isBlank()) {
            String ws = op.getWorkstation().trim().toLowerCase();
            for (MachineInfo m : allActive) {
                if ((m.getMachineType() != null && m.getMachineType().toLowerCase().contains(ws))
                        || (m.getMachineCode() != null && m.getMachineCode().toLowerCase().contains(ws))
                        || (m.getName() != null && m.getName().toLowerCase().contains(ws))) {
                    return m;
                }
            }
        }
        return allActive.isEmpty() ? null : allActive.get(0);
    }

    private static TimeWindow findEarliestSlot(LocalDateTime earliest, int durationMinutes, List<TimeWindow> busy,
                                             boolean respectHours, int startHour, int endHour) {
        busy.sort(Comparator.comparing(w -> w.start));
        LocalDateTime candStart = respectHours ? snapToWorkingHours(earliest, durationMinutes, startHour, endHour) : earliest;
        LocalDateTime candEnd = candStart.plusMinutes(durationMinutes);

        boolean moved = true;
        int guard = 0;
        while (moved && guard++ < 500) {
            moved = false;
            for (TimeWindow w : busy) {
                if (candStart.isBefore(w.end) && candEnd.isAfter(w.start)) {
                    candStart = respectHours ? snapToWorkingHours(w.end, durationMinutes, startHour, endHour) : w.end;
                    candEnd = candStart.plusMinutes(durationMinutes);
                    moved = true;
                    break;
                }
            }
        }
        return new TimeWindow(candStart, candEnd);
    }

    private static LocalDateTime snapToWorkingHours(LocalDateTime dt, int durationMinutes, int startHour, int endHour) {
        int shiftMinutes = (endHour - startHour) * 60;
        LocalDateTime cursor = dt;
        for (int i = 0; i < 60; i++) {
            if (cursor.getDayOfWeek() == DayOfWeek.SUNDAY) {
                cursor = cursor.toLocalDate().plusDays(1).atTime(startHour, 0);
                continue;
            }
            LocalDateTime dayStart = cursor.toLocalDate().atTime(startHour, 0);
            LocalDateTime dayEnd = endHour == 24
                    ? cursor.toLocalDate().plusDays(1).atStartOfDay()
                    : cursor.toLocalDate().atTime(endHour, 0);
            if (cursor.isBefore(dayStart)) {
                cursor = dayStart;
            }
            if (!cursor.isBefore(dayEnd)) {
                cursor = cursor.toLocalDate().plusDays(1).atTime(startHour, 0);
                continue;
            }
            if (durationMinutes <= shiftMinutes && cursor.plusMinutes(durationMinutes).isAfter(dayEnd)) {
                cursor = cursor.toLocalDate().plusDays(1).atTime(startHour, 0);
                continue;
            }
            return cursor;
        }
        return dt;
    }

    private static int priorityRank(ProductionPriority p) {
        if (p == null) return 2;
        return switch (p) {
            case URGENT -> 4;
            case HIGH -> 3;
            case MEDIUM -> 2;
            case LOW -> 1;
        };
    }

    private static LocalDateTime parseIsoDateTime(Object o) {
        if (o == null) return null;
        try {
            return LocalDateTime.parse(String.valueOf(o));
        } catch (Exception ex) {
            return null;
        }
    }

    private static class TimeWindow {
        final LocalDateTime start;
        final LocalDateTime end;
        TimeWindow(LocalDateTime s, LocalDateTime e) { this.start = s; this.end = e; }
    }

    /**
     * Keeps remote machine reservations consistent with this transaction's outcome:
     * after commit cancel {@code cancelOnCommit}; after rollback cancel {@code cancelOnRollback}.
     * Without an active transaction the commit-side cancellations run immediately.
     */
    private void reconcileReservationsOnCompletion(List<Long> cancelOnCommit, List<Long> cancelOnRollback) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            cancelOnCommit.forEach(this::cancelQuietly);
            cancelOnCommit.clear();
            return;
        }
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            cancelOnCommit.forEach(SchedulingServiceImpl.this::cancelQuietly);
                        } else if (status == STATUS_ROLLED_BACK) {
                            cancelOnRollback.forEach(SchedulingServiceImpl.this::cancelQuietly);
                        }
                    }
                });
    }

    private void cancelQuietly(Long reservationId) {
        try {
            resourceClient.cancelMachineReservation(reservationId);
        } catch (Exception ex) {
            log.warn("[SCHEDULER] Could not cancel machine reservation {}: {}", reservationId, ex.getMessage());
        }
    }
}
