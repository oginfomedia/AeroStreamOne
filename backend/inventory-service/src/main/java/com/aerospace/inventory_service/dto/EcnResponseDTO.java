package com.aerospace.inventory_service.dto;

import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class EcnResponseDTO {
    private Long id;
    private String ecoNumber;
    private Long partId;
    private String partSkuCode;
    private String partName;
    private String currentRevision;
    private String proposedRevision;
    private String proposedDrawingNumber;
    private String proposedSpecification;
    private String changeType;
    private String changeReason;
    private EcnImpactSummaryDTO impactSummary;
    private String status;

    private String engApprovedBy;
    private LocalDateTime engApprovedAt;
    private String engRemarks;

    private String qaApprovedBy;
    private LocalDateTime qaApprovedAt;
    private String qaRemarks;

    private boolean customerMrbRequired;
    private String customerConcessionRef;
    private String mrbApprovedBy;
    private LocalDateTime mrbApprovedAt;
    private String mrbRemarks;

    private LocalDate cutoverDate;
    private String implementedBy;
    private LocalDateTime implementedAt;
    private String triggeredFaiNumber;
    private String cutoverNotes;
    private String rejectionReason;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}