package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.common.rules.RuleEngine;
import com.aerospace.inventory_service.dto.BatchAllocationRequest;
import com.aerospace.inventory_service.dto.PartResponseDTO;
import com.aerospace.inventory_service.entity.MaterialIssueRecord;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.entity.StockBalance;
import com.aerospace.inventory_service.entity.StockStatus;
import com.aerospace.inventory_service.event.producer.InventoryProducer;
import com.aerospace.inventory_service.mapper.PartMapper;
import com.aerospace.inventory_service.repository.*;
import com.aerospace.inventory_service.service.LocationService;
import com.aerospace.inventory_service.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.aerospace.inventory_service.event.QAStatusChangedEvent;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Regression: a non-QC part received against a PO must still report its accepted quantity to
 * procurement (QA_STATUS_CHANGED, approvedQty = received qty); otherwise POLineItem.acceptedQuantity
 * stays 0 and 3-way matching puts every vendor invoice for it on VARIANCE_HOLD.
 */
class NonQcGrnAcceptanceTest {

    private final PartRepository partRepository = mock(PartRepository.class);
    private final StockBalanceRepository balanceRepository = mock(StockBalanceRepository.class);
    private final TransactionService transactionService = mock(TransactionService.class);
    private final PartMapper mapper = mock(PartMapper.class);
    private final UomConversionRepository uomRepository = mock(UomConversionRepository.class);
    private final InventoryProducer inventoryProducer = mock(InventoryProducer.class);
    private final DocumentSequenceService documentSequenceService = mock(DocumentSequenceService.class);
    private final NcrRepository ncrRepository = mock(NcrRepository.class);
    private final LocationService locationService = mock(LocationService.class);
    private final MaterialIssueRecordRepository materialIssueRecordRepository = mock(MaterialIssueRecordRepository.class);
    private final RuleEngine ruleEngine = mock(RuleEngine.class);
    private final StockSerialRepository serialRepository = mock(StockSerialRepository.class);
    private final LlpUsageLogRepository llpUsageLogRepository = mock(LlpUsageLogRepository.class);
    private final com.aerospace.inventory_service.service.OutTimeService outTimeService =
            mock(com.aerospace.inventory_service.service.OutTimeService.class);

    private PartServiceImpl partService;
    private Part adhesivePart;

    @BeforeEach
    void setUp() {
        partService = new PartServiceImpl(
                partRepository, balanceRepository, transactionService, mapper, uomRepository,
                inventoryProducer, documentSequenceService, ncrRepository, locationService,
                materialIssueRecordRepository, ruleEngine, serialRepository, llpUsageLogRepository, outTimeService);

        adhesivePart = Part.builder()
                .id(1L)
                .name("EA-9394 Aerospace Epoxy")
                .skuCode("ADH-9394")
                .expiryTracking(true)
                .shelfLifeDays(90)
                .qcRequired(false)
                .reorderLevel(5)
                .minStock(5)
                .build();

        when(partRepository.findById(1L)).thenReturn(Optional.of(adhesivePart));
        when(mapper.toDTO(any(Part.class))).thenAnswer(inv -> new PartResponseDTO());
        when(documentSequenceService.generate("GRN")).thenReturn("GRN-0001");
        when(documentSequenceService.generate("BATCH")).thenReturn("BATCH-0001");
        when(documentSequenceService.generate("ISS")).thenReturn("ISS-0001");
        when(balanceRepository.save(any(StockBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(materialIssueRecordRepository.save(any(MaterialIssueRecord.class))).thenAnswer(inv -> {
            MaterialIssueRecord rec = inv.getArgument(0);
            rec.setId(100L);
            return rec;
        });
    }

    @Test
    void nonQcPartReceivedAgainstPo_publishesAcceptedQuantityForThreeWayMatch() {
        partService.addStock(1L, 20, null, "A1-01", LocalDateTime.now().minusDays(1), null,
                null, "CH-01", "Huntsman", "BlueDart", null, "PO-100");

        ArgumentCaptor<QAStatusChangedEvent> captor = ArgumentCaptor.forClass(QAStatusChangedEvent.class);
        verify(inventoryProducer).sendQAStatusChangedEvent(captor.capture());
        QAStatusChangedEvent ev = captor.getValue();
        assertEquals("PO-100", ev.getPoNumber());
        assertEquals("ADH-9394", ev.getSkuCode());
        assertEquals("BATCH-0001", ev.getBatchNumber());
        assertEquals("APPROVED", ev.getNewStatus());
        assertEquals(20, ev.getApprovedQty());
        assertEquals(0, ev.getRejectedQty());
    }

    @Test
    void nonQcPartWithoutPo_doesNotPublishAcceptance() {
        partService.addStock(1L, 20, null, "A1-01", LocalDateTime.now().minusDays(1), null,
                null, "CH-01", "Huntsman", "BlueDart", null, null);
        verify(inventoryProducer, never()).sendQAStatusChangedEvent(any());
    }

    @Test
    void qcRequiredPart_waitsForQaDecision_noAutoAcceptance() {
        adhesivePart.setQcRequired(true);
        partService.addStock(1L, 20, null, "A1-01", LocalDateTime.now().minusDays(1), null,
                null, "CH-01", "Huntsman", "BlueDart", null, "PO-100");
        verify(inventoryProducer, never()).sendQAStatusChangedEvent(any());
    }
}
