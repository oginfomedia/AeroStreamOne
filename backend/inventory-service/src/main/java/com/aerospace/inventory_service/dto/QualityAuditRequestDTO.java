package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class QualityAuditRequestDTO {
    @NotBlank(message = "Audit type is required")
    private String auditType; // INTERNAL_AS9100, CUSTOMER, NADCAP, SUPPLIER

    @NotBlank(message = "Title is required")
    private String title;

    private String standardClauses;
    private String departmentOrScope;

    @NotBlank(message = "Lead auditor is required")
    private String leadAuditor;

    private String auditeeContact;

    @NotNull(message = "Planned date is required")
    private LocalDateTime plannedDate;

    private String summaryNotes;
}
