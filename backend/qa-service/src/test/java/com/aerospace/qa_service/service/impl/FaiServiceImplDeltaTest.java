package com.aerospace.qa_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.qa_service.dto.FaiCreateRequestDTO;
import com.aerospace.qa_service.dto.FaiResponseDTO;
import com.aerospace.qa_service.entity.FaiReason;
import com.aerospace.qa_service.entity.FaiRecord;
import com.aerospace.qa_service.event.producer.QAProducer;
import com.aerospace.qa_service.repository.FaiRecordRepository;
import com.aerospace.qa_service.service.CalibrationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaiServiceImplDeltaTest {

    @Mock
    private FaiRecordRepository faiRecordRepository;
    @Mock
    private DocumentSequenceService documentSequenceService;
    @Mock
    private QAProducer qaProducer;
    @Mock
    private CalibrationService calibrationService;

    @InjectMocks
    private FaiServiceImpl faiService;

    @Test
    void createManual_allowsNewRevisionAsDeltaFai() {
        FaiCreateRequestDTO dto = new FaiCreateRequestDTO();
        dto.setPartId(101L);
        dto.setPartName("Wing Bracket");
        dto.setSkuCode("FG-BRKT-100");
        dto.setPartRevision("b");
        dto.setDrawingNumber("DWG-100-B");

        when(faiRecordRepository.existsByPartIdAndPartRevisionIgnoreCase(101L, "B")).thenReturn(false);
        when(faiRecordRepository.existsByPartId(101L)).thenReturn(true);
        when(documentSequenceService.generate("FAI")).thenReturn("FAI-2026-0002");
        when(faiRecordRepository.save(any(FaiRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        FaiResponseDTO res = faiService.createManual(dto);
        assertEquals("B", res.getPartRevision());
        assertEquals("DWG-100-B", res.getDrawingNumber());
        assertEquals("PARTIAL", res.getFaiType());
        assertEquals(FaiReason.DESIGN_CHANGE.name(), res.getFaiReason());
    }

    @Test
    void createManual_rejectsDuplicateSameRevision() {
        FaiCreateRequestDTO dto = new FaiCreateRequestDTO();
        dto.setPartId(101L);
        dto.setPartRevision("A");

        when(faiRecordRepository.existsByPartIdAndPartRevisionIgnoreCase(101L, "A")).thenReturn(true);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> faiService.createManual(dto));
        assertTrue(ex.getMessage().contains("revision A"));
    }
}
