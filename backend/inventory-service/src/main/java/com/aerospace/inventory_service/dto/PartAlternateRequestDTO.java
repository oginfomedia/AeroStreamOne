package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PartAlternateRequestDTO {
    @NotNull(message = "Alternate part ID is required")
    private Long alternatePartId;
    private String alternateType; // SUBSTITUTE | ALTERNATE | PMA | TSO
    @Min(1)
    private Integer priority;
    @Size(max = 120)
    private String approvalRef;
    @Size(max = 500)
    private String notes;
}