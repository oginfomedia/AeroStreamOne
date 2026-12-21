package com.aerospace.production_resource_service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ToolingRequestDTO {
    @NotBlank(message = "Name is required")
    private String name;

    @NotNull(message = "Tooling type is required")
    private String toolingType; // CUTTING_TOOL, FIXTURE, JIG, MEASURING_EQUIPMENT, OTHER

    private String location;
    private String status; // ACTIVE, WORN, RETIRED — ignored on create, always forced ACTIVE
    @Min(value = 1, message = "maxShotLimit must be at least 1")
    private Integer maxShotLimit;
    @Min(value = 0, message = "maxRegrindLimit cannot be negative")
    private Integer maxRegrindLimit;
    private BigDecimal purchaseCost;
    private Integer amortizationUnits;
}
