package com.aerospace.production_service.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class StageMeasurementInputDTO {
    private Long measurementId;
    private BigDecimal actualValue;
    private String gaugeAssetTag;
}