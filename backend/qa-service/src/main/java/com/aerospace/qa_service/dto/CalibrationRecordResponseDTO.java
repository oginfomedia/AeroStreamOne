package com.aerospace.qa_service.dto;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class CalibrationRecordResponseDTO {
    private Long id;
    private Long equipmentId;
    private String assetTag;
    private LocalDateTime calibratedAt;
    private String performedBy;
    private String performedByUsername;
    private String certificateNumber;
    private String result;
    private String remarks;
    private LocalDateTime nextDueAt;
    private String iso17025LabAccreditation;
    private String referenceStandardId;
    private String measurementUncertainty;
    private BigDecimal nominalReference;
    private BigDecimal toleranceLimit;
    private BigDecimal asFoundReading;
    private BigDecimal asLeftReading;
    private Boolean asFoundInTolerance;
    private Boolean asLeftInTolerance;
    private LocalDateTime createdAt;
}
