package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "mro_release_certificates")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroReleaseCertificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "certificate_number", nullable = false, unique = true, length = 40)
    private String certificateNumber;

    // FAA_8130_3 | EASA_FORM_1
    @Column(name = "form_type", nullable = false, length = 20)
    private String formType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false)
    @ToString.Exclude
    private MroAircraft aircraft;

    @Column(name = "tail_number", nullable = false, length = 40)
    private String tailNumber;

    @Column(name = "aircraft_type", nullable = false, length = 100)
    private String aircraftType;

    @Column(name = "work_order_id")
    private Long workOrderId;

    @Column(name = "task_card_id")
    private Long taskCardId;

    @Column(name = "part_description", nullable = false, length = 255)
    private String partDescription;

    @Column(name = "part_number", nullable = false, length = 100)
    private String partNumber;

    @Column(name = "serial_or_batch", length = 100)
    private String serialOrBatch;

    @Builder.Default
    @Column(nullable = false)
    private Integer quantity = 1;

    // OVERHAULED | REPAIRED | INSPECTED | MODIFIED | NEW
    @Builder.Default
    @Column(name = "work_status", nullable = false, length = 30)
    private String workStatus = "INSPECTED";

    @Column(length = 1000)
    private String remarks;

    @Column(name = "certifying_licence_no", nullable = false, length = 80)
    private String certifyingLicenceNo;

    @Column(name = "certifying_staff_name", nullable = false, length = 150)
    private String certifyingStaffName;

    @Column(name = "certifying_authority", nullable = false, length = 40)
    private String certifyingAuthority;

    @Column(name = "certifying_category", nullable = false, length = 40)
    private String certifyingCategory;

    @Column(name = "signature_hash", nullable = false, length = 128)
    private String signatureHash;

    @Column(name = "issued_at", nullable = false)
    private LocalDateTime issuedAt;

    @Column(name = "issued_by", nullable = false, length = 100)
    private String issuedBy;

    // ISSUED | REVOKED
    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = "ISSUED";
}
