package com.aerospace.auth_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

// Second independent inspector identifies with EITHER username OR a scanned badge number —
// plus their own password in both cases. Bound to one exact orderId + stageLogId.
@Data
public class RiiCosignRequest {
    private String username;
    private String badgeNumber;

    @NotBlank(message = "RII inspector password is required")
    private String password;

    @NotNull(message = "Production order ID is required")
    private Long orderId;

    @NotNull(message = "Stage log ID is required")
    private Long stageLogId;
}