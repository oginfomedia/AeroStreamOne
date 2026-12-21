package com.aerospace.inventory_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AuditFindingResponseDTO {
    private Long id;
    private Long auditId;
    private String findingNumber;
    private String clauseRef;
    private String severity;
    private String description;
    private String objectiveEvidence;
    private String status;
    private Long linkedCapaId;
    private String linkedCapaNumber;
    private String verifiedBy;
    private LocalDateTime verifiedAt;
    private String verificationNotes;
    private LocalDateTime createdAt;
}
