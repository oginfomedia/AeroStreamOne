package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class PartRequestDTO {
    private String name;
    private String serialNumber;
    private String batchNumber;
    @PositiveOrZero
    private Integer quantity;
    private String location;
    private String partType;
    // BUY | MAKE | MAKE_OR_BUY — null on create means BUY, null on update means "unchanged"
    private String procurementType;
    private String criticality;
    @PositiveOrZero
    private Integer reorderLevel;
    private String status;    // Maps to qaStatus in Entity
    @Size(max = 2000)
    private String qaRemarks; // Added to capture remarks from React form

    // Item-master reference pricing — shown when adding this part to a Work
    // Order; distinct from a PO's own negotiated unitPrice.
    @PositiveOrZero
    private BigDecimal unitPrice;
    @PositiveOrZero
    private BigDecimal taxRatePercent;
    private String hsnCode;
    @Size(max = 2000)
    private String description;

    // Module 1 (PLM): Engineering Revision & Effectivity
    @Size(max = 20)
    private String revision;
    @Size(max = 100)
    private String drawingNumber;
    @Size(max = 255)
    private String specification;
    private LocalDate effectivityFromDate;
    // Update only: true clears the effectivity date (an empty date can't be sent as a value).
    private Boolean clearEffectivityFromDate;
    @Size(max = 100)
    private String effectivitySerialFrom;
    @Size(max = 100)
    private String effectivitySerialTo;

    // Planning levels (ITM-BR-006)
    @PositiveOrZero
    private Integer minStock;
    @PositiveOrZero
    private Integer maxStock;
    @PositiveOrZero
    private Integer safetyStock;
    private Integer leadTimeDays;

    // Item lifecycle status: ACTIVE, INACTIVE, DISCONTINUED
    private String itemStatus;

    // Tracking flags (ITM-BR-002, ITM-BR-003, GRN-FR-003)
    private Boolean batchRequired;
    private Boolean serialRequired;
    private Boolean expiryTracking;
    private Integer shelfLifeDays;
    private Boolean qcRequired;
    private Boolean lifeLimited;
    @PositiveOrZero
    private BigDecimal lifeLimitHours;
    @PositiveOrZero
    private Integer lifeLimitCycles;
    @PositiveOrZero
    private Integer lifeLimitDays;
    private Boolean outTimeTracked;
    @PositiveOrZero
    private Integer maxOutTimeMinutes;
    @Size(max = 100)
    private String storageTempRange;

    // Soft reference to procurement-service's Supplier — used for auto-raising a
    // shortage PO when a Work Order needs more than what's currently APPROVED.
    private Long preferredSupplierId;

    // Module 5 (Step 5A): Trade Compliance & Export Control Classification
    private Boolean exportControlled;
    @Size(max = 20)
    private String exportControlRegime; // NONE | EAR | ITAR
    @Size(max = 60)
    private String eccnOrUsmlCode;
    @Size(max = 40)
    private String minimumClearanceLevel; // STANDARD | EXPORT_CONTROLLED | ITAR_RESTRICTED
}
