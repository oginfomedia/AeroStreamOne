package com.aerospace.qa_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.qa_service.dto.FaiCharacteristicDTO;
import com.aerospace.qa_service.dto.FaiPerformRequestDTO;
import com.aerospace.qa_service.dto.FaiResponseDTO;
import com.aerospace.qa_service.entity.CharacteristicResult;
import com.aerospace.qa_service.entity.FaiCharacteristic;
import com.aerospace.qa_service.entity.FaiReason;
import com.aerospace.qa_service.entity.FaiRecord;
import com.aerospace.qa_service.entity.FaiResult;
import com.aerospace.qa_service.entity.FaiStatus;
import com.aerospace.qa_service.event.producer.QAProducer;
import com.aerospace.qa_service.repository.FaiRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaiServiceImplSignatureTest {

    @Mock
    private FaiRecordRepository faiRecordRepository;
    @Mock
    private DocumentSequenceService documentSequenceService;
    @Mock
    private QAProducer qaProducer;

    @InjectMocks
    private FaiServiceImpl faiService;

    private FaiRecord pendingRecord;
    private FaiPerformRequestDTO validRequest;

    @BeforeEach
    void setUp() {
        pendingRecord = FaiRecord.builder()
                .id(7L)
                .faiNumber("FAI-0007")
                .partId(101L)
                .partName("Turbine Blade")
                .skuCode("TB-01")
                .status(FaiStatus.PENDING)
                .build();

        validRequest = new FaiPerformRequestDTO();
        validRequest.setBatchNumber("BATCH-2026-01");
        validRequest.setPartRevision("Rev C");
        validRequest.setMaterialCertRef("MTR-991");
        validRequest.setInspectorUsername("sneha.qa");
        validRequest.setInspectorName("Sneha Kulkarni");
        validRequest.setEquipmentAssetTag("CMM-01");
        validRequest.setDrawingNumber("DRW-772-A");
        validRequest.setParentAssemblyPartNo("ASM-100");
        validRequest.setFaiType("FULL");
        validRequest.setPoNumber("PO-2026-0042");
        validRequest.setFaiReason("NEW_PART");
        validRequest.setRawMaterialSpec("AMS 4911");
        validRequest.setSpecialProcessRef("Heat Treat");
        validRequest.setSpecialProcessCertRef("HT-CERT-8812");
        validRequest.setFunctionalTestRef("ATP-2026-01");
        validRequest.setRemarks("All dimensions verified");
        validRequest.setOverallResult("CONFORMING");
        validRequest.setCharacteristics(List.of(
                FaiCharacteristicDTO.builder()
                        .charNo(1)
                        .balloonLocation("Sht 1 B4")
                        .cmmToolUsed("CMM-01")
                        .description("Outer diameter")
                        .requirement("150.00 +/- 0.05")
                        .measuredResult("150.02")
                        .result("PASS")
                        .remarks("Nominal")
                        .build(),
                FaiCharacteristicDTO.builder()
                        .charNo(2)
                        .balloonLocation("Sht 1 C2")
                        .cmmToolUsed("CMM-01")
                        .description("Length")
                        .requirement("50.00 +/- 0.10")
                        .measuredResult("50.01")
                        .result("PASS")
                        .remarks(null)
                        .build()
        ));
    }

    private void stubPendingAndSave() {
        when(faiRecordRepository.findById(7L)).thenReturn(Optional.of(pendingRecord));
        when(faiRecordRepository.save(any(FaiRecord.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void perform_setsVersion2AndHash() {
        stubPendingAndSave();

        FaiResponseDTO res = faiService.performFai(7L, validRequest);

        assertEquals(2, res.getSignatureVersion());
        assertNotNull(res.getSignatureHash());
        assertTrue(res.getSignatureHash().matches("^[0-9a-f]{64}$"));
    }

    @Test
    void verify_unchangedRecord_isValid() {
        stubPendingAndSave();
        faiService.performFai(7L, validRequest);

        FaiResponseDTO verified = faiService.verifySignature(7L);
        assertEquals(Boolean.TRUE, verified.getSignatureValid());
    }

    @Test
    void verify_changedMeasuredValue_isInvalid() {
        stubPendingAndSave();
        faiService.performFai(7L, validRequest);

        pendingRecord.getCharacteristics().get(0).setMeasuredResult("150.07");

        FaiResponseDTO verified = faiService.verifySignature(7L);
        assertEquals(Boolean.FALSE, verified.getSignatureValid());
    }

    @Test
    void verify_changedPoNumber_isInvalid() {
        stubPendingAndSave();
        faiService.performFai(7L, validRequest);

        pendingRecord.setPoNumber("PO-TAMPERED");

        FaiResponseDTO verified = faiService.verifySignature(7L);
        assertEquals(Boolean.FALSE, verified.getSignatureValid());
    }

    @Test
    void hash_independentOfRowOrder() {
        FaiCharacteristic row1 = FaiCharacteristic.builder()
                .charNo(1).description("OD").requirement("10").measuredResult("10").result(CharacteristicResult.PASS).build();
        FaiCharacteristic row2 = FaiCharacteristic.builder()
                .charNo(2).description("ID").requirement("5").measuredResult("5").result(CharacteristicResult.PASS).build();

        LocalDateTime ts = LocalDateTime.of(2026, 12, 7, 10, 30, 0);
        FaiRecord r1 = FaiRecord.builder()
                .id(7L).faiNumber("FAI-0007").partId(1L).faiReason(FaiReason.NEW_PART)
                .inspectorUsername("sneha.qa").inspectorName("Sneha K").performedAt(ts)
                .characteristics(List.of(row1, row2)).build();
        FaiRecord r2 = FaiRecord.builder()
                .id(7L).faiNumber("FAI-0007").partId(1L).faiReason(FaiReason.NEW_PART)
                .inspectorUsername("sneha.qa").inspectorName("Sneha K").performedAt(ts)
                .characteristics(List.of(row2, row1)).build();

        assertEquals(faiService.computeSignatureHashV2(r1), faiService.computeSignatureHashV2(r2));
    }

    @Test
    void nullVsEmpty_differentHash() {
        LocalDateTime ts = LocalDateTime.of(2026, 12, 7, 10, 30, 0);
        FaiRecord withNull = FaiRecord.builder()
                .id(7L).faiNumber("FAI-0007").partId(1L).remarks(null).performedAt(ts).build();
        FaiRecord withEmpty = FaiRecord.builder()
                .id(7L).faiNumber("FAI-0007").partId(1L).remarks("").performedAt(ts).build();

        assertNotEquals(faiService.computeSignatureHashV2(withNull), faiService.computeSignatureHashV2(withEmpty));
    }

    @Test
    void legacyV1Record_reportedAsNotReverifiable() throws Exception {
        // Real v1 hashes used a nanosecond timestamp that Postgres truncated, so they can't
        // be recomputed: the result must be null ("cannot verify"), never a false INVALID.
        LocalDateTime ts = LocalDateTime.of(2026, 12, 1, 9, 15, 30, 123_456_700);
        String actor = "Sneha Kulkarni";
        String remarks = "Legacy FAI";
        String payload = actor + "|" + ts + "|7|1|" + remarks;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        String legacyHash = HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));

        FaiRecord legacy = FaiRecord.builder()
                .id(7L)
                .faiNumber("FAI-0001")
                .partId(101L)
                .status(FaiStatus.COMPLETE)
                .overallResult(FaiResult.CONFORMING)
                .inspectorName(actor)
                .performedAt(ts)
                .remarks(remarks)
                .signatureVersion(1)
                .signatureHash(legacyHash)
                .build();

        when(faiRecordRepository.findById(7L)).thenReturn(Optional.of(legacy));

        FaiResponseDTO verified = faiService.verifySignature(7L);
        assertNull(verified.getSignatureValid());
        assertEquals(1, verified.getSignatureVersion());
    }

    @Test
    void duplicateCharNo_rejected() {
        when(faiRecordRepository.findById(7L)).thenReturn(Optional.of(pendingRecord));
        validRequest.setCharacteristics(List.of(
                FaiCharacteristicDTO.builder().charNo(1).description("A").result("PASS").build(),
                FaiCharacteristicDTO.builder().charNo(1).description("B").result("PASS").build()
        ));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> faiService.performFai(7L, validRequest));
        assertTrue(ex.getMessage().contains("Duplicate balloon number"));
    }

    @Test
    void invalidFaiReason_rejected() {
        when(faiRecordRepository.findById(7L)).thenReturn(Optional.of(pendingRecord));
        validRequest.setFaiReason("NOT_A_VALID_REASON");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> faiService.performFai(7L, validRequest));
        assertTrue(ex.getMessage().contains("Invalid FAI reason"));
    }

    @Test
    void noAuthenticatedInspector_rejected() {
        when(faiRecordRepository.findById(7L)).thenReturn(Optional.of(pendingRecord));
        validRequest.setInspectorUsername(null);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> faiService.performFai(7L, validRequest));
        assertTrue(ex.getMessage().contains("no authenticated inspector"));
    }

    @Test
    void performedAt_truncatedToMicros() {
        stubPendingAndSave();

        FaiResponseDTO res = faiService.performFai(7L, validRequest);

        assertNotNull(res.getPerformedAt());
        assertEquals(0, res.getPerformedAt().getNano() % 1000);
    }
}
