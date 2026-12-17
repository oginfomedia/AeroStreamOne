package com.aerospace.inventory_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchAllocationRequest {
    private String batchNumber;
    private Integer quantity;
    private List<String> serialNumbers; // optional, only needed if the batch is serialized
}
