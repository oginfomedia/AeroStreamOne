package com.aerospace.procurement_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.procurement_service.dto.ScarDTOs.ScarRespondRequest;
import com.aerospace.procurement_service.dto.ScarDTOs.ScarResponse;
import com.aerospace.procurement_service.dto.ScarDTOs.SupplierScorecard;
import com.aerospace.procurement_service.entity.*;
import com.aerospace.procurement_service.exception.ResourceNotFoundException;
import com.aerospace.procurement_service.repository.PurchaseOrderRepository;
import com.aerospace.procurement_service.repository.SupplierCorrectiveActionRepository;
import com.aerospace.procurement_service.repository.SupplierRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScarServiceImplTest {

    @Mock private SupplierCorrectiveActionRepository scarRepo;
    @Mock private SupplierRepository supplierRepo;
    @Mock private PurchaseOrderRepository poRepo;
    @Mock private DocumentSequenceService documentSequenceService;

    @InjectMocks private ScarServiceImpl scarService;

    private Supplier supplier;

    @BeforeEach
    void setUp() {
        supplier = Supplier.builder().id(1L).name("Apex Forgings").vendorCode("V-APEX")
                .certificationStatus("CERTIFIED").build();
        lenient().when(supplierRepo.findById(1L)).thenReturn(Optional.of(supplier));
        lenient().when(supplierRepo.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private PurchaseOrder po(Boolean onTime, int received, int rejected) {
        POLineItem line = new POLineItem();
        line.setReceivedQuantity(received);
        line.setRejectedQuantity(rejected);
        PurchaseOrder po = new PurchaseOrder();
        po.setOnTimeDelivery(onTime);
        po.setItems(new ArrayList<>(List.of(line)));
        return po;
    }

    private void history(List<PurchaseOrder> pos, long openScars) {
        when(poRepo.findBySupplier_IdOrderByOrderDateDesc(1L)).thenReturn(pos);
        when(scarRepo.countBySupplier_IdAndStatusIn(eq(1L), anyList())).thenReturn(openScars);
    }

    @Test
    void cleanHistory_isLowRisk() {
        history(List.of(po(true, 1000, 0), po(true, 500, 0)), 0);
        SupplierScorecard sc = scarService.recalculateScorecard(1L);
        assertEquals(0, new BigDecimal("100.00").compareTo(sc.getOtdPercent()));
        assertEquals(0, sc.getDefectPpm());
        assertEquals("LOW", sc.getAslRiskLevel());
        assertFalse(sc.isAslSuspended());
    }

    @Test
    void noDeliveries_hasNoOtdFigure_andIsNotPenalised() {
        history(List.of(po(null, 0, 0)), 0);
        SupplierScorecard sc = scarService.recalculateScorecard(1L);
        assertNull(sc.getOtdPercent());
        assertEquals("LOW", sc.getAslRiskLevel());
    }

    @Test
    void lateDeliveries_belowEightyPercent_isAtRisk() {
        // 3 of 4 on time = 75 %
        history(List.of(po(true, 10, 0), po(true, 10, 0), po(true, 10, 0), po(false, 10, 0)), 0);
        SupplierScorecard sc = scarService.recalculateScorecard(1L);
        assertEquals(0, new BigDecimal("75.00").compareTo(sc.getOtdPercent()));
        assertEquals("AT_RISK", sc.getAslRiskLevel());
    }

    @Test
    void ppmAboveTwentyFiveThousand_isAtRisk() {
        history(List.of(po(true, 1000, 30)), 0); // 30,000 PPM
        SupplierScorecard sc = scarService.recalculateScorecard(1L);
        assertEquals(30_000, sc.getDefectPpm());
        assertEquals("AT_RISK", sc.getAslRiskLevel());
    }

    @Test
    void plainRecalculation_neverAutoSuspends_evenAboveSuspendThreshold() {
        history(List.of(po(true, 100, 20)), 0); // 200,000 PPM
        SupplierScorecard sc = scarService.recalculateScorecard(1L);
        assertFalse(sc.isAslSuspended());
        assertEquals("AT_RISK", sc.getAslRiskLevel());
    }

    @Test
    void newRejection_aboveFiftyThousandPpm_autoSuspendsAndRaisesScar() {
        history(List.of(po(true, 100, 20)), 1); // 200,000 PPM
        when(scarRepo.findFirstByNcrNumberAndBatchNumber("NCR-0021", "B-77")).thenReturn(Optional.empty());
        when(documentSequenceService.generate("SCAR")).thenReturn("SCAR-2026-000001");
        when(scarRepo.save(any(SupplierCorrectiveAction.class))).thenAnswer(inv -> inv.getArgument(0));

        ScarResponse scar = scarService.createAutoScarIfNeeded(supplier, "PO-2026-000018", "BOLT-M8", "B-77", "NCR-0021", 20);

        assertEquals("SCAR-2026-000001", scar.getScarNumber());
        assertEquals("OPEN", scar.getStatus());
        assertTrue(supplier.isAslSuspended());
        assertEquals("SUSPENDED", supplier.getAslRiskLevel());
    }

    @Test
    void redeliveredRejection_doesNotRaiseSecondScar() {
        SupplierCorrectiveAction existing = SupplierCorrectiveAction.builder().id(5L).scarNumber("SCAR-2026-000001")
                .supplier(supplier).poNumber("PO-1").skuCode("BOLT-M8").ncrNumber("NCR-0021").batchNumber("B-77")
                .rejectedQuantity(20).status(ScarStatus.OPEN).build();
        when(scarRepo.findFirstByNcrNumberAndBatchNumber("NCR-0021", "B-77")).thenReturn(Optional.of(existing));

        ScarResponse scar = scarService.createAutoScarIfNeeded(supplier, "PO-1", "BOLT-M8", "B-77", "NCR-0021", 20);

        assertEquals("SCAR-2026-000001", scar.getScarNumber());
        verify(scarRepo, never()).save(any());
        verify(documentSequenceService, never()).generate(anyString());
    }

    @Test
    void threeOpenScars_onNewRejection_suspendsEvenWithLowPpm() {
        history(List.of(po(true, 100_000, 30)), 3); // 300 PPM, but 3 open SCARs
        when(scarRepo.findFirstByNcrNumberAndBatchNumber(any(), any())).thenReturn(Optional.empty());
        when(documentSequenceService.generate("SCAR")).thenReturn("SCAR-2026-000004");
        when(scarRepo.save(any(SupplierCorrectiveAction.class))).thenAnswer(inv -> inv.getArgument(0));

        scarService.createAutoScarIfNeeded(supplier, "PO-9", "NUT-M8", "B-9", "NCR-0030", 5);

        assertTrue(supplier.isAslSuspended());
    }

    @Test
    void liftSuspension_blockedWhileScarsOpen() {
        supplier.setAslSuspended(true);
        SupplierCorrectiveAction openScar = SupplierCorrectiveAction.builder()
                .id(1L).scarNumber("SCAR-2026-000001").status(ScarStatus.OPEN).supplier(supplier).build();
        when(scarRepo.findBySupplier_IdAndStatusInOrderByCreatedAtAsc(eq(1L), anyList())).thenReturn(List.of(openScar));
        assertThrows(IllegalStateException.class, () -> scarService.liftAslSuspension(1L, "qa.lead"));
        assertTrue(supplier.isAslSuspended());
    }

    @Test
    void liftSuspension_withNoOpenScars_restoresRiskFromFigures() {
        supplier.setAslSuspended(true);
        history(List.of(po(true, 100, 20)), 0); // still 200,000 PPM lifetime
        scarService.liftAslSuspension(1L, "qa.lead");
        assertFalse(supplier.isAslSuspended());
        assertEquals("AT_RISK", supplier.getAslRiskLevel()); // not snapped back to SUSPENDED
    }

    @Test
    void supplierCannotRespondToAnotherSuppliersScar() {
        SupplierCorrectiveAction scar = SupplierCorrectiveAction.builder().id(7L).scarNumber("SCAR-2026-000007")
                .supplier(supplier).status(ScarStatus.OPEN).build();
        when(scarRepo.findById(7L)).thenReturn(Optional.of(scar));
        ScarRespondRequest req = new ScarRespondRequest();
        req.setRootCause("x");
        req.setCorrectiveAction("y");
        assertThrows(ResourceNotFoundException.class, () -> scarService.respondToScar(7L, 99L, req, "other.supplier"));
        assertEquals(ScarStatus.OPEN, scar.getStatus());
    }
}
