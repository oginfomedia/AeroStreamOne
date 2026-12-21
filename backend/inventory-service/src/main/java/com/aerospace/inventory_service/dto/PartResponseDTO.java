package com.aerospace.inventory_service.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartResponseDTO {
    private Long id;
    private String name;
    private String serialNumber;
    private String batchNumber;   // Added — APPROVED-batch summary, see `balances` for full per-batch state
    private Integer quantity;     // Added — APPROVED-only quantity (usable/available stock)
    private Integer pendingQaQuantity; // Arrived but not yet QA-approved — not counted in `quantity` above
    private String location;
    private String partType;
    private String criticality;   // Added
    private Integer reorderLevel; // Added
    private String status;        // Maps to qaStatus — APPROVED-first summary, see `balances` for full state
    private String qaRemarks;     // Added
    private LocalDateTime expiryDate;
    private LocalDateTime manufacturedAt;

    // Authoritative per-batch/status breakdown (a part can have APPROVED, PENDING_QA,
    // RESERVED and REJECTED stock simultaneously, across different batches). Anything
    // that needs to know about non-APPROVED stock (e.g. the QA queue) must read this
    // list rather than the collapsed top-level fields above.
    private List<StockBalanceDTO> balances;

    // Planning levels (ITM-BR-006)
    private Integer minStock;
    private Integer maxStock;
    private Integer safetyStock;
    private Integer leadTimeDays;

    // Item lifecycle status: ACTIVE, INACTIVE, DISCONTINUED
    private String itemStatus;

    // Tracking flags (ITM-BR-002, ITM-BR-003, GRN-FR-003)
    private boolean batchRequired;
    private boolean serialRequired;
    private boolean expiryTracking;
    private Integer shelfLifeDays;
    private boolean qcRequired;

    private boolean lifeLimited;
    private BigDecimal lifeLimitHours;
    private Integer lifeLimitCycles;
    private Integer lifeLimitDays;
    private boolean outTimeTracked;
    private Integer maxOutTimeMinutes;
    private String storageTempRange;

    // BUY | MAKE | MAKE_OR_BUY — only BUY / MAKE_OR_BUY may be purchased (PR / PO)
    private String procurementType;

    // Soft reference to procurement-service's Supplier — used for auto-raising a
    // shortage PO when a Work Order needs more than what's currently APPROVED.
    private Long preferredSupplierId;

    // Set only on GRN receipt responses (GRN-FR-001: system-generated, never user-typed)
    private String grnNumber;

    // Set on serial-tracked GRN receipt responses
    private List<String> createdSerialNumbers;

    // Set only on issue-to-production responses — lets the frontend immediately open
    // the printable Material Issue Receipt after a successful issue.
    private Long materialIssueRecordId;
    private String issueNumber;

    // Item-master reference pricing — shown when adding this part to a Work
    // Order; distinct from a PO's own negotiated unitPrice.
    private BigDecimal unitPrice;
    private BigDecimal taxRatePercent;
    private String hsnCode;
    private String description;

    // Module 1 (PLM): Engineering Revision & Effectivity
    private String revision;
    private String drawingNumber;
    private String specification;
    private LocalDate effectivityFromDate;
    private String effectivitySerialFrom;
    private String effectivitySerialTo;

    // Module 5 (Step 5A): Trade Compliance & Export Control Classification
    private boolean exportControlled;
    private String exportControlRegime;
    private String eccnOrUsmlCode;
    private String minimumClearanceLevel;

    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
}
