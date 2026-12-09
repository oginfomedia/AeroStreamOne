package com.aerospace.sales_service.client.dto;

import lombok.Data;

import java.time.LocalDateTime;

// Local mirror of qa-service's CocResponse.
@Data
public class QaCocInfo {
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
}
