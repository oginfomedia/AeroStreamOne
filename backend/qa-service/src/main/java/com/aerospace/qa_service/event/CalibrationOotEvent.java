package com.aerospace.qa_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

// AS9100 §7.1.5.2: when a gauge fails calibration, every lot measured with it since its last
// good calibration is suspect. Published on qa.calibration.oot so inventory-service can
// quarantine those lots behind an NCR (MRB decides re-inspect / use-as-is / scrap).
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
        private String sourceRef; // inspection id or FAI number that used the gauge
    }
}
