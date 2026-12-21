package com.aerospace.sales_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "contract_milestones")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContractMilestone {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contract_id", nullable = false)
    @ToString.Exclude
    private ProgramContract contract;

    @Column(name = "milestone_code", nullable = false, length = 50)
    private String milestoneCode;

    @Column(nullable = false, length = 255)
    private String description;

    @Builder.Default
    @Column(name = "billing_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal billingPercent = BigDecimal.ZERO;

    @Builder.Default
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "due_date")
    private LocalDate dueDate;

    // PENDING | READY_TO_BILL | BILLED | PAID
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "PENDING";

    @Column(name = "invoice_ref", length = 100)
    private String invoiceRef;

    @Column(name = "billed_by", length = 100)
    private String billedBy;

    @Column(name = "billed_at")
    private LocalDateTime billedAt;
}
