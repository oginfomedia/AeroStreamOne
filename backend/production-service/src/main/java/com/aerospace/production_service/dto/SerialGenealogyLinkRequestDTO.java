package com.aerospace.production_service.dto;

import lombok.Data;
import java.util.List;

@Data
public class SerialGenealogyLinkRequestDTO {
    private List<ChildAllocation> children;

    @Data
    public static class ChildAllocation {
        private Long materialId;
        private String childSerialNumber;
        private String childBatchNumber;
        private String heatLotNumber;
        private Integer quantityUsed;
    }
}