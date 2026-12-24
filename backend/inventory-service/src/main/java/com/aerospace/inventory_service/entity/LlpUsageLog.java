package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "llp_usage_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlpUsageLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stock_serial_id", nullable = false)
    private Long stockSerialId;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "serial_number", nullable = false, length = 100)
    private String serialNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 30)
    private LlpEventType eventType;

    @Builder.Default
    @Column(name = "hours_delta", nullable = false, precision = 12, scale = 2)
    private BigDecimal hoursDelta = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "cycles_delta", nullable = false)
    private Integer cyclesDelta = 0;

    @Column(name = "tsn_after", nullable = false, precision = 12, scale = 2)
    private BigDecimal tsnAfter;

    @Column(name = "csn_after", nullable = false)
    private Integer csnAfter;

    @Column(name = "tso_after", nullable = false, precision = 12, scale = 2)
    private BigDecimal tsoAfter;

    @Column(name = "cso_after", nullable = false)
    private Integer csoAfter;

    @Column(name = "reference_doc", length = 255)
    private String referenceDoc;

    @Column(length = 1000)
    private String remarks;

    @Column(name = "recorded_by", length = 100)
    private String recordedBy;

    @Builder.Default
    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt = LocalDateTime.now();
}