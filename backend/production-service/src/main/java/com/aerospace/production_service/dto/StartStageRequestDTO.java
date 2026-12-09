package com.aerospace.production_service.dto;

import lombok.Data;

@Data
public class StartStageRequestDTO {
    private Long machineId;
    private Long employeeId;
    private String operatorName; // optional — server fills it from the employee's name if left blank
    // eDHR: asset tag of the calibrated gauge/instrument used on this operation (qa-service
    // Equipment.assetTag), if any. Optional — not every operation uses a measuring tool.
    private String calibratedToolTag;
}
