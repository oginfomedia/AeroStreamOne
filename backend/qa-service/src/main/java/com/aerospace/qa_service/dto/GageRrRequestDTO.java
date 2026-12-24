package com.aerospace.qa_service.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class GageRrRequestDTO {
    @NotBlank(message = "Part characteristic is required")
    private String partCharacteristic;

    @NotNull(message = "Tolerance width is required")
    @DecimalMin(value = "0.0001", message = "Tolerance width must be greater than 0")
    private BigDecimal toleranceWidth;

    @Min(1)
    private Integer numOperators = 3;

    @Min(1)
    private Integer numParts = 10;

    @Min(1)
    private Integer numTrials = 2;

    @NotNull(message = "Repeatability (EV) is required")
    @DecimalMin(value = "0.0", message = "EV cannot be negative")
    private BigDecimal repeatabilityEv;

    @NotNull(message = "Reproducibility (AV) is required")
    @DecimalMin(value = "0.0", message = "AV cannot be negative")
    private BigDecimal reproducibilityAv;

    @DecimalMin(value = "0.0", message = "Part variation (PV) cannot be negative")
    private BigDecimal partVariationPv;
    private String remarks;
}
