package com.aerospace.order_service.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Module 4 (Step 4A): MRO Fleet Registry, Components, Checks, AD/SB, MEL/CDL & Task Cards DTOs. */
public class MroDTOs {

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class RegisterAircraftRequest {
        @NotBlank(message = "Tail number is required")
        private String tailNumber;
        @NotBlank(message = "Aircraft type is required")
        private String aircraftType;
        private String msn;
        private String operatorName;
        private BigDecimal airframeHours;
        private Integer airframeCycles;
        private BigDecimal engine1Hours;
        private Integer engine1Cycles;
        private BigDecimal engine2Hours;
        private Integer engine2Cycles;
        private BigDecimal apuHours;
        private Integer apuCycles;
        @JsonProperty("aCheckIntervalHrs")
        private Integer aCheckIntervalHrs;
        @JsonProperty("aCheckLastHrs")
        private BigDecimal aCheckLastHrs;
        @JsonProperty("bCheckIntervalHrs")
        private Integer bCheckIntervalHrs;
        @JsonProperty("bCheckLastHrs")
        private BigDecimal bCheckLastHrs;
        @JsonProperty("cCheckIntervalDays")
        private Integer cCheckIntervalDays;
        @JsonProperty("cCheckLastDate")
        private LocalDate cCheckLastDate;
        @JsonProperty("dCheckIntervalDays")
        private Integer dCheckIntervalDays;
        @JsonProperty("dCheckLastDate")
        private LocalDate dCheckLastDate;
        private String status;
        private String notes;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class FlightLogRequest {
        @NotNull private BigDecimal flightHours;
        @NotNull private Integer flightCycles;
        private BigDecimal apuHours;
        private Integer apuCycles;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CheckDueItem {
        private String checkType;       // A_CHECK, B_CHECK, C_CHECK, D_CHECK
        private String basis;           // HOURS or DAYS
        private BigDecimal remainingValue;
        private String status;          // OK, DUE_SOON, OVERDUE
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AircraftResponse {
        private Long id;
        private String tailNumber;
        private String aircraftType;
        private String msn;
        private String operatorName;
        private BigDecimal airframeHours;
        private Integer airframeCycles;
        private BigDecimal engine1Hours;
        private Integer engine1Cycles;
        private BigDecimal engine2Hours;
        private Integer engine2Cycles;
        private BigDecimal apuHours;
        private Integer apuCycles;
        @JsonProperty("aCheckIntervalHrs")
        private Integer aCheckIntervalHrs;
        @JsonProperty("aCheckLastHrs")
        private BigDecimal aCheckLastHrs;
        @JsonProperty("bCheckIntervalHrs")
        private Integer bCheckIntervalHrs;
        @JsonProperty("bCheckLastHrs")
        private BigDecimal bCheckLastHrs;
        @JsonProperty("cCheckIntervalDays")
        private Integer cCheckIntervalDays;
        @JsonProperty("cCheckLastDate")
        private LocalDate cCheckLastDate;
        @JsonProperty("dCheckIntervalDays")
        private Integer dCheckIntervalDays;
        @JsonProperty("dCheckLastDate")
        private LocalDate dCheckLastDate;
        private String status;
        private String notes;
        private List<CheckDueItem> dueList;
        private int openAdSbCount;
        private int activeMelCount;
        private int openTaskCardsCount;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class InstallComponentRequest {
        private Long parentComponentId;
        @NotBlank private String partNumber;
        @NotBlank private String partName;
        @NotBlank private String serialNumber;
        private String ataChapter;
        private String positionCode;
        private BigDecimal tsnHours;
        private Integer csnCycles;
        private BigDecimal tsoHours;
        private Integer csoCycles;
        private String notes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ComponentNodeDTO {
        private Long id;
        private Long parentComponentId;
        private String partNumber;
        private String partName;
        private String serialNumber;
        private String ataChapter;
        private String positionCode;
        private BigDecimal tsnHours;
        private Integer csnCycles;
        private BigDecimal tsoHours;
        private Integer csoCycles;
        private LocalDate installedAt;
        private LocalDate removedAt;
        private String status;
        private String notes;
        private List<ComponentNodeDTO> children;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class AddAdSbRequest {
        @NotBlank private String directiveType; // AD or SB
        @NotBlank private String referenceNumber;
        @NotBlank private String title;
        private String ataChapter;
        private LocalDate effectiveDate;
        private BigDecimal complianceLimitHours;
        private LocalDate complianceDueDate;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ComplyAdSbRequest {
        @NotBlank private String status; // COMPLIED, NOT_APPLICABLE, RECURRING
        private String notes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AdSbResponse {
        private Long id;
        private Long aircraftId;
        private String directiveType;
        private String referenceNumber;
        private String title;
        private String ataChapter;
        private LocalDate effectiveDate;
        private BigDecimal complianceLimitHours;
        private LocalDate complianceDueDate;
        private String status;
        private LocalDateTime compliedAt;
        private String compliedBy;
        private String complianceNotes;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class AddMelRequest {
        @NotBlank private String melReference;
        private String ataChapter;
        @NotBlank private String defectDescription;
        @NotBlank private String category; // CAT_A, CAT_B, CAT_C, CAT_D
        private Integer customHoursLimit;
        private String operationalLimitations;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class MelResponse {
        private Long id;
        private Long aircraftId;
        private String melReference;
        private String ataChapter;
        private String defectDescription;
        private String category;
        private LocalDateTime deferredAt;
        private LocalDateTime expiryAt;
        private String operationalLimitations;
        private String status;
        private boolean expired;
        private String clearedBy;
        private LocalDateTime clearedAt;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateTaskCardRequest {
        @NotNull private Long aircraftId;
        private Long workOrderId;
        private String cardType; // ROUTINE or NON_ROUTINE
        @NotBlank private String title;
        private String ataChapter;
        private String workInstructions;
        private BigDecimal estimatedHours;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CustomerApprovalRequest {
        @NotNull private Boolean approved;
        private String approverName;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class SignOffTaskCardRequest {
        @NotBlank(message = "Mechanic licence number is required for Part 145 sign-off")
        private String mechanicLicenceNo;
        private BigDecimal actualHours;
        private String signOffNotes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TaskCardResponse {
        private Long id;
        private Long aircraftId;
        private String tailNumber;
        private String aircraftType;
        private Long workOrderId;
        private String cardNumber;
        private String cardType;
        private String title;
        private String ataChapter;
        private String workInstructions;
        private String customerApprovalStatus;
        private String customerApprovedBy;
        private LocalDateTime customerApprovedAt;
        private BigDecimal estimatedHours;
        private BigDecimal actualHours;
        private String mechanicLicenceNo;
        private String signedOffBy;
        private LocalDateTime signedOffAt;
        private String signOffNotes;
        private String status;
        private String createdBy;
        private LocalDateTime createdAt;
    }
}
