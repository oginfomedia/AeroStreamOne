package com.aerospace.inventory_service.dto;

import lombok.Data;

@Data
public class OutTimeActionRequestDTO {
    private String purposeOrRef;
    private String remarks;
}