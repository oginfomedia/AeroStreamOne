package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "mro_mel_deferrals")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroMelDeferral {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false)
    @ToString.Exclude
    private MroAircraft aircraft;

    @Column(name = "mel_reference", nullable = false, length = 80)
    private String melReference;

    @Column(name = "ata_chapter", length = 30)
    private String ataChapter;

    @Column(name = "defect_description", nullable = false, length = 500)
    private String defectDescription;

    // CAT_A | CAT_B | CAT_C | CAT_D
    @Column(nullable = false, length = 15)
    private String category;

    @Column(name = "deferred_at", nullable = false)
    private LocalDateTime deferredAt;

    @Column(name = "expiry_at", nullable = false)
    private LocalDateTime expiryAt;

    @Column(name = "operational_limitations", length = 500)
    private String operationalLimitations;

    // DEFERRED | CLEARED | EXPIRED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "DEFERRED";

    @Column(name = "cleared_by", length = 100)
    private String clearedBy;

    @Column(name = "cleared_at")
    private LocalDateTime clearedAt;

    @PrePersist
    protected void onCreate() {
        if (this.deferredAt == null) this.deferredAt = LocalDateTime.now();
        if (this.status == null || this.status.isBlank()) this.status = "DEFERRED";
    }
}
