package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_serials",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_stock_serial_part_sn",
                columnNames = {"part_id", "serial_number"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockSerial {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "serial_number", nullable = false, length = 100)
    private String serialNumber;

    @Column(name = "batch_number", nullable = false, length = 100)
    private String batchNumber;

    @Column(name = "heat_lot_number", length = 100)
    private String heatLotNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private SerialStatus status = SerialStatus.PENDING_QA;

    @Column(length = 100)
    private String location;

    @Column(name = "po_number", length = 100)
    private String poNumber;

    @Column(name = "grn_number", length = 100)
    private String grnNumber;

    @Column(name = "source_production_order_ref", length = 100)
    private String sourceProductionOrderRef;

    private LocalDateTime manufacturedAt;
    private LocalDateTime expiryDate;

    private Long issueRecordId;

    @Column(name = "issued_to_order_ref", length = 100)
    private String issuedToOrderRef;

    private LocalDateTime issuedAt;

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

    @Column(name = "last_overhauled_at")
    private LocalDateTime lastOverhauledAt;

    @Column(name = "back_to_birth_ref", length = 255)
    private String backToBirthRef;

    @Column(name = "installed_on_ref", length = 100)
    private String installedOnRef;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}