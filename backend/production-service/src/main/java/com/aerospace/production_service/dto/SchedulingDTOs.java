package com.aerospace.production_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class SchedulingDTOs {

    @Data
    public static class AutoScheduleRequestDTO {
        private List<Long> productionOrderIds; // null/empty = schedule all open orders with pending stages
        private LocalDateTime startAnchor;     // null = now (rounded up cleanly)
        private Boolean respectWorkingHours = true;
        private Integer workDayStartHour = 8;
        private Integer workDayEndHour = 17;
        private Boolean reserveMachines = true;
    }

    @Data
    @Builder
    public static class GanttTaskDTO {
        private Long stageLogId;
        private Long productionOrderId;
        private String poNumber;
        private String productName;
        private String partNumber;
        private String stageName;
        private String operationType;
        private Integer sequenceNumber;
        private String priority;
        private String stageStatus;
        private String scheduleMode; // RESERVED | SCHEDULED | PRELIMINARY
        private LocalDateTime start;
        private LocalDateTime end;
        private int durationMinutes;
        private LocalDateTime orderDueDate;
        private boolean lateFlag;
        private Long machineReservationId;
    }

    @Data
    @Builder
    public static class GanttMachineLaneDTO {
        private Long machineId;
        private String machineCode;
        private String machineName;
        private String machineType;
        private String machineStatus;
        private long scheduledMinutes;
        private long capacityMinutes;
        private double utilizationPercent;
        private List<GanttTaskDTO> tasks;
    }

    @Data
    @Builder
    public static class GanttScheduleResponseDTO {
        private LocalDate windowStart;
        private LocalDate windowEnd;
        private int totalScheduledStages;
        private int lateStagesCount;
        private double peakUtilizationPercent;
        private List<GanttMachineLaneDTO> machineLanes;
        private List<GanttTaskDTO> unassignedTasks;
        private List<String> warnings;
    }
}
