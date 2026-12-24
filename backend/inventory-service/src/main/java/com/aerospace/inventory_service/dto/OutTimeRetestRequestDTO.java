package com.aerospace.inventory_service.dto;

import lombok.Data;

@Data
public class OutTimeRetestRequestDTO {
    private Integer extraMinutes;
    private String certRef;
    private String remarks;
}