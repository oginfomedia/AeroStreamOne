package com.aerospace.qa_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.qa_service.dto.CocGenerateRequest;
import com.aerospace.qa_service.dto.CocResponse;
import com.aerospace.qa_service.entity.CertificateOfConformance;
import com.aerospace.qa_service.entity.InspectionReport;
import com.aerospace.qa_service.repository.CertificateOfConformanceRepository;
import com.aerospace.qa_service.repository.InspectionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CocServiceImplSignatureTest {

    @Mock private CertificateOfConformanceRepository cocRepository;
    @Mock private InspectionRepository inspectionRepository;
    @Mock private DocumentSequenceService documentSequenceService;

    @InjectMocks private CocServiceImpl cocService;

    private InspectionReport report;
    private CocGenerateRequest request;
    // Simulates the DB row: whatever save() received is what findById() returns later
    private final AtomicReference<CertificateOfConformance> db = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        report = new InspectionReport();
        report.setId(55L);
        report.setPartId(101L);
        report.setBatchNumber("BATCH-2026-001");
        report.setApprovedQty(40);

        request = new CocGenerateRequest();
        request.setInspectionReportId(55L);
        request.setPartName("Turbine Blade");
        request.setSkuCode("TB-01");
        request.setPoNumber("PO-2026-0042");
        request.setCertifyingStandard("AS9100D");
        request.setIssuedByUsername("sneha.qa");
        request.setIssuedBy("Sneha Kulkarni");
    }

    private void stubIssue() {
        when(cocRepository.findByInspectionReportId(55L)).thenReturn(Optional.empty());
        when(inspectionRepository.findById(55L)).thenReturn(Optional.of(report));
        when(documentSequenceService.generate("COC")).thenReturn("COC-0009");
        when(cocRepository.save(any(CertificateOfConformance.class))).thenAnswer(inv -> {
            CertificateOfConformance c = inv.getArgument(0);
            c.setId(9L);
            db.set(c);
            return c;
        });
    }

    private CocResponse issueThenStubLookup() {
        stubIssue();
        CocResponse res = cocService.generate(request);
        when(cocRepository.findById(9L)).thenAnswer(inv -> Optional.of(db.get()));
        return res;
    }

    @Test
    void generate_setsV2Hash_issuerFromRequest_andStoresSignedTime() {
        stubIssue();
        CocResponse res = cocService.generate(request);

        assertEquals(2, res.getSignatureVersion());
        assertTrue(res.getSignatureHash().matches("^[0-9a-f]{64}$"));
        assertEquals("sneha.qa", res.getIssuedByUsername());
        assertEquals("Sneha Kulkarni", res.getIssuedBy());
        assertNotNull(res.getIssuedAt(), "issuedAt must be stored (it used to be hashed but never saved)");
        assertEquals(0, res.getIssuedAt().getNano() % 1000, "issuedAt truncated to microseconds");
        assertEquals(cocService.computeSignatureHashV2(db.get()), res.getSignatureHash());
    }

    @Test
    void prePersist_doesNotOverwriteSignedIssuedAt() {
        LocalDateTime signed = LocalDateTime.of(2026, 12, 7, 10, 30, 0, 123_456_000);
        CertificateOfConformance c = CertificateOfConformance.builder().issuedAt(signed).build();
        // @PrePersist is protected; call it the way JPA would
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(c, "onCreate");
        assertEquals(signed, c.getIssuedAt());
    }

    @Test
    void verify_unchangedCertificate_isValid() {
        issueThenStubLookup();
        assertEquals(Boolean.TRUE, cocService.verifySignature(9L).getSignatureValid());
    }

    @Test
    void verify_changedQuantity_isInvalid() {
        issueThenStubLookup();
        db.get().setQuantityCertified(400);
        assertEquals(Boolean.FALSE, cocService.verifySignature(9L).getSignatureValid());
    }

    @Test
    void verify_changedBatch_isInvalid() {
        issueThenStubLookup();
        db.get().setBatchNumber("BATCH-OTHER");
        assertEquals(Boolean.FALSE, cocService.verifySignature(9L).getSignatureValid());
    }

    @Test
    void verify_changedPoNumber_isInvalid() {
        issueThenStubLookup();
        db.get().setPoNumber("PO-TAMPERED");
        assertEquals(Boolean.FALSE, cocService.verifySignature(9L).getSignatureValid());
    }

    @Test
    void verify_changedIssuer_isInvalid() {
        issueThenStubLookup();
        db.get().setIssuedByUsername("someone.else");
        assertEquals(Boolean.FALSE, cocService.verifySignature(9L).getSignatureValid());
    }

    @Test
    void legacyV1Certificate_reportedAsNotReverifiable() {
        CertificateOfConformance legacy = CertificateOfConformance.builder()
                .id(3L).cocNumber("COC-0001").partId(101L).batchNumber("B-OLD").quantityCertified(10)
                .inspectionReport(report).issuedBy("QA").issuedAt(LocalDateTime.now())
                .signatureHash("a".repeat(64)).signatureVersion(1)
                .build();
        when(cocRepository.findById(3L)).thenReturn(Optional.of(legacy));

        CocResponse res = cocService.verifySignature(3L);
        assertNull(res.getSignatureValid());
        assertEquals(1, res.getSignatureVersion());
    }

    @Test
    void noAuthenticatedIssuer_rejected() {
        when(cocRepository.findByInspectionReportId(55L)).thenReturn(Optional.empty());
        request.setIssuedByUsername(null);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> cocService.generate(request));
        assertTrue(ex.getMessage().contains("no authenticated issuer"));
        verify(cocRepository, never()).save(any());
    }

    @Test
    void existingCertificate_returnedUnchanged_idempotent() {
        CertificateOfConformance existing = CertificateOfConformance.builder()
                .id(9L).cocNumber("COC-0009").partId(101L).batchNumber("BATCH-2026-001").quantityCertified(40)
                .inspectionReport(report).issuedBy("Sneha Kulkarni").issuedByUsername("sneha.qa")
                .signatureHash("b".repeat(64)).signatureVersion(2)
                .build();
        when(cocRepository.findByInspectionReportId(55L)).thenReturn(Optional.of(existing));
        request.setIssuedByUsername("rahul.mgr"); // a different user viewing it later

        CocResponse res = cocService.generate(request);
        assertEquals("sneha.qa", res.getIssuedByUsername());
        verify(cocRepository, never()).save(any());
    }

    @Test
    void zeroApprovedQty_rejected() {
        when(cocRepository.findByInspectionReportId(55L)).thenReturn(Optional.empty());
        when(inspectionRepository.findById(55L)).thenReturn(Optional.of(report));
        report.setApprovedQty(0);

        assertThrows(IllegalStateException.class, () -> cocService.generate(request));
    }
}
