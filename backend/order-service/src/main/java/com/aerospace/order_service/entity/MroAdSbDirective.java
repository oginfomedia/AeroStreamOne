package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "mro_ad_sb_directives")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroAdSbDirective {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false)
    @ToString.Exclude
    private MroAircraft aircraft;

    // AD | SB
    @Column(name = "directive_type", nullable = false, length = 10)
    private String directiveType;

    @Column(name = "reference_number", nullable = false, length = 80)
    private String referenceNumber;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "ata_chapter", length = 30)
    private String ataChapter;

    @Column(name = "effective_date")
    private LocalDate effectiveDate;

    @Column(name = "compliance_limit_hours", precision = 12, scale = 2)
    private BigDecimal complianceLimitHours;

    @Column(name = "compliance_due_date")
    private LocalDate complianceDueDate;

    // OPEN | COMPLIED | NOT_APPLICABLE | RECURRING
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "OPEN";

    @Column(name = "complied_at")
    private LocalDateTime compliedAt;

    @Column(name = "complied_by", length = 100)
    private String compliedBy;

    @Column(name = "compliance_notes", length = 500)
    private String complianceNotes;
}
