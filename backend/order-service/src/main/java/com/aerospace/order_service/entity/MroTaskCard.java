package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mro_task_cards")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroTaskCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false)
    @ToString.Exclude
    private MroAircraft aircraft;

    @Column(name = "work_order_id")
    private Long workOrderId;

    @Column(name = "card_number", nullable = false, unique = true, length = 40)
    private String cardNumber;

    // ROUTINE | NON_ROUTINE
    @Builder.Default
    @Column(name = "card_type", nullable = false, length = 30)
    private String cardType = "ROUTINE";

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "ata_chapter", length = 30)
    private String ataChapter;

    @Column(name = "work_instructions", columnDefinition = "TEXT")
    private String workInstructions;

    // NOT_REQUIRED | PENDING_CUSTOMER | APPROVED | REJECTED
    @Builder.Default
    @Column(name = "customer_approval_status", nullable = false, length = 30)
    private String customerApprovalStatus = "NOT_REQUIRED";

    @Column(name = "customer_approved_by", length = 100)
    private String customerApprovedBy;

    @Column(name = "customer_approved_at")
    private LocalDateTime customerApprovedAt;

    @Builder.Default
    @Column(name = "estimated_hours", nullable = false, precision = 8, scale = 2)
    private BigDecimal estimatedHours = BigDecimal.ONE;

    @Builder.Default
    @Column(name = "actual_hours", nullable = false, precision = 8, scale = 2)
    private BigDecimal actualHours = BigDecimal.ZERO;

    @Column(name = "mechanic_licence_no", length = 80)
    private String mechanicLicenceNo;

    @Column(name = "signed_off_by", length = 100)
    private String signedOffBy;

    @Column(name = "signed_off_at")
    private LocalDateTime signedOffAt;

    @Column(name = "sign_off_notes", length = 500)
    private String signOffNotes;

    // OPEN | IN_PROGRESS | PENDING_APPROVAL | SIGNED_OFF
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "OPEN";

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
        if (this.status == null || this.status.isBlank()) this.status = "OPEN";
        if (this.customerApprovalStatus == null || this.customerApprovalStatus.isBlank()) {
            this.customerApprovalStatus = "NOT_REQUIRED";
        }
    }
}
