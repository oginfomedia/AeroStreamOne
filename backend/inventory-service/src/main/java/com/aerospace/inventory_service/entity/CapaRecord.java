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

    // Real same-service FK — CAPA always belongs to exactly one NCR.
    @ManyToOne
    @JoinColumn(name = "ncr_id", nullable = false)
    private NonConformanceReport ncr;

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
