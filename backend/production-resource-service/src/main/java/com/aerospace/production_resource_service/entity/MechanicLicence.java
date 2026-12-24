package com.aerospace.production_resource_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "mechanic_licences")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MechanicLicence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    @ToString.Exclude
    private Employee employee;

    @Column(name = "licence_number", nullable = false, unique = true, length = 80)
    private String licenceNumber;

    // FAA_AP | EASA_PART66 | DGCA_AME
    @Column(nullable = false, length = 40)
    private String authority;

    // A&P | IA | B1.1 | B2 | C
    @Column(name = "licence_category", nullable = false, length = 40)
    private String licenceCategory;

    // Comma-separated aircraft types rated e.g. "B737-800,A320NEO,ATR-72"
    @Column(name = "type_ratings", length = 500)
    private String typeRatings;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    // ACTIVE | SUSPENDED | EXPIRED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "ACTIVE";

    @Column(length = 500)
    private String remarks;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
        if (this.status == null || this.status.isBlank()) this.status = "ACTIVE";
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
