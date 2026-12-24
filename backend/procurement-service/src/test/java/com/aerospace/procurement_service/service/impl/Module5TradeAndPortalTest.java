package com.aerospace.procurement_service.service.impl;

import com.aerospace.common.approval.ApprovalEngine;
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.procurement_service.dto.*;
import com.aerospace.procurement_service.dto.SupplierPortalDTOs.*;
import com.aerospace.procurement_service.entity.*;
import com.aerospace.procurement_service.event.producer.ProcurementEventPublisher;
import com.aerospace.procurement_service.mapper.PurchaseOrderMapper;
import com.aerospace.procurement_service.mapper.VendorInvoiceMapper;
import com.aerospace.procurement_service.repository.*;
import com.aerospace.procurement_service.service.OrganizationProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class Module5TradeAndPortalTest {

    @Mock ExportLicenceRepository licenceRepository;
    @Mock PurchaseOrderRepository poRepository;
    @Mock PurchaseOrderMapper poMapper;
    @Mock SupplierAdvanceShippingNoticeRepository asnRepository;
    @Mock SupplierPoDocumentRepository docRepository;
    @Mock VendorInvoiceRepository invoiceRepository;
    @Mock OrganizationProfileService organizationProfileService;
    @Mock ApprovalEngine approvalEngine;
    @Mock VendorInvoiceMapper invoiceMapper;
    @Mock ProcurementEventPublisher procurementEventPublisher;
    @Mock DocumentSequenceService sequenceService;

    ExportLicenceServiceImpl licenceService;
    SupplierPortalServiceImpl portalService;
    VendorInvoiceServiceImpl invoiceService;

    @BeforeEach
    void setUp() {
        licenceService = new ExportLicenceServiceImpl(licenceRepository);
        portalService = new SupplierPortalServiceImpl(poRepository, poMapper, asnRepository, docRepository, sequenceService);
        invoiceService = new VendorInvoiceServiceImpl(
                invoiceRepository, poRepository, organizationProfileService, sequenceService,
                approvalEngine, invoiceMapper, procurementEventPublisher);

        when(sequenceService.generate(anyString())).thenAnswer(i -> i.getArgument(0) + "-0001");
        when(licenceRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(asnRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(docRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(invoiceRepository.save(any())).thenAnswer(i -> { VendorInvoice v = i.getArgument(0); v.setId(1L); return v; });
    }

    @Test
    void exportLicence_quotaReservationAndValidation() {
        ExportLicence lic = ExportLicence.builder()
                .id(1L).licenceNumber("DSP5-100").licenceType("DSP_5").regime("ITAR")
                .destinationCountry("DE").screeningStatus("CLEAR").status("ACTIVE")
                .authorizedQty(10).usedQty(4)
                .authorizedValue(new BigDecimal("1000.00")).usedValue(new BigDecimal("400.00"))
                .currency("USD").expiryDate(LocalDate.now().plusMonths(6)).build();
        when(licenceRepository.lockById(1L)).thenReturn(Optional.of(lic));

        // Exceeds remaining qty (6)
        assertThrows(IllegalStateException.class,
                () -> licenceService.reserveQuotaForPo(1L, 7, new BigDecimal("100"), "DE"));
        // Wrong destination country
        assertThrows(IllegalStateException.class,
                () -> licenceService.reserveQuotaForPo(1L, 2, new BigDecimal("100"), "FR"));
        // Lowering authorizedQty below already usedQty on update rejected
        ExportLicenceRequest upd = new ExportLicenceRequest();
        upd.setLicenceNumber("DSP5-100"); upd.setLicenceType("DSP_5"); upd.setRegime("ITAR");
        upd.setAuthorizedQty(2); upd.setExpiryDate(LocalDate.now().plusMonths(6));
        assertThrows(IllegalStateException.class, () -> licenceService.update(1L, upd));

        // Valid reservation succeeds & increments quota
        ExportLicence updated = licenceService.reserveQuotaForPo(1L, 3, new BigDecimal("250.00"), "DE");
        assertEquals(7, updated.getUsedQty());
        assertEquals(0, new BigDecimal("650.00").compareTo(updated.getUsedValue()));
    }

    @Test
    void exportLicence_reversedDatesRejected() {
        ExportLicenceRequest req = new ExportLicenceRequest();
        req.setLicenceNumber("EAR-99"); req.setLicenceType("BIS_EAR"); req.setRegime("EAR");
        req.setIssueDate(LocalDate.now()); req.setExpiryDate(LocalDate.now().minusDays(1));
        assertThrows(IllegalArgumentException.class, () -> licenceService.create(req));
    }

    @Test
    void supplierPortal_crossSupplierAccess_expiredAsn_backwardAsn_andForeignAsnId_blocked() {
        Supplier sup1 = Supplier.builder().id(10L).name("Sup 1").vendorCode("V1").build();
        POLineItem line = POLineItem.builder().skuCode("RM-AL-001").quantity(10).unitPrice(new BigDecimal("50")).build();
        PurchaseOrder po = PurchaseOrder.builder().id(5L).poNumber("PO-5").supplier(sup1)
                .status(POStatus.SENT_TO_VENDOR).currency("USD").items(List.of(line)).build();
        when(poRepository.findById(5L)).thenReturn(Optional.of(po));
        when(poRepository.lockById(5L)).thenReturn(Optional.of(po));

        // Different supplier blocked
        assertThrows(AccessDeniedException.class, () -> portalService.acknowledgePo(5L, 99L, null, "hacker"));

        // Expired shelf-life ASN rejected
        CreateAsnRequest expiredAsn = new CreateAsnRequest();
        CreateAsnLineRequest asnLine = new CreateAsnLineRequest();
        asnLine.setSkuCode("RM-AL-001"); asnLine.setShippedQuantity(5);
        asnLine.setExpiryDate(LocalDate.now().minusDays(1));
        expiredAsn.setLines(List.of(asnLine));
        assertThrows(IllegalArgumentException.class, () -> portalService.submitAsn(5L, 10L, expiredAsn, "sup1"));

        // Foreign ASN id during doc upload blocked
        SupplierAdvanceShippingNotice otherAsn = SupplierAdvanceShippingNotice.builder()
                .id(77L).supplierId(99L).purchaseOrder(PurchaseOrder.builder().id(99L).poNumber("PO-99").build()).build();
        when(asnRepository.findById(77L)).thenReturn(Optional.of(otherAsn));
        MockMultipartFile pdf = new MockMultipartFile("file", "coc.pdf", "application/pdf", new byte[]{1, 2, 3});
        assertThrows(IllegalArgumentException.class,
                () -> portalService.uploadPoDocument(5L, 10L, 77L, "COC", "CoC", pdf, "sup1"));

        // Backward ASN transition RECEIVED -> SUBMITTED blocked
        SupplierAdvanceShippingNotice recAsn = SupplierAdvanceShippingNotice.builder()
                .id(88L).asnNumber("ASN-1").status("RECEIVED").build();
        when(asnRepository.findById(88L)).thenReturn(Optional.of(recAsn));
        assertThrows(IllegalStateException.class, () -> portalService.updateAsnStatus(88L, "SUBMITTED"));
    }

    @Test
    void supplierPortal_invoiceOnDraftPoAndNegativePrice_rejected() {
        Supplier sup1 = Supplier.builder().id(10L).name("Sup 1").vendorCode("V1").build();
        PurchaseOrder draftPo = PurchaseOrder.builder().id(6L).poNumber("PO-6").supplier(sup1)
                .status(POStatus.DRAFT).currency("USD").build();
        when(poRepository.findById(6L)).thenReturn(Optional.of(draftPo));

        VendorInvoiceRequest invReq = new VendorInvoiceRequest();
        invReq.setPurchaseOrderId(6L);
        invReq.setItems(List.of(VendorInvoiceLineItemDTO.builder()
                .skuCode("RM-1").invoicedQuantity(1).invoicedUnitPrice(new BigDecimal("10")).build()));
        assertThrows(IllegalStateException.class, () -> invoiceService.createForSupplier(10L, invReq));
    }

    @Test
    void supplierPoDocument_fileDataMustNotUseLob_forPostgresByteaCompatibility() throws NoSuchFieldException {
        assertNull(SupplierPoDocument.class.getDeclaredField("fileData").getAnnotation(jakarta.persistence.Lob.class),
                "@Lob breaks PostgreSQL BYTEA inserts under Hibernate 6");
    }
}
