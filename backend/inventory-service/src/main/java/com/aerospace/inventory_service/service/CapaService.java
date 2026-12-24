package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.CapaEffectivenessRequest;
import com.aerospace.inventory_service.dto.CapaOpenRequest;
import com.aerospace.inventory_service.dto.CapaResponse;
import com.aerospace.inventory_service.dto.CapaTransitionRequest;

import java.util.List;

public interface CapaService {
    CapaResponse openCapa(Long ncrId, CapaOpenRequest request);
    CapaResponse openStandaloneCapa(CapaOpenRequest request);
    CapaResponse logRootCause(Long id, CapaTransitionRequest request);
    CapaResponse planActions(Long id, CapaTransitionRequest request);
    CapaResponse startImplementation(Long id, CapaTransitionRequest request);
    CapaResponse submitForVerification(Long id, CapaTransitionRequest request);
    CapaResponse verifyAndClose(Long id, CapaTransitionRequest request);
    CapaResponse recordEffectivenessCheck(Long id, CapaEffectivenessRequest request, String checkedBy);
    CapaResponse reject(Long id, CapaTransitionRequest request);
    CapaResponse getById(Long id);
    CapaResponse verifySignature(Long id); // recomputes the closure SHA-256 and reports if it still matches
    List<CapaResponse> getByNcr(Long ncrId);
    List<CapaResponse> getAll(String status);
}
