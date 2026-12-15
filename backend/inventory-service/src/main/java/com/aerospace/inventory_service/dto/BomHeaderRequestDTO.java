package com.aerospace.inventory_service.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class BomHeaderRequestDTO {
    @NotNull(message = "Parent part ID is required")
    private Long parentPartId;
    private String bomType;     // EBOM | MBOM
    private String bomRevision; // default "A"
    private String status;      // DRAFT | ACTIVE | OBSOLETE
    private LocalDate effectiveFrom;
    private String notes;

    @NotEmpty(message = "At least one BOM component line is required")
    @Valid
    private List<BomLineRequestDTO> lines;
}