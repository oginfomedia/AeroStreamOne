package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "quality_audit_findings")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QualityAuditFinding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "audit_id", nullable = false)
    @ToString.Exclude
    private QualityAudit audit;

    @Column(nullable = false, unique = true, length = 60)
    private String findingNumber;

    @Column(nullable = false, length = 100)
    private String clauseRef;

    @Column(nullable = false, length = 30)
    private String severity; // MAJOR_NC, MINOR_NC, OFI, OBSERVATION

    @Column(nullable = false, length = 2000)
    private String description;

    @Column(length = 1000)
    private String objectiveEvidence;

    @Column(nullable = false, length = 30)
    @Builder.Default
    private String status = "OPEN"; // OPEN, CAPA_RAISED, VERIFIED_CLOSED

    private Long linkedCapaId;

    @Column(length = 60)
    private String linkedCapaNumber;

    @Column(length = 120)
    private String verifiedBy;

    private LocalDateTime verifiedAt;

    @Column(length = 1000)
    private String verificationNotes;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
    }
}
