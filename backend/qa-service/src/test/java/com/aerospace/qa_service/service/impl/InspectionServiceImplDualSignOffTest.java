package com.aerospace.qa_service.service.impl;

import com.aerospace.qa_service.dto.InspectionRequestDTO;
import com.aerospace.qa_service.dto.InspectionResponseDTO;
import com.aerospace.qa_service.entity.InspectionReport;
import com.aerospace.qa_service.entity.QADecision;
import com.aerospace.qa_service.event.producer.QAProducer;
import com.aerospace.qa_service.repository.InspectionRepository;
import com.aerospace.qa_service.security.OperatorSignOffVerifier;
import com.aerospace.qa_service.security.OperatorSignOffVerifier.VerifiedOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspectionServiceImplDualSignOffTest {

    @Mock
    private InspectionRepository inspectionRepository;
    @Mock
    private QAProducer qaProducer;
    @Mock
    private OperatorSignOffVerifier operatorSignOffVerifier;

    @InjectMocks
    private InspectionServiceImpl inspectionService;

    private InspectionRequestDTO validApproveRequest;

    @BeforeEach
    void setUp() {
        validApproveRequest = new InspectionRequestDTO();
        validApproveRequest.setPartId(1L);
        validApproveRequest.setBatchNumber("BATCH-2026-001");
        validApproveRequest.setApprovedQty(10);
        validApproveRequest.setRejectedQty(0);
        validApproveRequest.setTotalQuantity(10);
        validApproveRequest.setRemarks("Dimensional checks OK");
        validApproveRequest.setOperatorSignOffToken("cosign-token");
        // both set from the JWT by the controller
        validApproveRequest.setInspectorUsername("sneha.qa");
        validApproveRequest.setInspectorName("Sneha Kulkarni");
        validApproveRequest.setQaBadgeNumber("QA-88");
    }

    private void operatorVerifiesAs(String username, String badge) {
        operatorVerifiesAs(username, null, badge);
    }

    private void operatorVerifiesAs(String username, String fullName, String badge) {
        when(operatorSignOffVerifier.verify("cosign-token", "sneha.qa", 1L, "BATCH-2026-001"))
                .thenReturn(new VerifiedOperator(username, fullName, badge));
    }

    private void stubSaveAndPublish(long id) {
        when(inspectionRepository.save(any(InspectionReport.class))).thenAnswer(inv -> {
            InspectionReport r = inv.getArgument(0);
            r.setId(id);
            r.setInspectedAt(LocalDateTime.now());
            return r;
        });
        when(qaProducer.publishQAResult(any())).thenReturn(true);
    }

    @Test
    void approval_blockedWithoutOperatorVerification() {
        validApproveRequest.setOperatorSignOffToken(null);
        validApproveRequest.setOperatorName("Typed Name Only"); // typed text is not enough
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> inspectionService.submitDecision(validApproveRequest));
        assertTrue(ex.getMessage().contains("operator must verify by login or badge scan"));
    }

    @Test
    void approval_blockedWithoutQaBadge() {
        validApproveRequest.setQaBadgeNumber(null);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> inspectionService.submitDecision(validApproveRequest));
        assertTrue(ex.getMessage().contains("QA Inspector Name and QA Badge Number are mandatory"));
    }

    @Test
    void approval_blockedWhenVerifiedOperatorIsTheQaUser() {
        operatorVerifiesAs("SNEHA.QA", "OP-1");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> inspectionService.submitDecision(validApproveRequest));
        assertTrue(ex.getMessage().contains("Separation of Duties"));
    }

    @Test
    void approval_blockedWhenNoStampAndOperatorHasNoBadge() {
        operatorVerifiesAs("rahul.op", null);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> inspectionService.submitDecision(validApproveRequest));
        assertTrue(ex.getMessage().contains("Operator Stamp Code is mandatory"));
    }

    @Test
    void approval_usesVerifiedIdentity_notTypedName_andBadgeAsStamp() {
        validApproveRequest.setOperatorName("Fake Typed Name");
        validApproveRequest.setOperatorUsername("fake.user");
        operatorVerifiesAs("rahul.op", "OP-104");
        stubSaveAndPublish(100L);

        InspectionResponseDTO res = inspectionService.submitDecision(validApproveRequest);
        assertEquals(QADecision.APPROVED.name(), res.getDecision());
        assertEquals("rahul.op", res.getOperatorName());      // no full name → username shown
        assertEquals("rahul.op", res.getOperatorUsername());
        assertEquals("sneha.qa", res.getInspectorUsername());
        assertEquals("Sneha Kulkarni", res.getInspectorName());
        assertEquals("OP-104", res.getOperatorStampCode());
        assertEquals("QA-88", res.getQaBadgeNumber());
        assertNotNull(res.getOperatorSignedAt());
        assertNotNull(res.getQaSignedAt());
    }

    @Test
    void approval_recordsOperatorFullName_whenAvailable() {
        operatorVerifiesAs("rahul.op", "Rahul Patil", "OP-104");
        stubSaveAndPublish(101L);

        InspectionResponseDTO res = inspectionService.submitDecision(validApproveRequest);
        assertEquals("Rahul Patil", res.getOperatorName());
        assertEquals("rahul.op", res.getOperatorUsername());
    }

    @Test
    void sameFullName_differentPeople_isAllowed() {
        // Two different people can share a name — separation is checked on usernames
        validApproveRequest.setInspectorName("Rahul Patil");
        operatorVerifiesAs("rahul.op", "Rahul Patil", "OP-104");
        stubSaveAndPublish(102L);

        assertEquals(QADecision.APPROVED.name(), inspectionService.submitDecision(validApproveRequest).getDecision());
    }

    @Test
    void partialApproval_alsoRequiresOperatorVerification() {
        validApproveRequest.setApprovedQty(6);
        validApproveRequest.setRejectedQty(4);
        validApproveRequest.setOperatorSignOffToken("");
        assertThrows(IllegalArgumentException.class,
                () -> inspectionService.submitDecision(validApproveRequest));
    }

    @Test
    void fullRejection_needsNoSignOff_andDropsUnverifiedOperatorText() {
        InspectionRequestDTO rejectDto = new InspectionRequestDTO();
        rejectDto.setPartId(1L);
        rejectDto.setBatchNumber("BATCH-2026-002");
        rejectDto.setApprovedQty(0);
        rejectDto.setRejectedQty(5);
        rejectDto.setTotalQuantity(5);
        rejectDto.setRemarks("Surface cracks found");
        rejectDto.setInspectorUsername("sneha.qa");
        rejectDto.setInspectorName("Sneha Kulkarni");
        rejectDto.setOperatorName("Typed Name");
        rejectDto.setOperatorUsername("typed.user");
        stubSaveAndPublish(99L);

        InspectionResponseDTO res = inspectionService.submitDecision(rejectDto);
        assertEquals(QADecision.REJECTED.name(), res.getDecision());
        assertNull(res.getOperatorName());
        assertNull(res.getOperatorUsername());
        assertNull(res.getOperatorSignedAt());
        verifyNoInteractions(operatorSignOffVerifier);
    }
}
