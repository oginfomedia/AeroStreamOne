package com.aerospace.qa_service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

// What the QA engineer submits via the API
@Data
public class InspectionRequestDTO {

    @NotNull(message = "Part ID is required")
    private Long partId;

    @NotBlank(message = "Batch number is required")
    private String batchNumber;

    @NotNull(message = "Approved quantity is required (0 if none)")
    @Min(value = 0, message = "Approved quantity cannot be negative")
    private Integer approvedQty;

    @NotNull(message = "Rejected quantity is required (0 if none)")
    @Min(value = 0, message = "Rejected quantity cannot be negative")
    private Integer rejectedQty;

    // The batch's total pending quantity at inspection time — the caller already knows this
    // (it's what's shown in the QA queue), sent through so the service can validate
    // approvedQty + rejectedQty == totalQuantity synchronously instead of failing later,
    // silently, inside the async Kafka consumer on the inventory-service side.
    @NotNull(message = "Total quantity is required to validate the approved/rejected split")
    private Integer totalQuantity;

    // The acceptance standard/spec applied for this inspection.
    private String criteria;

    @NotBlank(message = "Remarks are mandatory for aerospace traceability")
    private String remarks;

    // Optional fields
    private String certificateNumber;  // e.g. "CERT-2024-00123"
    private String inspectorName;
    private String location;           // needed so inventory knows which bin to update

    // Asset tag of the gauge/CMM used for this inspection. If given, it must be calibrated
    // and not locked out (checked server-side); stored for out-of-tolerance impact tracing.
    private String equipmentAssetTag;
    // Dual Buy-Off Credentials
    private String operatorName;
    private String operatorStampCode;
    private String qaBadgeNumber;

    // Operator co-sign token from auth-service (/api/auth/cosign) — proves the operator
    // logged in or scanned their badge with their own password. The operator's name (and
    // badge, if no stamp is entered) are taken from this token, never from typed text.
    private String operatorSignOffToken;

    // SERVER-SET ONLY (anything the client sends is overwritten): the unique login IDs of
    // the two signers. The *Name fields hold the display (full) name; separation of duties
    // is checked on these usernames, because two different people can share a full name.
    private String inspectorUsername;
    private String operatorUsername;
}