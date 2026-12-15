package com.aerospace.production_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "routing_operation_parameters")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoutingOperationParameter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "routing_operation_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private RoutingOperation routingOperation;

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
}