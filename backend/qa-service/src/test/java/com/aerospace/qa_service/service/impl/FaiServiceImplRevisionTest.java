package com.aerospace.qa_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.qa_service.dto.FaiCreateRequestDTO;
import com.aerospace.qa_service.dto.FaiPerformRequestDTO;
import com.aerospace.qa_service.entity.FaiReason;
import com.aerospace.qa_service.entity.FaiRecord;
import com.aerospace.qa_service.entity.FaiStatus;
import com.aerospace.qa_service.event.producer.QAProducer;
import com.aerospace.qa_service.repository.FaiRecordRepository;
import com.aerospace.qa_service.service.CalibrationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// One FAI per part revision: auto-queued FAIs carry the revision, legacy signed FAIs with no
// revision count as revision A, and the revision can't be swapped when the FAI is signed.
@ExtendWith(MockitoExtension.class)
class FaiServiceImplRevisionTest {

    @Mock private FaiRecordRepository faiRecordRepository;
    @Mock private DocumentSequenceService documentSequenceService;
    @Mock private QAProducer qaProducer;
    @Mock private CalibrationService calibrationService;
    @InjectMocks private FaiServiceImpl faiService;

    @Test
    void autoQueue_stampsNormalizedRevision() {
        when(faiRecordRepository.existsByPartId(5L)).thenReturn(false);
        when(documentSequenceService.generate("FAI")).thenReturn("FAI-0001");

        faiService.autoQueueIfFirstArticle(5L, "Rivet", "TST-RIV-01", "B1", "PO-1", " b ");

        ArgumentCaptor<FaiRecord> saved = ArgumentCaptor.forClass(FaiRecord.class);
        verify(faiRecordRepository).save(saved.capture());
        assertEquals("B", saved.getValue().getPartRevision());
        assertEquals("FULL", saved.getValue().getFaiType());
        assertEquals(FaiReason.NEW_PART, saved.getValue().getFaiReason());
    }

    @Test
    void autoQueue_withoutRevision_defaultsToA() {
        when(faiRecordRepository.existsByPartId(5L)).thenReturn(false);
        when(documentSequenceService.generate("FAI")).thenReturn("FAI-0002");

        faiService.autoQueueIfFirstArticle(5L, "Rivet", "TST-RIV-01", "B1", "PO-1", null);

        ArgumentCaptor<FaiRecord> saved = ArgumentCaptor.forClass(FaiRecord.class);
        verify(faiRecordRepository).save(saved.capture());
        assertEquals("A", saved.getValue().getPartRevision());
    }

    @Test
    void createManual_revA_blockedByLegacyFaiWithoutRevision() {
        FaiCreateRequestDTO dto = new FaiCreateRequestDTO();
        dto.setPartId(7L);
        dto.setPartRevision("A");
        when(faiRecordRepository.existsByPartIdAndPartRevisionIgnoreCase(7L, "A")).thenReturn(false);
        when(faiRecordRepository.existsByPartIdWithoutRevision(7L)).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> faiService.createManual(dto));
        verify(faiRecordRepository, never()).save(any());
    }

    @Test
    void createManual_rejectsUnknownFaiType() {
        FaiCreateRequestDTO dto = new FaiCreateRequestDTO();
        dto.setPartId(7L);
        dto.setPartRevision("C");
        dto.setFaiType("HALF");

        assertThrows(IllegalArgumentException.class, () -> faiService.createManual(dto));
    }

    @Test
    void performFai_rejectsDifferentRevisionThanOpened() {
        FaiRecord record = FaiRecord.builder().id(3L).faiNumber("FAI-0003").partId(7L)
                .partRevision("B").status(FaiStatus.PENDING).build();
        when(faiRecordRepository.findById(3L)).thenReturn(Optional.of(record));
        FaiPerformRequestDTO dto = new FaiPerformRequestDTO();
        dto.setPartRevision("C");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> faiService.performFai(3L, dto));
        assertTrue(ex.getMessage().contains("opened for revision B"));
        assertEquals("B", record.getPartRevision());
    }
}
