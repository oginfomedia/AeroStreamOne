package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class EcnCreateRequestDTO {
    @NotNull(message = "Part ID is required")
    private Long partId;

    @NotBlank(message = "Proposed revision is required")
    @Size(max = 20)
    private String proposedRevision;

    @Size(max = 100)
    private String proposedDrawingNumber;

    @Size(max = 255)
    private String proposedSpecification;

    private String changeType; // REVISION_UPGRADE | BOM_CHANGE | ROUTING_CHANGE | SPEC_CHANGE | ALTERNATE_CHANGE

    @NotBlank(message = "Change reason is required")
    @Size(max = 2000)
    private String changeReason;

    private boolean customerMrbRequired;
    private String customerConcessionRef;
    private LocalDate cutoverDate;
}