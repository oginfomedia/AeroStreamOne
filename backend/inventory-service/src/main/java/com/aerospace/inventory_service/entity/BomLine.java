package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "bom_lines")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BomLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bom_header_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private BomHeader bomHeader;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @Column(name = "component_part_id", nullable = false)
    private Long componentPartId;

    @Column(name = "quantity_per", nullable = false, precision = 12, scale = 4)
    private BigDecimal quantityPer;

    @Column(length = 20)
    private String uom;

    @Column(name = "scrap_factor_percent", nullable = false, precision = 6, scale = 2)
    @Builder.Default
    private BigDecimal scrapFactorPercent = BigDecimal.ZERO;

    @Column(name = "yield_percent", nullable = false, precision = 6, scale = 2)
    @Builder.Default
    private BigDecimal yieldPercent = new BigDecimal("100.00");

    @Column(name = "is_phantom", nullable = false)
    @Builder.Default
    private boolean phantom = false;

    @Column(name = "reference_designator", length = 255)
    private String referenceDesignator;

    @Column(length = 500)
    private String notes;
}