package com.aerospace.inventory_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartAlternateResponseDTO {
    private Long id;
    private Long partId;
    private Long alternatePartId;
    private String alternateSkuCode;
    private String alternatePartName;
    private String alternateRevision;
    private String alternateType;
    private Integer priority;
    private String approvalRef;
    private String notes;
    private boolean active;
    private LocalDateTime createdAt;
    private String createdBy;
}