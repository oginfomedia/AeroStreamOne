package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "capa_records")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CapaRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String capaNumber;

    // Nullable: present for NCR-driven CAPAs, null for standalone preventive or audit-finding CAPAs.
    @ManyToOne
    @JoinColumn(name = "ncr_id", nullable = true)
    private NonConformanceReport ncr;

    @Column(length = 250)
    private String title;

    @Builder.Default
    @Column(nullable = false, length = 40)
    private String sourceType = "NCR"; // NCR, STANDALONE, AUDIT_FINDING

    @Column(length = 120)
    private String sourceRef;

    private Long auditFindingId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CapaType capaType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private CapaStatus status = CapaStatus.OPEN;

    @Column(length = 2000)
    private String rootCause;
    @Column(length = 2000)
    private String correctiveAction;
    @Column(length = 2000)
    private String preventiveAction;

    private LocalDateTime targetCloseDate;
    private String ownerName;

    private String verificationRemarks;
    private String verifiedBy;
    private String verifiedByUsername;      // login id of the closer, from the JWT
    @Column(length = 64)
    private String closureSignatureHash;    // SHA-256 over the closed CAPA record
    // 1 = legacy: closed before JWT signing (typed name, no hash) — cannot be verified. 2 = JWT-signed.
    private Integer signatureVersion;
    private LocalDateTime verifiedAt;
    private LocalDateTime closedAt;

    // Step 3D: Post-closure Effectiveness Check (AS9100 §10.2)
    private LocalDateTime effectivenessDueDate;

    @Builder.Default
    @Column(length = 30)
    private String effectivenessStatus = "PENDING"; // PENDING, EFFECTIVE, INEFFECTIVE

    @Column(length = 1000)
    private String effectivenessNotes;

    @Column(length = 120)
    private String effectivenessCheckedBy;

    private LocalDateTime effectivenessCheckedAt;

    private String createdBy;
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    // Set once an overdue notification has fired for this CAPA — prevents the daily
    // scheduler from re-notifying every single day for the same overdue record.
    private LocalDateTime overdueNotifiedAt;
}
