package com.aerospace.procurement_service.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
public class ExportLicenceResponse {
    private Long id;
    private String licenceNumber;
    private String licenceType;
    private String regime;
    private String authority;
    private String eccnOrUsmlCategory;
    private String destinationCountry;
    private String endUserName;
    private boolean endUserScreened;
    private String screeningStatus;
    private String screeningNotes;
    private Integer authorizedQty;
    private Integer usedQty;
    private Integer remainingQty;
    private BigDecimal authorizedValue;
    private BigDecimal usedValue;
    private BigDecimal remainingValue;
    private String currency;
    private LocalDate issueDate;
    private LocalDate expiryDate;
    private String status;
    private boolean expired;
    private String notes;
    private String createdBy;
    private LocalDateTime createdAt;
}
