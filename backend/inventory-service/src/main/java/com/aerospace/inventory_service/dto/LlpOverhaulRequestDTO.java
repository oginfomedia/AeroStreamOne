package com.aerospace.inventory_service.dto;

import lombok.Data;

@Data
public class LlpOverhaulRequestDTO {
    private String referenceDoc;
    private String backToBirthRef;
    private String remarks;
}