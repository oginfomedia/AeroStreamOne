package com.aerospace.inventory_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class CapaResponse {
    private Long id;
    private String capaNumber;
    private Long ncrId;
    private String ncrNumber;
    private String ncrPartName;
    private String ncrBatchNumber;
    private String title;
    private String sourceType;
    private String sourceRef;
    private Long auditFindingId;
    private String capaType;
    private String status;
    private String rootCause;
    private String correctiveAction;
    private String preventiveAction;
    private LocalDateTime targetCloseDate;
    private String ownerName;
    private String verificationRemarks;
    private String verifiedBy;
    private String verifiedByUsername;
    private String closureSignatureHash;
    private Integer signatureVersion;          // 1 = legacy (typed name, unverifiable), 2 = JWT-signed
    private Boolean legacyUnverifiedSigner;    // true when signatureVersion == 1
    private Boolean closureSignatureValid;     // set only by verify-signature; null = nothing to verify
    private LocalDateTime verifiedAt;
    private LocalDateTime closedAt;
    private LocalDateTime effectivenessDueDate;
    private String effectivenessStatus;
    private String effectivenessNotes;
    private String effectivenessCheckedBy;
    private LocalDateTime effectivenessCheckedAt;
    private String createdBy;
    private LocalDateTime createdAt;
    private List<CapaHistoryDTO> history;
}
