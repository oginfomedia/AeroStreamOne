package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class EcnApprovalRequestDTO {
    @Size(max = 500)
    private String remarks;

    @Size(max = 120)
    private String customerConcessionRef; // required when signing the Customer / MRB approval
}