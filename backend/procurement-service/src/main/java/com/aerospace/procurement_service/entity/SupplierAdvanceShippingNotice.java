package com.aerospace.procurement_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "supplier_advance_shipping_notices")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierAdvanceShippingNotice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "asn_number", unique = true, nullable = false, length = 100)
    private String asnNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "ship_date")
    private LocalDate shipDate;

    @Column(name = "expected_arrival_date")
    private LocalDate expectedArrivalDate;

    @Column(length = 120)
    private String carrier;

    @Column(name = "tracking_number", length = 120)
    private String trackingNumber;

    @Column(name = "packing_slip_number", length = 120)
    private String packingSlipNumber;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "SUBMITTED"; // SUBMITTED | AT_GATE | RECEIVED

    @Column(length = 1000)
    private String notes;

    @Column(name = "submitted_by")
    private String submittedBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "asn", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<SupplierAsnLine> lines = new ArrayList<>();
}
