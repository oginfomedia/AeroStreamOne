package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.dto.CapaEffectivenessRequest;
import com.aerospace.inventory_service.dto.CapaOpenRequest;
import com.aerospace.inventory_service.dto.CapaResponse;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.event.producer.InventoryProducer;
import com.aerospace.inventory_service.repository.*;
import com.aerospace.inventory_service.service.CapaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Module 3 / Step 3D — Quality Audits, findings → CAPA, standalone CAPA, effectiveness check.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QualityAuditAndStandaloneCapaTest {

    @Mock QualityAuditRepository auditRepository;
    @Mock QualityAuditFindingRepository findingRepository;
    @Mock CapaRepository capaRepository;
    @Mock CapaHistoryRepository historyRepository;
    @Mock NcrRepository ncrRepository;
    @Mock DocumentSequenceService documentSequenceService;
    @Mock InventoryProducer inventoryProducer;
    @Mock CapaService capaServiceMock;

    QualityAuditServiceImpl auditService;
    CapaServiceImpl capaService;
    QualityAudit audit;

    @BeforeEach
    void setUp() {
        capaService = new CapaServiceImpl(capaRepository, historyRepository, ncrRepository, documentSequenceService, inventoryProducer);
        auditService = new QualityAuditServiceImpl(auditRepository, findingRepository, capaRepository, capaServiceMock, documentSequenceService);
        when(documentSequenceService.generate(anyString())).thenAnswer(i -> i.getArgument(0) + "-0001");
        when(auditRepository.save(any(QualityAudit.class))).thenAnswer(i -> { QualityAudit a = i.getArgument(0); if (a.getId() == null) a.setId(1L); return a; });
        when(findingRepository.save(any(QualityAuditFinding.class))).thenAnswer(i -> i.getArgument(0));
        when(capaRepository.save(any(CapaRecord.class))).thenAnswer(i -> { CapaRecord c = i.getArgument(0); if (c.getId() == null) c.setId(50L); return c; });
        when(historyRepository.findByCapaRecordIdOrderByOccurredAtAsc(anyLong())).thenReturn(List.of());
        audit = QualityAudit.builder().id(1L).auditNumber("AUD-1").auditType("INTERNAL_AS9100").title("T")
                .leadAuditor("L").plannedDate(LocalDateTime.now()).status("IN_PROGRESS").build();
        when(auditRepository.findById(1L)).thenReturn(Optional.of(audit));
    }

    private QualityAuditFinding finding(long id, String sev, String status, Long capaId) {
        QualityAuditFinding f = QualityAuditFinding.builder().id(id).audit(audit).findingNumber("FND-" + id)
                .clauseRef("8.5.1").severity(sev).description("desc " + id).status(status).linkedCapaId(capaId).build();
        when(findingRepository.findById(id)).thenReturn(Optional.of(f));
        return f;
    }

    // ── audit close gate ─────────────────────────────────────────────────────

    @Test
    void closeAudit_withOpenMajorNc_rejected() {
        QualityAuditFinding f = finding(1, "MAJOR_NC", "CAPA_RAISED", 5L);
        when(findingRepository.findByAuditIdOrderByIdAsc(1L)).thenReturn(List.of(f));
        assertThrows(IllegalStateException.class, () -> auditService.updateAuditStatus(1L, "CLOSED", null));
    }

    @Test
    void closeAudit_withOnlyOfiOpen_allowed() {
        QualityAuditFinding f = finding(1, "OFI", "OPEN", null);
        when(findingRepository.findByAuditIdOrderByIdAsc(1L)).thenReturn(List.of(f));
        assertEquals("CLOSED", auditService.updateAuditStatus(1L, "closed", null).getStatus());
    }

    @Test
    void addFinding_toClosedAudit_rejected() {
        audit.setStatus("CLOSED");
        var dto = new com.aerospace.inventory_service.dto.AuditFindingRequestDTO();
        dto.setClauseRef("7.1"); dto.setSeverity("MINOR_NC"); dto.setDescription("x");
        assertThrows(IllegalStateException.class, () -> auditService.addFinding(1L, dto));
    }

    // BUG-revealing: status is free text — any value is stored.
    @Test
    void BUG_updateStatus_unknownValue_rejected() {
        when(findingRepository.findByAuditIdOrderByIdAsc(1L)).thenReturn(List.of());
        assertThrows(IllegalArgumentException.class, () -> auditService.updateAuditStatus(1L, "BANANA", null));
    }

    // BUG-revealing: no state machine — a CLOSED audit can be re-opened to PLANNED.
    @Test
    void BUG_closedAudit_cannotBeReopened() {
        audit.setStatus("CLOSED");
        when(findingRepository.findByAuditIdOrderByIdAsc(1L)).thenReturn(List.of());
        assertThrows(IllegalStateException.class, () -> auditService.updateAuditStatus(1L, "PLANNED", null));
    }

    // BUG-revealing: missing "status" in body → NullPointerException (HTTP 500 instead of 400).
    @Test
    void BUG_updateStatus_null_givesCleanValidationError() {
        assertThrows(IllegalArgumentException.class, () -> auditService.updateAuditStatus(1L, null, null));
    }

    // BUG-revealing: severity is free text — "MAJOR" is accepted and then silently ignored by the close gate.
    @Test
    void BUG_addFinding_invalidSeverity_rejected() {
        var dto = new com.aerospace.inventory_service.dto.AuditFindingRequestDTO();
        dto.setClauseRef("7.1"); dto.setSeverity("MAJOR"); dto.setDescription("x");
        assertThrows(IllegalArgumentException.class, () -> auditService.addFinding(1L, dto));
    }

    // ── raise CAPA from finding ──────────────────────────────────────────────

    @Test
    void raiseCapa_defaultsTypeAndLinksFinding() {
        finding(1, "MAJOR_NC", "OPEN", null);
        when(capaServiceMock.openStandaloneCapa(any())).thenAnswer(i -> {
            CapaOpenRequest r = i.getArgument(0);
            assertEquals("CORRECTIVE", r.getCapaType());
            assertEquals("AUDIT_FINDING", r.getSourceType());
            assertEquals("AUD-1 / FND-1", r.getSourceRef());
            assertEquals(1L, r.getAuditFindingId());
            return CapaResponse.builder().id(77L).capaNumber("CAPA-77").build();
        });
        var f = auditService.raiseCapaFromFinding(1L, null, "qa");
        assertEquals("CAPA_RAISED", f.getStatus());
        assertEquals("CAPA-77", f.getLinkedCapaNumber());
    }

    @Test
    void raiseCapa_ofiDefaultsToPreventive() {
        finding(2, "OFI", "OPEN", null);
        when(capaServiceMock.openStandaloneCapa(any())).thenAnswer(i -> {
            assertEquals("PREVENTIVE", ((CapaOpenRequest) i.getArgument(0)).getCapaType());
            return CapaResponse.builder().id(78L).capaNumber("CAPA-78").build();
        });
        auditService.raiseCapaFromFinding(2L, null, "qa");
    }

    @Test
    void raiseCapa_twice_rejected() {
        finding(1, "MAJOR_NC", "CAPA_RAISED", 77L);
        assertThrows(IllegalStateException.class, () -> auditService.raiseCapaFromFinding(1L, null, "qa"));
    }

    @Test
    void raiseCapa_longDescription_titleTruncatedTo240() {
        QualityAuditFinding f = finding(3, "MINOR_NC", "OPEN", null);
        f.setDescription("x".repeat(1900));
        when(capaServiceMock.openStandaloneCapa(any())).thenAnswer(i -> {
            assertTrue(((CapaOpenRequest) i.getArgument(0)).getTitle().length() <= 250);
            return CapaResponse.builder().id(79L).capaNumber("CAPA-79").build();
        });
        auditService.raiseCapaFromFinding(3L, null, "qa");
    }

    // ── verify / close finding ───────────────────────────────────────────────

    @Test
    void verifyClose_linkedCapaNotClosed_rejected() {
        finding(1, "MAJOR_NC", "CAPA_RAISED", 77L);
        when(capaRepository.findById(77L)).thenReturn(Optional.of(CapaRecord.builder().id(77L).capaNumber("CAPA-77")
                .status(CapaStatus.IN_PROGRESS).capaType(CapaType.CORRECTIVE).build()));
        assertThrows(IllegalStateException.class, () -> auditService.verifyCloseFinding(1L, "n", "lead"));
    }

    @Test
    void verifyClose_linkedCapaClosed_ok() {
        finding(1, "MAJOR_NC", "CAPA_RAISED", 77L);
        when(capaRepository.findById(77L)).thenReturn(Optional.of(CapaRecord.builder().id(77L).capaNumber("CAPA-77")
                .status(CapaStatus.CLOSED).capaType(CapaType.CORRECTIVE).build()));
        assertEquals("VERIFIED_CLOSED", auditService.verifyCloseFinding(1L, "n", "lead").getStatus());
    }

    // BUG-revealing (AS9100 §10.2): a MAJOR non-conformance can be verified-closed with NO CAPA at all.
    @Test
    void BUG_verifyClose_majorNcWithoutCapa_rejected() {
        finding(1, "MAJOR_NC", "OPEN", null);
        assertThrows(IllegalStateException.class, () -> auditService.verifyCloseFinding(1L, null, "lead"),
                "MAJOR_NC closed without any corrective action");
    }

    // BUG-revealing: a linked CAPA that was deleted / id unknown is treated as "closed".
    @Test
    void BUG_verifyClose_linkedCapaMissing_rejected() {
        finding(1, "MINOR_NC", "CAPA_RAISED", 999L);
        when(capaRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> auditService.verifyCloseFinding(1L, null, "lead"));
    }

    // ── standalone CAPA ──────────────────────────────────────────────────────

    private CapaOpenRequest standalone(String title, String type, String src) {
        CapaOpenRequest r = new CapaOpenRequest();
        r.setTitle(title); r.setCapaType(type); r.setSourceType(src); r.setCreatedBy("qa");
        return r;
    }

    @Test
    void standaloneCapa_requiresTitle() {
        assertThrows(IllegalArgumentException.class, () -> capaService.openStandaloneCapa(standalone("  ", "PREVENTIVE", null)));
    }

    @Test
    void standaloneCapa_noNcr_mapsWithoutNpe() {
        CapaResponse r = capaService.openStandaloneCapa(standalone("Burr on edges trend", "PREVENTIVE", null));
        assertNull(r.getNcrId());
        assertEquals("STANDALONE", r.getSourceType());
        assertEquals("PENDING", r.getEffectivenessStatus());
    }

    @Test
    void standaloneCapa_invalidType_rejected() {
        assertThrows(IllegalArgumentException.class, () -> capaService.openStandaloneCapa(standalone("t", "WRONG", null)));
    }

    // BUG-revealing: sourceType is free text.
    @Test
    void BUG_standaloneCapa_unknownSourceType_rejected() {
        assertThrows(IllegalArgumentException.class, () -> capaService.openStandaloneCapa(standalone("t", "PREVENTIVE", "whatever")));
    }

    // BUG-revealing: title has no length check → >250 chars fails at the DB (HTTP 500).
    @Test
    void BUG_standaloneCapa_titleOver250_rejectedCleanly() {
        assertThrows(IllegalArgumentException.class,
                () -> capaService.openStandaloneCapa(standalone("y".repeat(300), "PREVENTIVE", null)));
    }

    // ── effectiveness ────────────────────────────────────────────────────────

    private CapaRecord capa(CapaStatus st) {
        CapaRecord c = CapaRecord.builder().id(50L).capaNumber("CAPA-50").capaType(CapaType.CORRECTIVE)
                .status(st).sourceType("STANDALONE").effectivenessStatus("PENDING").build();
        when(capaRepository.findById(50L)).thenReturn(Optional.of(c));
        return c;
    }

    private CapaEffectivenessRequest eff(boolean ok) {
        CapaEffectivenessRequest r = new CapaEffectivenessRequest();
        r.setEffective(ok); r.setNotes(" 3 months no recurrence ");
        return r;
    }

    @Test
    void effectiveness_onOpenCapa_rejected() {
        capa(CapaStatus.IN_PROGRESS);
        assertThrows(IllegalStateException.class, () -> capaService.recordEffectivenessCheck(50L, eff(true), "mgr"));
    }

    @Test
    void effectiveness_onClosedCapa_recorded() {
        capa(CapaStatus.CLOSED);
        CapaResponse r = capaService.recordEffectivenessCheck(50L, eff(true), "mgr");
        assertEquals("EFFECTIVE", r.getEffectivenessStatus());
        assertEquals("3 months no recurrence", r.getEffectivenessNotes());
        assertEquals("mgr", r.getEffectivenessCheckedBy());
    }

    // BUG-revealing: an already-decided effectiveness verdict can be silently overwritten.
    @Test
    void BUG_effectiveness_cannotBeOverwritten() {
        CapaRecord c = capa(CapaStatus.CLOSED);
        c.setEffectivenessStatus("INEFFECTIVE");
        assertThrows(IllegalStateException.class, () -> capaService.recordEffectivenessCheck(50L, eff(true), "mgr"),
                "INEFFECTIVE verdict was flipped to EFFECTIVE without trace of a new CAPA");
    }
}
