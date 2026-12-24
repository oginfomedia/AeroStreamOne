package com.aerospace.procurement_service.service.impl;

import com.aerospace.common.approval.ApprovalEngine;
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.procurement_service.client.InventoryClient;
import com.aerospace.procurement_service.dto.POLineItemDTO;
import com.aerospace.procurement_service.dto.PurchaseOrderRequest;
import com.aerospace.procurement_service.dto.PurchaseOrderResponse;
import com.aerospace.procurement_service.entity.POStatus;
import com.aerospace.procurement_service.entity.PurchaseOrder;
import com.aerospace.procurement_service.entity.Supplier;
import com.aerospace.procurement_service.entity.SupplierConfirmationStatus;
import com.aerospace.procurement_service.event.producer.ProcurementEventPublisher;
import com.aerospace.procurement_service.mapper.PurchaseOrderMapper;
import com.aerospace.procurement_service.repository.OrganizationProfileRepository;
import com.aerospace.procurement_service.repository.PurchaseOrderRepository;
import com.aerospace.procurement_service.repository.PurchaseRequisitionRepository;
import com.aerospace.procurement_service.service.ExportLicenceService;
import com.aerospace.procurement_service.service.ScarService;
import com.aerospace.procurement_service.service.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceImplAslTest {

    @Mock
    private PurchaseOrderRepository poRepository;
    @Mock
    private SupplierService supplierService;
    @Mock
    private PurchaseOrderMapper poMapper;
    @Mock
    private ApprovalEngine approvalEngine;
    @Mock
    private DocumentSequenceService documentSequenceService;
    @Mock
    private ProcurementEventPublisher eventPublisher;
    @Mock
    private PurchaseRequisitionRepository purchaseRequisitionRepository;
    @Mock
    private ScarService scarService;
    @Mock
    private InventoryClient inventoryClient;
    @Mock
    private ExportLicenceService exportLicenceService;
    @Mock
    private OrganizationProfileRepository orgProfileRepository;

    @InjectMocks
    private PurchaseOrderServiceImpl purchaseOrderService;

    private PurchaseOrderRequest validRequest;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(purchaseOrderService, "requirePrOrigin", false);

        POLineItemDTO itemDto = new POLineItemDTO();
        itemDto.setSkuCode("TI-6AL-4V");
        itemDto.setQuantity(5);
        itemDto.setUnitPrice(new BigDecimal("100.00"));
        itemDto.setUom("KG");

        validRequest = new PurchaseOrderRequest();
        validRequest.setSupplierId(1L);
        validRequest.setItems(List.of(itemDto));
    }

    private Supplier compliantSupplier() {
        return Supplier.builder()
                .id(1L)
                .name("AeroMetals Corp")
                .vendorCode("AERO-001")
                .cageCode("1A2B3")
                .certificationStatus("CERTIFIED")
                .certificationExpiryDate(LocalDate.now().plusMonths(6))
                .iso9001Status("CERTIFIED")
                .iso9001ExpiryDate(LocalDate.now().plusMonths(6))
                .confirmationStatus(SupplierConfirmationStatus.CONFIRMED)
                .active(true)
                .build();
    }

    private void stubSuccessfulCreate(Supplier supplier) {
        PurchaseOrder mapped = new PurchaseOrder();
        PurchaseOrder saved = new PurchaseOrder();
        saved.setPoNumber("PO/2026/00011");
        PurchaseOrderResponse expected = PurchaseOrderResponse.builder()
                .poNumber("PO/2026/00011")
                .build();

        when(supplierService.getSupplierById(1L)).thenReturn(supplier);
        when(inventoryClient.getPartBySku("TI-6AL-4V")).thenReturn(java.util.Map.of("id", 99L, "exportControlled", false));
        when(poMapper.toEntity(validRequest)).thenReturn(mapped);
        when(documentSequenceService.generate("PO")).thenReturn("PO/2026/00011");
        when(poRepository.findAll()).thenReturn(List.of());
        when(poRepository.save(mapped)).thenReturn(saved);
        when(poMapper.toDTO(saved)).thenReturn(expected);
    }

    @Test
    void createPurchaseOrder_blocksExpiredAs9100Supplier() {
        Supplier expired = compliantSupplier();
        expired.setCertificationExpiryDate(LocalDate.now().minusDays(1));
        when(supplierService.getSupplierById(1L)).thenReturn(expired);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> purchaseOrderService.createPurchaseOrder(validRequest));
        assertTrue(ex.getMessage().contains("AS9100 certification expired"));
    }

    @Test
    void createPurchaseOrder_allowsSupplierWithNoAs9100ExpiryRecorded() {
        // Legacy suppliers created before expiry dates were captured must not be locked out.
        Supplier noExpiry = compliantSupplier();
        noExpiry.setCertificationExpiryDate(null);
        stubSuccessfulCreate(noExpiry);

        PurchaseOrderResponse result = purchaseOrderService.createPurchaseOrder(validRequest);
        assertEquals("PO/2026/00011", result.getPoNumber());
    }

    @Test
    void createPurchaseOrder_blocksExpiredIso9001Supplier() {
        Supplier expiredIso = compliantSupplier();
        expiredIso.setIso9001Status("EXPIRED");
        when(supplierService.getSupplierById(1L)).thenReturn(expiredIso);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> purchaseOrderService.createPurchaseOrder(validRequest));
        assertTrue(ex.getMessage().contains("ISO 9001 certification is expired"));
    }

    @Test
    void createPurchaseOrder_blocksIso9001PastExpiryDate() {
        Supplier expiredIsoDate = compliantSupplier();
        expiredIsoDate.setIso9001ExpiryDate(LocalDate.now().minusDays(1));
        when(supplierService.getSupplierById(1L)).thenReturn(expiredIsoDate);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> purchaseOrderService.createPurchaseOrder(validRequest));
        assertTrue(ex.getMessage().contains("ISO 9001 certification is expired"));
    }

    @Test
    void submitForApproval_blocksIfCertificationExpiredAfterDraftCreated() {
        Supplier expired = compliantSupplier();
        expired.setCertificationExpiryDate(LocalDate.now().minusDays(2));

        PurchaseOrder draftPo = new PurchaseOrder();
        draftPo.setId(10L);
        draftPo.setPoNumber("PO/2026/00010");
        draftPo.setStatus(POStatus.DRAFT);
        draftPo.setSupplier(expired);
        when(poRepository.lockById(10L)).thenReturn(Optional.of(draftPo));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> purchaseOrderService.submitForApproval(10L));
        assertTrue(ex.getMessage().contains("AS9100 certification expired"));
    }

    @Test
    void createPurchaseOrder_allowsCompliantAslSupplier() {
        stubSuccessfulCreate(compliantSupplier());

        PurchaseOrderResponse result = purchaseOrderService.createPurchaseOrder(validRequest);
        assertEquals("PO/2026/00011", result.getPoNumber());
    }
}
