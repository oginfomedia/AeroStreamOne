package com.aerospace.production_resource_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class ToolingLifeLogResponseDTO {
    private Long id;
    private Long toolingId;
    private String toolCode;
    private String eventType;
    private Integer shotsAdded;
    private Integer shotsAfter;
    private Integer regrindCountAfter;
    private String performedBy;
    private String remarks;
    private LocalDateTime createdAt;
}
