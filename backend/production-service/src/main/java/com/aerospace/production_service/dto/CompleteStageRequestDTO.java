package com.aerospace.production_service.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.util.List;

@Data
public class CompleteStageRequestDTO {
    @NotNull
    private Integer quantityGood;
    @NotNull
    private Integer quantityRework;
    @NotNull
    private Integer quantityScrap;
    private String inspectedBy;
    // Optional — the calibrated gauge/CMM used for this inspection.
    private String calibratedToolTag;
    private String remarks;
    private List<StageMeasurementInputDTO> measurements;
    private String riiSignOffToken;
    private String riiRemarks;
}
