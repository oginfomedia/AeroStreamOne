package com.aerospace.inventory_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NcrResponse {
    private Long id;
    private String ncrNumber;
    private Long partId;
    private String partName;
    private String batchNumber;
    private Integer quantity;
    private String reason;
    private String status;
    private String dispositionType;
    private String dispositionRemarks;
    private String dispositionedBy;
    private String dispositionedUsername;
    private List<String> dispositionedByRoles;
    private String dispositionSignatureHash;
    private String customerConcessionRef;
    private String mrbApprovedBy;
    private String mrbApprovedByUsername;
    private List<String> mrbApprovedByRoles;
    private LocalDateTime mrbApprovedAt;
    private String mrbApprovalSignatureHash;
    private String mrbRemarks;
    private Integer signatureVersion;              // 1 = legacy (typed name, unverifiable), 2 = JWT-signed
    private Boolean legacyUnverifiedSigner;        // true when signatureVersion == 1
    // Set only by GET /{id}/verify-signature. null = nothing to verify (legacy or not signed yet).
    private Boolean dispositionSignatureValid;
    private Boolean mrbApprovalSignatureValid;
    private LocalDateTime createdAt;
    private LocalDateTime dispositionedAt;
    // True when a non-terminal (not CLOSED/REJECTED) CAPA already exists against this NCR —
    // lets the frontend show "CAPA Already Raised" instead of a clickable Open CAPA button.
    private boolean hasActiveCapa;
}
