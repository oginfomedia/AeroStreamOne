package com.aerospace.procurement_service.service.impl;

import com.aerospace.procurement_service.entity.PRStatus;
import com.aerospace.procurement_service.entity.PurchaseRequisition;
import com.aerospace.procurement_service.repository.PurchaseOrderRepository;
import com.aerospace.procurement_service.repository.PurchaseRequisitionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/** Regression E2E M-05: an open PR (e.g. a converted MRP planned order) must be reported as MRP supply. */
@ExtendWith(MockitoExtension.class)
class MrpSupplyOpenRequisitionTest {

    @Mock PurchaseOrderRepository poRepository;
    @Mock PurchaseRequisitionRepository purchaseRequisitionRepository;
    @InjectMocks PurchaseOrderServiceImpl service;

    private PurchaseRequisition pr(String no, PRStatus status, int qty) {
        PurchaseRequisition r = new PurchaseRequisition();
        r.setPrNumber(no);
        r.setSkuCode("COMP-1");
        r.setQuantityNeeded(qty);
        r.setStatus(status);
        return r;
    }

    @Test
    void openRequisitionsCountAsSupply_raisedAndCancelledDoNot() {
        when(poRepository.findAll()).thenReturn(List.of());
        when(purchaseRequisitionRepository.findAll()).thenReturn(List.of(
                pr("PR-1", PRStatus.PENDING_APPROVAL, 13),
                pr("PR-2", PRStatus.PO_RAISED, 50),
                pr("PR-3", PRStatus.CANCELLED, 70)));

        List<Map<String, Object>> supply = service.getMrpSupply();

        assertEquals(1, supply.size());
        assertEquals("COMP-1", supply.get(0).get("skuCode"));
        assertEquals(13, supply.get(0).get("openQuantity"));
    }
}
