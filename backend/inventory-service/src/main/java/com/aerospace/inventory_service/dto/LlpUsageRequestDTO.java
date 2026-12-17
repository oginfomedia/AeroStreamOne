package com.aerospace.inventory_service.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class LlpUsageRequestDTO {
    private BigDecimal hoursDelta;
    private Integer cyclesDelta;
    private String referenceDoc;
    private String installedOnRef;
    private String remarks;
}