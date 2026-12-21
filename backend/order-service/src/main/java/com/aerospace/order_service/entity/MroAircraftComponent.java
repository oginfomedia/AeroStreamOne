package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "mro_aircraft_components")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroAircraftComponent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false)
    @ToString.Exclude
    private MroAircraft aircraft;

    @Column(name = "parent_component_id")
    private Long parentComponentId;

    @Column(name = "part_number", nullable = false, length = 100)
    private String partNumber;

    @Column(name = "part_name", nullable = false, length = 200)
    private String partName;

    @Column(name = "serial_number", nullable = false, length = 100)
    private String serialNumber;

    @Column(name = "ata_chapter", length = 30)
    private String ataChapter;

    @Column(name = "position_code", length = 60)
    private String positionCode;

    @Builder.Default
    @Column(name = "tsn_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal tsnHours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "csn_cycles", nullable = false)
    private Integer csnCycles = 0;

    @Builder.Default
    @Column(name = "tso_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal tsoHours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "cso_cycles", nullable = false)
    private Integer csoCycles = 0;

    @Builder.Default
    @Column(name = "installed_at", nullable = false)
    private LocalDate installedAt = LocalDate.now();

    @Column(name = "removed_at")
    private LocalDate removedAt;

    // INSTALLED | REMOVED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "INSTALLED";

    @Column(length = 500)
    private String notes;
}
