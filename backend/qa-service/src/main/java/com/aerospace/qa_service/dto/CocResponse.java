package com.aerospace.qa_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class CocResponse {
    private Long id;
    private String cocNumber;
    private Long partId;
    private String partName;
    private String skuCode;
    private String batchNumber;
    private String poNumber;
    private Integer quantityCertified;
    private Long inspectionReportId;
    private String certifyingStandard;
    private String issuedBy;
    private String issuedByUsername;
    private LocalDateTime issuedAt;
    private String signatureHash;
    private Integer signatureVersion;
    private Boolean signatureValid;   // set only by the verify-signature endpoint; null = can't verify (v1)
}
