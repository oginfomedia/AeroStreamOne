package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class BomLineRequestDTO {
    @NotNull(message = "Line number is required")
    @Min(1)
    private Integer lineNumber;

    @NotNull(message = "Component part ID is required")
    private Long componentPartId;

    @NotNull(message = "Quantity per assembly is required")
    @DecimalMin(value = "0.0001", message = "Quantity must be greater than zero")
    private BigDecimal quantityPer;

    private String uom;

    @DecimalMin("0.00")
    @DecimalMax("99.99")
    private BigDecimal scrapFactorPercent;

    @DecimalMin("0.01")
    @DecimalMax("100.00")
    private BigDecimal yieldPercent;

    private Boolean phantom;
    private String referenceDesignator;
    private String notes;
}