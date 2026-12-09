package com.aerospace.production_service.dto;

import com.aerospace.production_service.entity.SerializedUnit.UnitStatus;
import lombok.*;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SerializedUnitResponseDTO {
    private Long id;
    private String serialNumber;
    private Long productionOrderId;
    private String poNumber;
    private Long partId;
    private String partNumber;
    private String outputBatchNumber;
    private UnitStatus status;
    private String builtBy;
    private LocalDateTime builtAt;
    private LocalDateTime createdAt;
}
