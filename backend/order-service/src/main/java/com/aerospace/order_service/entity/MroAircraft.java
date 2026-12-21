package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "mro_aircraft")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroAircraft {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tail_number", nullable = false, unique = true, length = 40)
    private String tailNumber;

    @Column(name = "aircraft_type", nullable = false, length = 100)
    private String aircraftType;

    @Column(length = 80)
    private String msn;

    @Column(name = "operator_name", length = 200)
    private String operatorName;

    @Builder.Default
    @Column(name = "airframe_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal airframeHours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "airframe_cycles", nullable = false)
    private Integer airframeCycles = 0;

    @Builder.Default
    @Column(name = "engine1_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal engine1Hours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "engine1_cycles", nullable = false)
    private Integer engine1Cycles = 0;

    @Builder.Default
    @Column(name = "engine2_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal engine2Hours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "engine2_cycles", nullable = false)
    private Integer engine2Cycles = 0;

    @Builder.Default
    @Column(name = "apu_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal apuHours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "apu_cycles", nullable = false)
    private Integer apuCycles = 0;

    @Builder.Default
    @Column(name = "a_check_interval_hrs", nullable = false)
    private Integer aCheckIntervalHrs = 500;

    @Builder.Default
    @Column(name = "a_check_last_hrs", nullable = false, precision = 12, scale = 2)
    private BigDecimal aCheckLastHrs = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "b_check_interval_hrs", nullable = false)
    private Integer bCheckIntervalHrs = 1500;

    @Builder.Default
    @Column(name = "b_check_last_hrs", nullable = false, precision = 12, scale = 2)
    private BigDecimal bCheckLastHrs = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "c_check_interval_days", nullable = false)
    private Integer cCheckIntervalDays = 540;

    @Column(name = "c_check_last_date")
    private LocalDate cCheckLastDate;

    @Builder.Default
    @Column(name = "d_check_interval_days", nullable = false)
    private Integer dCheckIntervalDays = 2190;

    @Column(name = "d_check_last_date")
    private LocalDate dCheckLastDate;

    // ACTIVE | IN_MAINTENANCE | AOG | STORED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "ACTIVE";

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
        if (this.status == null || this.status.isBlank()) this.status = "ACTIVE";
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
