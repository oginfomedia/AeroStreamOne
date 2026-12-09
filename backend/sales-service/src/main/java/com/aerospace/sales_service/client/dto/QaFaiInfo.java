package com.aerospace.sales_service.client.dto;

import lombok.Data;

import java.time.LocalDateTime;

// Local mirror of qa-service's FaiResponseDTO — only the fields the shipping gate
// and the customer traceability packet need.
@Data
public class QaFaiInfo {
    private Long id;
    private String faiNumber;
    private Long partId;
    private String partName;
    private String skuCode;
    private String partRevision;
    private String batchNumber;
    private String status;          // PENDING, IN_PROGRESS, COMPLETE
    private String overallResult;   // CONFORMING, NON_CONFORMING
    private String poNumber;
    private String faiType;
    private String faiReason;
    private String drawingNumber;
    private String rawMaterialSpec;
    private String materialCertRef;
    private String specialProcessRef;
    private String specialProcessCertRef;
    private String functionalTestRef;
    private String equipmentAssetTag;
    private String inspectorName;
    private String inspectorUsername;
    private LocalDateTime performedAt;
    private String signatureHash;
    private Integer signatureVersion;
}
