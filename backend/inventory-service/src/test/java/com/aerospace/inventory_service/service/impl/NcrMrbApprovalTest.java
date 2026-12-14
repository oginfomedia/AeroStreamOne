package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.DispositionRequest;
import com.aerospace.inventory_service.dto.MrbDecisionRequest;
import com.aerospace.inventory_service.dto.NcrResponse;
import com.aerospace.inventory_service.entity.NcrStatus;
import com.aerospace.inventory_service.entity.NonConformanceReport;
import com.aerospace.inventory_service.entity.StockBalance;
import com.aerospace.inventory_service.entity.StockStatus;
import com.aerospace.inventory_service.mapper.NcrMapper;
import com.aerospace.inventory_service.repository.CapaRepository;
import com.aerospace.inventory_service.repository.NcrRepository;
import com.aerospace.inventory_service.repository.StockBalanceRepository;
import com.aerospace.inventory_service.security.Signer;
import com.aerospace.inventory_service.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// AS9100 §8.7 MRB rules on NcrServiceImpl: two different people, one QA + one Engineering/Manager,
// and the stored signatures can be re-verified.
class NcrMrbApprovalTest {

    private final NcrRepository ncrRepository = mock(NcrRepository.class);
    private final StockBalanceRepository balanceRepository = mock(StockBalanceRepository.class);
    private final CapaRepository capaRepository = mock(CapaRepository.class);
    private NcrServiceImpl service;
    private NonConformanceReport ncr;

    private static final Signer QA = new Signer("qa.priya", "Priya Sharma", Set.of("QA_INSPECTOR"));
    private static final Signer ENG = new Signer("eng.rahul", "Rahul Mehta", Set.of("PRODUCTION_ENGINEER"));
    private static final Signer MGR1 = new Signer("mgr.anita", "Anita Rao", Set.of("MANAGER"));
    private static final Signer MGR2 = new Signer("mgr.vikram", "Vikram Joshi", Set.of("MANAGER"));

    @BeforeEach
    void setUp() {
        service = new NcrServiceImpl(ncrRepository, balanceRepository, mock(TransactionService.class),
                new NcrMapper(), null, null, capaRepository);
        ncr = NonConformanceReport.builder().id(1L).ncrNumber("NCR-001").partId(10L)
                .batchNumber("B-1").quantity(5).status(NcrStatus.OPEN).build();
        StockBalance rejected = StockBalance.builder().id(99L).partId(10L).batchNumber("B-1")
                .status(StockStatus.REJECTED).quantity(5).build();

        when(ncrRepository.lockById(1L)).thenAnswer(i -> Optional.of(ncr));
        when(ncrRepository.findById(1L)).thenAnswer(i -> Optional.of(ncr));
        when(ncrRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(capaRepository.findByNcrIdOrderByCreatedAtDesc(anyLong())).thenReturn(List.of());
        // NcrServiceImpl now handles a batch split across several bins, so it reads every row.
        when(balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(10L, "B-1", StockStatus.REJECTED))
                .thenReturn(List.of(rejected));
        when(balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(10L, "B-1", StockStatus.APPROVED))
                .thenReturn(List.of());
        when(balanceRepository.lockById(99L)).thenReturn(Optional.of(rejected));
    }

    private void propose(Signer by) {
        DispositionRequest req = new DispositionRequest();
        req.setDispositionType("USE_AS_IS");
        req.setRemarks("within tolerance after review");
        req.setCustomerConcessionRef("CONC-001");
        service.disposition(1L, req, by);
    }

    private static MrbDecisionRequest remarks() {
        MrbDecisionRequest r = new MrbDecisionRequest();
        r.setRemarks("engineering agrees");
        return r;
    }

    @Test
    void qaProposesEngineerApproves_isDispositionedAndSignaturesVerify() {
        propose(QA);
        assertEquals(NcrStatus.PENDING_MRB_APPROVAL, ncr.getStatus());
        assertEquals("QA_INSPECTOR", ncr.getDispositionedByRoles());

        NcrResponse res = service.approveMrb(1L, remarks(), ENG);
        assertEquals("DISPOSITIONED", res.getStatus());

        NcrResponse verified = service.verifySignature(1L);
        assertTrue(verified.getDispositionSignatureValid());
        assertTrue(verified.getMrbApprovalSignatureValid());
    }

    @Test
    void twoManagersWithoutQa_isRefused() {
        propose(MGR1);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.approveMrb(1L, remarks(), MGR2));
        assertTrue(ex.getMessage().contains("QA signer"));
        assertEquals(NcrStatus.PENDING_MRB_APPROVAL, ncr.getStatus());
    }

    @Test
    void managerProposesQaApproves_isAllowed() {
        propose(MGR1);
        assertEquals("DISPOSITIONED", service.approveMrb(1L, remarks(), QA).getStatus());
    }

    @Test
    void samePersonCannotApproveOwnProposal() {
        propose(QA);
        Signer sameQaAlsoManager = new Signer("qa.priya", "Priya Sharma", Set.of("QA_INSPECTOR", "MANAGER"));
        assertThrows(IllegalStateException.class, () -> service.approveMrb(1L, remarks(), sameQaAlsoManager));
    }

    @Test
    void editingRecordAfterSigning_failsVerification() {
        propose(QA);
        service.approveMrb(1L, remarks(), ENG);
        ncr.setDispositionRemarks("changed later");
        assertFalse(service.verifySignature(1L).getDispositionSignatureValid());
    }

    @Test
    void legacyRecord_isFlaggedAndNotVerified() {
        ncr.setStatus(NcrStatus.DISPOSITIONED);
        ncr.setDispositionedBy("someone typed this");
        ncr.setSignatureVersion(1);
        NcrResponse res = service.verifySignature(1L);
        assertTrue(res.getLegacyUnverifiedSigner());
        assertNull(res.getDispositionSignatureValid());
    }
}
