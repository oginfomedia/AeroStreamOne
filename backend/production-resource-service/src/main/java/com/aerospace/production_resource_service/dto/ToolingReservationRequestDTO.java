package com.aerospace.production_resource_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ToolingReservationRequestDTO {
    @NotNull(message = "Tooling is required")
    private Long toolingId;

    @NotNull(message = "Reservation start is required")
    private LocalDateTime reservedFrom;

    @NotNull(message = "Reservation end is required")
    private LocalDateTime reservedTo;

    private Long productionOrderId;

    private String createdBy;
}
