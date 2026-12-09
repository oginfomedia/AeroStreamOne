package com.aerospace.inventory_service.dto;

import lombok.Data;

// Body of the MRB second-approver approve / reject calls. The approver's identity comes
// from the JWT, never from this body.
@Data
public class MrbDecisionRequest {
    private String remarks;
}