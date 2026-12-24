package com.aerospace.procurement_service.controller;

import com.aerospace.procurement_service.dto.PurchaseOrderResponse;
import com.aerospace.procurement_service.dto.RfqDTOs.*;
import com.aerospace.procurement_service.dto.ScarDTOs.ScarRespondRequest;
import com.aerospace.procurement_service.dto.ScarDTOs.ScarResponse;
import com.aerospace.procurement_service.dto.SupplierPortalDTOs.*;
import com.aerospace.procurement_service.dto.VendorInvoiceRequest;
import com.aerospace.procurement_service.dto.VendorInvoiceResponse;
import com.aerospace.procurement_service.entity.SupplierPoDocument;
import com.aerospace.procurement_service.service.ScarService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import com.aerospace.procurement_service.service.PurchaseOrderService;
import com.aerospace.procurement_service.service.RfqService;
import com.aerospace.procurement_service.service.SupplierPortalService;
import com.aerospace.procurement_service.service.VendorInvoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class RfqController {

    private final RfqService rfqService;
    private final PurchaseOrderService purchaseOrderService;
    private final ScarService scarService;
    private final SupplierPortalService supplierPortalService;
    private final VendorInvoiceService vendorInvoiceService;

    // ── Internal (Procurement Officer / Manager) ────────────────────────────

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @PostMapping("/api/purchase-requisitions/{prId}/create-rfq")
    public ResponseEntity<RfqResponse> createRfq(@PathVariable Long prId,
                                                  @Valid @RequestBody CreateRfqRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(rfqService.createRfq(prId, request));
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @GetMapping("/api/rfqs")
    public ResponseEntity<List<RfqResponse>> getAll() {
        return ResponseEntity.ok(rfqService.getAll());
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @GetMapping("/api/rfqs/{id}")
    public ResponseEntity<RfqResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(rfqService.getById(id));
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @GetMapping("/api/rfqs/{id}/quotations")
    public ResponseEntity<List<QuotationResponse>> getQuotations(@PathVariable Long id) {
        return ResponseEntity.ok(rfqService.getQuotations(id));
    }

    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @PostMapping("/api/rfqs/{id}/invite-suppliers")
    public ResponseEntity<RfqResponse> inviteMoreSuppliers(@PathVariable Long id,
                                                            @Valid @RequestBody InviteMoreSuppliersRequest request) {
        return ResponseEntity.ok(rfqService.inviteMoreSuppliers(id, request));
    }

    // Award is the "top management approves the best quotation" business rule —
    // deliberately a step above PROCUREMENT_OFFICER.
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @PostMapping("/api/rfqs/{id}/select-quotation/{quotationId}")
    public ResponseEntity<Void> selectWinner(@PathVariable Long id, @PathVariable Long quotationId) {
        rfqService.selectWinner(id, quotationId);
        return ResponseEntity.ok().build();
    }

    // ── Supplier portal ──────────────────────────────────────────────────────
    // supplierId is a request attribute set by JwtAuthenticationFilter from the
    // token's own "supplierId" claim — never trust a client-supplied supplier ID here.

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/rfqs")
    public ResponseEntity<List<RfqResponse>> getMyOpenRfqs(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(rfqService.getOpenRfqsForSupplier(supplierId));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/rfqs/{id}")
    public ResponseEntity<RfqResponse> getMyRfq(@PathVariable Long id,
                                                 @RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(rfqService.getRfqForSupplier(id, supplierId));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @PostMapping("/api/supplier-portal/rfqs/{id}/quote")
    public ResponseEntity<QuotationResponse> submitQuote(@PathVariable Long id,
                                                          @RequestAttribute("supplierId") Long supplierId,
                                                          @Valid @RequestBody SubmitQuotationRequest request) {
        return ResponseEntity.ok(rfqService.submitQuotation(id, supplierId, request));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/quotations")
    public ResponseEntity<List<QuotationResponse>> getMyQuotations(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(rfqService.getMyQuotations(supplierId));
    }

    // What happens after a supplier wins — their own POs, most recent first
    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/purchase-orders")
    public ResponseEntity<List<PurchaseOrderResponse>> getMyPurchaseOrders(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(purchaseOrderService.getForSupplier(supplierId));
    }

    // SCARs raised against this supplier — and its answer (root cause + CAPA).
    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/scars")
    public ResponseEntity<List<ScarResponse>> getMyScars(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(scarService.getScarsForSupplier(supplierId));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @PostMapping("/api/supplier-portal/scars/{scarId}/respond")
    public ResponseEntity<ScarResponse> respondToScar(@PathVariable Long scarId,
                                                      @RequestAttribute("supplierId") Long supplierId,
                                                      @Valid @RequestBody ScarRespondRequest request,
                                                      Authentication authentication) {
        return ResponseEntity.ok(scarService.respondToScar(scarId, supplierId, request, authentication.getName()));
    }

    // ── Step 5C: Supplier PO Ack, ASNs, Quality Docs (CoC/8130-3/FAIR), & Portal Invoicing ──

    @PreAuthorize("hasRole('SUPPLIER')")
    @PostMapping("/api/supplier-portal/purchase-orders/{poId}/acknowledge")
    public ResponseEntity<PurchaseOrderResponse> acknowledgePo(
            @PathVariable Long poId,
            @RequestAttribute("supplierId") Long supplierId,
            @Valid @RequestBody(required = false) AcknowledgePoRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(supplierPortalService.acknowledgePo(poId, supplierId, request, authentication.getName()));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @PostMapping("/api/supplier-portal/purchase-orders/{poId}/asn")
    public ResponseEntity<AsnResponse> submitAsn(
            @PathVariable Long poId,
            @RequestAttribute("supplierId") Long supplierId,
            @Valid @RequestBody CreateAsnRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(supplierPortalService.submitAsn(poId, supplierId, request, authentication.getName()));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/asns")
    public ResponseEntity<List<AsnResponse>> getMyAsns(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(supplierPortalService.getAsnsForSupplier(supplierId));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @PostMapping(value = "/api/supplier-portal/purchase-orders/{poId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PoDocumentResponse> uploadPoDocument(
            @PathVariable Long poId,
            @RequestAttribute("supplierId") Long supplierId,
            @RequestParam(required = false) Long asnId,
            @RequestParam String docType,
            @RequestParam(required = false) String title,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(supplierPortalService.uploadPoDocument(
                        poId, supplierId, asnId, docType, title, file, authentication.getName()));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/documents")
    public ResponseEntity<List<PoDocumentResponse>> getMyDocuments(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(supplierPortalService.getDocumentsForSupplier(supplierId));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/documents/{docId}/download")
    public ResponseEntity<byte[]> downloadMyDocument(
            @PathVariable Long docId,
            @RequestAttribute("supplierId") Long supplierId) {
        SupplierPoDocument doc = supplierPortalService.getDocumentForDownload(docId, supplierId);
        MediaType mt = MediaType.APPLICATION_OCTET_STREAM;
        if (doc.getContentType() != null && !doc.getContentType().isBlank()) {
            try { mt = MediaType.parseMediaType(doc.getContentType()); } catch (Exception ignored) {}
        }
        return ResponseEntity.ok()
                .contentType(mt)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(doc.getFileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Document-SHA256", doc.getSha256Checksum())
                .body(doc.getFileData());
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @GetMapping("/api/supplier-portal/invoices")
    public ResponseEntity<List<VendorInvoiceResponse>> getMyInvoices(@RequestAttribute("supplierId") Long supplierId) {
        return ResponseEntity.ok(vendorInvoiceService.getForSupplier(supplierId));
    }

    @PreAuthorize("hasRole('SUPPLIER')")
    @PostMapping("/api/supplier-portal/invoices")
    public ResponseEntity<VendorInvoiceResponse> submitMyInvoice(
            @RequestAttribute("supplierId") Long supplierId,
            @Valid @RequestBody VendorInvoiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(vendorInvoiceService.createForSupplier(supplierId, request));
    }
}
