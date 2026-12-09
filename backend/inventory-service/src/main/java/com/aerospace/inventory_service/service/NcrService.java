package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.DispositionRequest;
import com.aerospace.inventory_service.dto.MrbDecisionRequest;
import com.aerospace.inventory_service.dto.NcrResponse;
import com.aerospace.inventory_service.security.Signer;

import java.util.List;

public interface NcrService {
    List<NcrResponse> getAll(String status);
    NcrResponse getById(Long id);

    // RETURN_TO_VENDOR / SCRAP: executed immediately (single QA signature).
    // USE_AS_IS / REWORK: only PROPOSED — NCR goes to PENDING_MRB_APPROVAL, no stock moves yet.
    NcrResponse disposition(Long id, DispositionRequest request, Signer signer);

    // MRB second signer: a different person, and between the two of them one must be QA and
    // one Engineering/Manager. Approve executes the stock move; reject sends the NCR back to OPEN.
    NcrResponse approveMrb(Long id, MrbDecisionRequest request, Signer signer);
    NcrResponse rejectMrb(Long id, MrbDecisionRequest request, Signer signer);

    // Recomputes the stored SHA-256 signatures and reports whether they still match.
    NcrResponse verifySignature(Long id);
}
