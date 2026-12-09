package com.aerospace.procurement_service.service;

import com.aerospace.procurement_service.dto.ScarDTOs.*;
import com.aerospace.procurement_service.entity.Supplier;

import java.util.List;

public interface ScarService {

    // Called from the incoming-QA Kafka loop (PurchaseOrderServiceImpl.applyQaOutcome)
    // whenever material on a PO is rejected. Idempotent per NCR + batch. Always
    // re-scores the supplier, and may auto-suspend it (see recalculate rules).
    ScarResponse createAutoScarIfNeeded(Supplier supplier, String poNumber, String skuCode,
                                        String batchNumber, String ncrNumber, int rejectedQty);

    List<ScarResponse> getAllScars();

    List<ScarResponse> getScarsForSupplier(Long supplierId);

    ScarResponse respondToScar(Long scarId, Long supplierId, ScarRespondRequest req, String actor);

    ScarResponse verifyScar(Long scarId, ScarVerifyRequest req, String actor);

    // Re-scores OTD% / PPM / open SCARs and the risk level. Never auto-suspends — only a
    // new quality rejection can do that (see createAutoScarIfNeeded).
    SupplierScorecard recalculateScorecard(Long supplierId);

    SupplierScorecard getScorecard(Long supplierId);

    Supplier liftAslSuspension(Long supplierId, String actor);
}
