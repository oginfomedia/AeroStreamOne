package com.aerospace.procurement_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ExportLicenceRequest {

    @NotBlank(message = "Licence number is required")
    @Size(max = 100)
    private String licenceNumber;

    @NotBlank(message = "Licence type is required")
    @Size(max = 30)
    private String licenceType; // DSP_5 | DSP_73 | TAA | BIS_EAR | EXEMPTION

    @NotBlank(message = "Regime is required (ITAR or EAR)")
    @Size(max = 20)
    private String regime; // ITAR | EAR

    @Size(max = 100)
    private String authority;

    @Size(max = 100)
    private String eccnOrUsmlCategory;

    @Size(max = 60)
    private String destinationCountry;

    @Size(max = 255)
    private String endUserName;

    private Boolean endUserScreened;

    @Size(max = 30)
    private String screeningStatus; // PENDING | CLEAR | HOLD | DENIED

    @Size(max = 1000)
    private String screeningNotes;

    @Positive(message = "Authorized quantity must be positive")
    private Integer authorizedQty;

    @Positive(message = "Authorized value must be positive")
    private BigDecimal authorizedValue;

    @Size(max = 10)
    private String currency;

    private LocalDate issueDate;

    @NotNull(message = "Expiry date is required")
    private LocalDate expiryDate;

    @Size(max = 30)
    private String status;

    @Size(max = 2000)
    private String notes;
}
