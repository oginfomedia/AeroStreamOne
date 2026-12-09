package com.aerospace.production_service.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.time.LocalDateTime;

// Local mirror of qa-service's CalibrationUsabilityDTO.
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class CalibrationUsabilityInfo {
    private String assetTag;
    private boolean usable;
    private String reason;
    private LocalDateTime nextCalibrationDueAt;
}
