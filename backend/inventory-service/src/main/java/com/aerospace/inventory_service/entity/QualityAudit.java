package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "quality_audits")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QualityAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 60)
    private String auditNumber;

    @Column(nullable = false, length = 40)
    private String auditType; // INTERNAL_AS9100, CUSTOMER, NADCAP, SUPPLIER

    @Column(nullable = false, length = 250)
    private String title;

    @Column(length = 250)
    private String standardClauses;

    @Column(length = 200)
    private String departmentOrScope;

    @Column(nullable = false, length = 120)
    private String leadAuditor;

    @Column(length = 120)
    private String auditeeContact;

    @Column(nullable = false)
    private LocalDateTime plannedDate;

    private LocalDateTime actualDate;

    @Column(nullable = false, length = 30)
    @Builder.Default
    private String status = "PLANNED"; // PLANNED, IN_PROGRESS, COMPLETED, CLOSED

    @Column(length = 2000)
    private String summaryNotes;

    @Column(length = 120)
    private String createdBy;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "audit", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<QualityAuditFinding> findings = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
    }
}
