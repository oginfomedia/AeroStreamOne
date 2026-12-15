package com.aerospace.inventory_service.dto;

import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class BomHeaderResponseDTO {
    private Long id;
    private Long parentPartId;
    private String parentSkuCode;
    private String parentPartName;
    private String bomType;
    private String bomRevision;
    private String status;
    private LocalDate effectiveFrom;
    private String notes;
    private List<BomLineResponseDTO> lines;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
}