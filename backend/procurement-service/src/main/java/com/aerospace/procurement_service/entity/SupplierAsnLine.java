package com.aerospace.procurement_service.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "supplier_asn_lines")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierAsnLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "asn_id", nullable = false)
    private SupplierAdvanceShippingNotice asn;

    @Column(name = "sku_code", nullable = false, length = 100)
    private String skuCode;

    @Column(name = "shipped_quantity", nullable = false)
    private Integer shippedQuantity;

    @Column(name = "batch_number", length = 100)
    private String batchNumber;

    @Column(name = "serial_numbers", length = 2000)
    private String serialNumbers;

    @Column(name = "heat_lot_number", length = 100)
    private String heatLotNumber;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;
}
