package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CapaOpenRequest {
    @NotNull(message = "CAPA type is required")
    private String capaType; // CORRECTIVE, PREVENTIVE, BOTH
    @Size(max = 250, message = "Title must be at most 250 characters")
    private String title;
    private String sourceType; // NCR, STANDALONE, AUDIT_FINDING
    private String sourceRef;
    private Long auditFindingId;
    private String ownerName;
    private LocalDateTime targetCloseDate;
    private LocalDateTime effectivenessDueDate;
    private String remarks;
    private String createdBy; // filled in by CapaController from the JWT
}
