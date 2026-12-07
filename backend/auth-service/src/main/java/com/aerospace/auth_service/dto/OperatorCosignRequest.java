package com.aerospace.auth_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

// Operator identifies with EITHER username OR a scanned badge number — plus their password
// in both cases (a badge alone could be used by whoever picks it up).
@Data
public class OperatorCosignRequest {
    private String username;
    private String badgeNumber;

    @NotBlank(message = "Operator password is required")
    private String password;

    // The exact batch being released — baked into the token so it can't be reused for another one
    @NotNull(message = "Part ID is required")
    private Long partId;

    @NotBlank(message = "Batch number is required")
    private String batchNumber;
}
