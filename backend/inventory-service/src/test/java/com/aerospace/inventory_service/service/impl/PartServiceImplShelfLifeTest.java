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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PartServiceImplShelfLifeTest {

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
    void addStock_withManufacturedAtAndShelfLifeDays_autoComputesExpiryDate() {
        LocalDateTime mfg = LocalDateTime.now().minusDays(10);

        PartResponseDTO dto = partService.addStock(
                1L, 20, null, "A1-01",
                mfg, null,
                null, "CH-01", "Huntsman", "BlueDart", null, "PO-100");

        LocalDateTime expectedExpiry = mfg.plusDays(90);
        assertEquals(mfg, dto.getManufacturedAt());
        assertEquals(expectedExpiry, dto.getExpiryDate());

        ArgumentCaptor<StockBalance> captor = ArgumentCaptor.forClass(StockBalance.class);
        verify(balanceRepository).save(captor.capture());
        assertEquals(mfg, captor.getValue().getManufacturedAt());
        assertEquals(expectedExpiry, captor.getValue().getExpiryDate());
    }

    @Test
    void addStock_expiryTrackingWithoutDates_throwsIllegalArgumentException() {
        adhesivePart.setShelfLifeDays(null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                partService.addStock(
                        1L, 10, null, "A1-01",
                        null, null,
                        null, null, null, null, null, null));

        assertTrue(ex.getMessage().contains("ITM-BR-003"));
        verify(balanceRepository, never()).save(any());
    }

    @Test
    void addStock_alreadyExpiredMaterial_throwsIllegalArgumentException() {
        LocalDateTime pastExpiry = LocalDateTime.now().minusDays(1);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                partService.addStock(
                        1L, 10, null, "A1-01",
                        LocalDateTime.now().minusDays(95), pastExpiry,
                        null, null, null, null, null, null));

        assertTrue(ex.getMessage().contains("Cannot receive already-expired material"));
        verify(balanceRepository, never()).save(any());
    }

    @Test
    void issueToProduction_explicitExpiredBatch_throwsIllegalStateException() {
        StockBalance expired = StockBalance.builder()
                .id(50L).partId(1L).batchNumber("BATCH-EXP")
                .status(StockStatus.APPROVED).quantity(10)
                .expiryDate(LocalDateTime.now().minusDays(2))
                .build();
        when(balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(1L, "BATCH-EXP", StockStatus.APPROVED))
                .thenReturn(List.of(expired));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                partService.issueToProduction(1L, 2, "BATCH-EXP", 10L, "WO-1", 1L));

        assertTrue(ex.getMessage().contains("Shelf-life expired"));
        verify(balanceRepository, never()).save(any());
    }

    @Test
    void issueToProduction_fifoSkipsExpiredAndUsesFreshBatch() {
        LocalDateTime mfgFresh = LocalDateTime.now().minusDays(5);
        LocalDateTime expFresh = LocalDateTime.now().plusDays(85);
        StockBalance expired = StockBalance.builder()
                .id(10L).partId(1L).batchNumber("BATCH-OLD-EXP")
                .status(StockStatus.APPROVED).quantity(15)
                .expiryDate(LocalDateTime.now().minusDays(1))
                .location("A1-01")
                .build();
        StockBalance fresh = StockBalance.builder()
                .id(11L).partId(1L).batchNumber("BATCH-FRESH")
                .status(StockStatus.APPROVED).quantity(10)
                .manufacturedAt(mfgFresh)
                .expiryDate(expFresh)
                .location("A1-02")
                .build();

        when(balanceRepository.findAllBalancesByPart(1L)).thenReturn(List.of(expired, fresh));
        when(balanceRepository.lockById(11L)).thenReturn(Optional.of(fresh));

        PartResponseDTO res = partService.issueToProduction(1L, 4, null, 20L, "WO-2", 2L);

        assertEquals("BATCH-FRESH:4", res.getBatchNumber());
        assertEquals(6, fresh.getQuantity());
        assertEquals(15, expired.getQuantity());

        ArgumentCaptor<MaterialIssueRecord> issueCaptor = ArgumentCaptor.forClass(MaterialIssueRecord.class);
        verify(materialIssueRecordRepository).save(issueCaptor.capture());
        assertEquals(mfgFresh, issueCaptor.getValue().getLines().get(0).getManufacturedAt());
        assertEquals(expFresh, issueCaptor.getValue().getLines().get(0).getExpiryDate());
    }

    @Test
    void issueToProductionWithAllocation_expiredBatch_throwsIllegalStateException() {
        StockBalance expired = StockBalance.builder()
                .id(60L).partId(1L).batchNumber("BATCH-EXP-ALLOC")
                .status(StockStatus.APPROVED).quantity(8)
                .expiryDate(LocalDateTime.now().minusHours(2))
                .build();
        when(balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(1L, "BATCH-EXP-ALLOC", StockStatus.APPROVED))
                .thenReturn(List.of(expired));

        BatchAllocationRequest alloc = new BatchAllocationRequest();
        alloc.setBatchNumber("BATCH-EXP-ALLOC");
        alloc.setQuantity(3);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                partService.issueToProductionWithAllocation(1L, List.of(alloc), 30L, "WO-3", 3L, "Line1", "op1"));

        assertTrue(ex.getMessage().contains("Shelf-life expired"));
    }

    @Test
    void reserveStock_expiredBatch_throwsIllegalStateException() {
        StockBalance expired = StockBalance.builder()
                .id(70L).partId(1L).batchNumber("BATCH-EXP-RES")
                .status(StockStatus.APPROVED).quantity(12)
                .expiryDate(LocalDateTime.now().minusDays(3))
                .build();
        when(balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(1L, "BATCH-EXP-RES", StockStatus.APPROVED))
                .thenReturn(List.of(expired));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                partService.reserveStock(1L, "BATCH-EXP-RES", 5));

        assertTrue(ex.getMessage().contains("Shelf-life expired"));
        verify(balanceRepository, never()).save(any());
    }
}
