package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CapaTransitionRequest {
    private String rootCause;
    private String correctiveAction;
    private String preventiveAction;
    private String verificationRemarks;

    @NotBlank(message = "Remarks are required for traceability")
    private String remarks;

     // Filled in by CapaController from the JWT; whatever the browser sends is overwritten.
    private String actor;         // display name, e.g. "Rahul Mehta"
    private String actorUsername; // login id,     e.g. "mgr.rahul"
}
