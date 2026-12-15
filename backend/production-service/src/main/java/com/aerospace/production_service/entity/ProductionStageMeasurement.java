package com.aerospace.production_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "production_stage_measurements")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductionStageMeasurement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stage_log_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private ProductionStageLog stageLog;

    @Column(name = "parameter_id")
    private Long parameterId;

    @Column(name = "sequence_no", nullable = false)
    private Integer sequenceNo;

    @Column(name = "param_name", nullable = false, length = 150)
    private String paramName;

    @Column(name = "nominal_value", nullable = false, precision = 14, scale = 4)
    private BigDecimal nominalValue;

    @Column(name = "tolerance_plus", nullable = false, precision = 14, scale = 4)
    private BigDecimal tolerancePlus;

    @Column(name = "tolerance_minus", nullable = false, precision = 14, scale = 4)
    private BigDecimal toleranceMinus;

    @Column(length = 30)
    private String unit;

    @Column(name = "is_critical", nullable = false)
    @Builder.Default
    private boolean critical = false;

    @Column(name = "actual_value", precision = 14, scale = 4)
    private BigDecimal actualValue;

    @Column(name = "in_tolerance")
    private Boolean inTolerance;

    @Column(name = "gauge_asset_tag", length = 100)
    private String gaugeAssetTag;

    @Column(name = "measured_by", length = 100)
    private String measuredBy;

    @Column(name = "measured_at")
    private LocalDateTime measuredAt;
}