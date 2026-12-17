package com.aerospace.production_service.dto;

import lombok.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenealogyNodeDTO {
    private String serialNumber;
    private Long partId;
    private String partNumber;
    private String partName;
    private String batchNumber;
    private String heatLotNumber;
    private String materialIssueNumber;
    private String sourcePoNumber;
    private String builtBy;
    private LocalDateTime builtAt;
    private Integer quantityUsed;
    private String nodeType; // "ASSEMBLY" | "SERIAL_COMPONENT" | "RAW_MATERIAL_LOT"
    @Builder.Default
    private List<AsBuiltGenealogyDTO.OperationTraceItem> operations = new ArrayList<>();
    @Builder.Default
    private List<GenealogyNodeDTO> children = new ArrayList<>();
}