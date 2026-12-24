package com.aerospace.procurement_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "export_licences")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExportLicence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "licence_number", unique = true, nullable = false, length = 100)
    private String licenceNumber; // e.g. DSP-5-2026-001, TAA-2026-11

    @Column(name = "licence_type", nullable = false, length = 30)
    private String licenceType; // DSP_5 | DSP_73 | TAA | BIS_EAR | EXEMPTION

    @Column(nullable = false, length = 20)
    private String regime; // ITAR | EAR

    @Column(length = 100)
    private String authority; // DDTC | BIS | DGFT

    @Column(name = "eccn_or_usml_category", length = 100)
    private String eccnOrUsmlCategory;

    @Column(name = "destination_country", length = 60)
    private String destinationCountry;

    @Column(name = "end_user_name", length = 255)
    private String endUserName;

    @Builder.Default
    @Column(name = "end_user_screened", nullable = false)
    private boolean endUserScreened = false;

    @Builder.Default
    @Column(name = "screening_status", nullable = false, length = 30)
    private String screeningStatus = "PENDING"; // PENDING | CLEAR | HOLD | DENIED

    @Column(name = "screening_notes", length = 1000)
    private String screeningNotes;

    @Column(name = "authorized_qty")
    private Integer authorizedQty;

    @Builder.Default
    @Column(name = "used_qty", nullable = false)
    private Integer usedQty = 0;

    @Column(name = "authorized_value", precision = 14, scale = 2)
    private BigDecimal authorizedValue;

    @Builder.Default
    @Column(name = "used_value", nullable = false, precision = 14, scale = 2)
    private BigDecimal usedValue = BigDecimal.ZERO;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String currency = "USD";

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "ACTIVE"; // ACTIVE | EXPIRED | EXHAUSTED | SUSPENDED | CLOSED

    @Column(length = 2000)
    private String notes;

    @Column(name = "created_by")
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    private void onCreate() {
        if (this.createdBy == null) {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            this.createdBy = auth != null ? auth.getName() : "SYSTEM";
        }
        if (this.usedQty == null) this.usedQty = 0;
        if (this.usedValue == null) this.usedValue = BigDecimal.ZERO;
        if (this.currency == null || this.currency.isBlank()) this.currency = "USD";
        if (this.screeningStatus == null || this.screeningStatus.isBlank()) this.screeningStatus = "PENDING";
        if (this.status == null || this.status.isBlank()) this.status = "ACTIVE";
    }
}
