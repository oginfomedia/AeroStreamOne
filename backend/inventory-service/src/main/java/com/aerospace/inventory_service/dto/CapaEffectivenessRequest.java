package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CapaEffectivenessRequest {
    @NotNull(message = "Effective flag (true/false) is required")
    private Boolean effective;

    @NotBlank(message = "Effectiveness check notes are required")
    private String notes;
}
