package com.aerospace.sales_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "contract_clins")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContractClin {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contract_id", nullable = false)
    @ToString.Exclude
    private ProgramContract contract;

    @Column(name = "clin_number", nullable = false, length = 40)
    private String clinNumber;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "part_number", length = 100)
    private String partNumber;

    // FFP | T_AND_M | CPFF | CPAF | NRE
    @Builder.Default
    @Column(name = "clin_type", nullable = false, length = 40)
    private String clinType = "FFP";

    @Builder.Default
    @Column(nullable = false)
    private Integer quantity = 1;

    @Builder.Default
    @Column(name = "unit_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal unitPrice = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "total_value", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalValue = BigDecimal.ZERO;

    @Column(name = "planned_due_date")
    private LocalDate plannedDueDate;

    @Builder.Default
    @Column(name = "percent_complete", nullable = false, precision = 5, scale = 2)
    private BigDecimal percentComplete = BigDecimal.ZERO;

    // OPEN | IN_PROGRESS | COMPLETED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "OPEN";
}
