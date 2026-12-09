package com.aerospace.qa_service.dto;

import lombok.*;

import java.time.LocalDateTime;

// Answer to "may this gauge/tool be used for a measurement right now?" — same rules as
// CalibrationService.assertUsableForMeasurement, but returned as data (always 200) so
// other services (production-service's eDHR stage sign-off) can read the verdict and
// the reason without parsing error bodies.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CalibrationUsabilityDTO {
    private String assetTag;
    private boolean usable;
    private String reason;                       // null when usable
    private LocalDateTime nextCalibrationDueAt;  // null if unknown tag / never calibrated
}
