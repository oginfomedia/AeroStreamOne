package com.aerospace.qa_service.dto;

import com.aerospace.qa_service.entity.FaiReason;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class FaiCreateRequestDTO {
    @NotNull(message = "Part ID is required")
    private Long partId;
    private String partName;
    private String skuCode;

    // Module 1 (AS9102 §4.4): Delta/Partial FAI by revision & reason
    private String partRevision;
    private String drawingNumber;
    private String faiType;
    private FaiReason faiReason;
}
