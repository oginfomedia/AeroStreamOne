package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AuditFindingRequestDTO {
    @NotBlank(message = "AS9100 / standard clause is required")
    private String clauseRef;

    @NotBlank(message = "Severity is required")
    private String severity; // MAJOR_NC, MINOR_NC, OFI, OBSERVATION

    @NotBlank(message = "Description is required")
    private String description;

    private String objectiveEvidence;
}
