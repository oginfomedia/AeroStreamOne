package com.aerospace.sales_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "program_contracts")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProgramContract {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "contract_number", nullable = false, unique = true, length = 100)
    private String contractNumber;

    @Column(name = "program_code", nullable = false, length = 100)
    private String programCode;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "customer_name", length = 255)
    private String customerName;

    // FIXED_PRICE | TIME_AND_MATERIALS | COST_PLUS
    @Column(name = "contract_type", nullable = false, length = 40)
    private String contractType;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String currency = "USD";

    @Builder.Default
    @Column(name = "total_contract_value", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalContractValue = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "budget_at_completion", nullable = false, precision = 15, scale = 2)
    private BigDecimal budgetAtCompletion = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "actual_cost_incurred", nullable = false, precision = 15, scale = 2)
    private BigDecimal actualCostIncurred = BigDecimal.ZERO;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    // DRAFT | ACTIVE | ON_HOLD | COMPLETED | CANCELLED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "ACTIVE";

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "contract", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("clinNumber ASC")
    @Builder.Default
    private List<ContractClin> clins = new ArrayList<>();

    @OneToMany(mappedBy = "contract", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("dueDate ASC, id ASC")
    @Builder.Default
    private List<ContractMilestone> milestones = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
        if (this.currency == null || this.currency.isBlank()) this.currency = "USD";
        if (this.status == null || this.status.isBlank()) this.status = "ACTIVE";
        if (this.totalContractValue == null) this.totalContractValue = BigDecimal.ZERO;
        if (this.budgetAtCompletion == null) this.budgetAtCompletion = this.totalContractValue;
        if (this.actualCostIncurred == null) this.actualCostIncurred = BigDecimal.ZERO;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
