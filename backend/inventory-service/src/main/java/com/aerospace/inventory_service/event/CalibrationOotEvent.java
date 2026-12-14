package com.aerospace.inventory_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

// Mirrors qa-service CalibrationOotEvent — topic qa.calibration.oot.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CalibrationOotEvent {
    private String assetTag;
    private String equipmentName;
    private Long failedCalibrationId;
    private LocalDateTime failedCalibratedAt;
    private LocalDateTime windowStart;
    private String remarks;
    private List<AffectedLot> affectedLots;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AffectedLot {
        private Long partId;
        private String partName;
        private String batchNumber;
        private String sourceRef;
    }
}
