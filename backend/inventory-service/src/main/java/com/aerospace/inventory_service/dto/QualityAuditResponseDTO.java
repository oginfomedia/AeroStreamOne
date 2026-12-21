package com.aerospace.inventory_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class QualityAuditResponseDTO {
    private Long id;
    private String auditNumber;
    private String auditType;
    private String title;
    private String standardClauses;
    private String departmentOrScope;
    private String leadAuditor;
    private String auditeeContact;
    private LocalDateTime plannedDate;
    private LocalDateTime actualDate;
    private String status;
    private String summaryNotes;
    private String createdBy;
    private LocalDateTime createdAt;
    private List<AuditFindingResponseDTO> findings;
}
