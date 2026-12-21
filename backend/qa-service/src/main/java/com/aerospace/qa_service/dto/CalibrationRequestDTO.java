package com.aerospace.qa_service.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// What's submitted when recording a calibration event against an existing equipment item
@Data
public class CalibrationRequestDTO {

    private LocalDateTime calibratedAt; // defaults to now() if omitted

    private String performedBy;
    private String performedByUsername; // filled in by CalibrationController from the JWT; whatever the browser sends is overwritten
    private String certificateNumber;

    @NotNull(message = "Result is required")
    private String result; // PASS, FAIL, ADJUSTED

    @NotBlank(message = "Remarks are mandatory for aerospace traceability")
    private String remarks;

    // Step 3C: ISO 17025 traceability + As-Found / As-Left readings
    private String iso17025LabAccreditation;
    private String referenceStandardId;
    private String measurementUncertainty;
    private BigDecimal nominalReference;
    @DecimalMin(value = "0.0001", message = "Tolerance limit must be positive")
    private BigDecimal toleranceLimit;
    private BigDecimal asFoundReading;
    private BigDecimal asLeftReading;
}
