package com.aerospace.procurement_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.procurement_service.dto.PurchaseOrderResponse;
import com.aerospace.procurement_service.dto.SupplierPortalDTOs.*;
import com.aerospace.procurement_service.entity.*;
import com.aerospace.procurement_service.exception.ResourceNotFoundException;
import com.aerospace.procurement_service.mapper.PurchaseOrderMapper;
import com.aerospace.procurement_service.repository.PurchaseOrderRepository;
import com.aerospace.procurement_service.repository.SupplierAdvanceShippingNoticeRepository;
import com.aerospace.procurement_service.repository.SupplierPoDocumentRepository;
import com.aerospace.procurement_service.service.SupplierPortalService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SupplierPortalServiceImpl implements SupplierPortalService {

    private static final Set<String> ALLOWED_DOC_TYPES = Set.of(
            "COC", "FORM_8130_3", "TEST_REPORT", "MTR", "FAIR", "OTHER"
    );
    private static final Set<String> ALLOWED_ASN_STATUSES = Set.of("SUBMITTED", "AT_GATE", "RECEIVED");
    private static final Set<POStatus> PORTAL_VISIBLE_STATUSES = Set.of(
            POStatus.SENT_TO_VENDOR, POStatus.PARTIALLY_RECEIVED, POStatus.RECEIVED, POStatus.CLOSED
    );

    private final PurchaseOrderRepository poRepository;
    private final PurchaseOrderMapper poMapper;
    private final SupplierAdvanceShippingNoticeRepository asnRepository;
    private final SupplierPoDocumentRepository docRepository;
    private final DocumentSequenceService sequenceService;

    @Override
    @Transactional
    public PurchaseOrderResponse acknowledgePo(Long poId, Long supplierId, AcknowledgePoRequest request, String actor) {
        PurchaseOrder po = poRepository.lockById(poId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase Order not found: " + poId));
        assertOwnedBySupplier(po, supplierId);
        if (po.getStatus() != POStatus.SENT_TO_VENDOR
                && po.getStatus() != POStatus.PARTIALLY_RECEIVED
                && po.getStatus() != POStatus.RECEIVED) {
            throw new IllegalStateException("PO " + po.getPoNumber() + " cannot be acknowledged in status " + po.getStatus());
        }
        po.setAcknowledgedAt(LocalDateTime.now());
        po.setAcknowledgedBy(actor);
        if (request != null) {
            po.setPromisedDeliveryDate(request.getPromisedDeliveryDate());
            po.setAcknowledgementNotes(blankToNull(request.getNotes()));
        }
        return poMapper.toDTO(poRepository.save(po));
    }

    @Override
    @Transactional
    public AsnResponse submitAsn(Long poId, Long supplierId, CreateAsnRequest request, String actor) {
        PurchaseOrder po = poRepository.findById(poId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase Order not found: " + poId));
        assertOwnedBySupplier(po, supplierId);
        if (po.getStatus() != POStatus.SENT_TO_VENDOR && po.getStatus() != POStatus.PARTIALLY_RECEIVED) {
            throw new IllegalStateException("ASNs can only be submitted for SENT_TO_VENDOR or PARTIALLY_RECEIVED POs (current: "
                    + po.getStatus() + ").");
        }
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new IllegalArgumentException("ASN must have at least one line item.");
        }
        LocalDate effectiveShipDate = request.getShipDate() != null ? request.getShipDate() : LocalDate.now();
        if (request.getExpectedArrivalDate() != null && request.getExpectedArrivalDate().isBefore(effectiveShipDate)) {
            throw new IllegalArgumentException("Expected arrival date cannot be before ship date.");
        }

        Set<String> poSkus = po.getItems().stream()
                .map(i -> i.getSkuCode().trim().toUpperCase())
                .collect(Collectors.toSet());

        SupplierAdvanceShippingNotice asn = SupplierAdvanceShippingNotice.builder()
                .asnNumber(sequenceService.generate("ASN"))
                .purchaseOrder(po)
                .supplierId(supplierId)
                .shipDate(request.getShipDate() != null ? request.getShipDate() : LocalDate.now())
                .expectedArrivalDate(request.getExpectedArrivalDate())
                .carrier(blankToNull(request.getCarrier()))
                .trackingNumber(blankToNull(request.getTrackingNumber()))
                .packingSlipNumber(blankToNull(request.getPackingSlipNumber()))
                .status("SUBMITTED")
                .notes(blankToNull(request.getNotes()))
                .submittedBy(actor)
                .build();

        List<SupplierAsnLine> lines = request.getLines().stream().map(lineReq -> {
            String sku = lineReq.getSkuCode().trim();
            if (!poSkus.contains(sku.toUpperCase())) {
                throw new IllegalArgumentException("SKU '" + sku + "' is not on Purchase Order " + po.getPoNumber());
            }
            if (lineReq.getExpiryDate() != null && !lineReq.getExpiryDate().isAfter(LocalDate.now())) {
                throw new IllegalArgumentException("Cannot ship already-expired material for SKU " + sku
                        + " (expiry: " + lineReq.getExpiryDate() + ").");
            }
            return SupplierAsnLine.builder()
                    .asn(asn)
                    .skuCode(sku)
                    .shippedQuantity(lineReq.getShippedQuantity())
                    .batchNumber(blankToNull(lineReq.getBatchNumber()))
                    .serialNumbers(blankToNull(lineReq.getSerialNumbers()))
                    .heatLotNumber(blankToNull(lineReq.getHeatLotNumber()))
                    .expiryDate(lineReq.getExpiryDate())
                    .build();
        }).toList();
        asn.setLines(lines);

        return toAsnDTO(asnRepository.save(asn));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AsnResponse> getAsnsForSupplier(Long supplierId) {
        return asnRepository.findBySupplierIdOrderByCreatedAtDesc(supplierId).stream()
                .map(this::toAsnDTO)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AsnResponse> getAsnsForPo(Long poId) {
        return asnRepository.findByPurchaseOrder_IdOrderByCreatedAtDesc(poId).stream()
                .map(this::toAsnDTO)
                .toList();
    }

    @Override
    @Transactional
    public AsnResponse updateAsnStatus(Long asnId, String status) {
        SupplierAdvanceShippingNotice asn = asnRepository.findById(asnId)
                .orElseThrow(() -> new ResourceNotFoundException("ASN not found: " + asnId));
        String s = status == null ? "" : status.trim().toUpperCase();
        if (!ALLOWED_ASN_STATUSES.contains(s)) {
            throw new IllegalArgumentException("Invalid ASN status: " + status);
        }
        String current = asn.getStatus() != null ? asn.getStatus().toUpperCase() : "SUBMITTED";
        boolean allowedTransition = ("SUBMITTED".equals(current) && ("AT_GATE".equals(s) || "RECEIVED".equals(s)))
                || ("AT_GATE".equals(current) && "RECEIVED".equals(s));
        if (!allowedTransition) {
            throw new IllegalStateException("Cannot transition ASN " + asn.getAsnNumber() + " from " + current + " to " + s + ".");
        }
        asn.setStatus(s);
        return toAsnDTO(asnRepository.save(asn));
    }

    @Override
    @Transactional
    public PoDocumentResponse uploadPoDocument(Long poId, Long supplierId, Long asnId, String docType,
                                               String title, MultipartFile file, String actor) {
        PurchaseOrder po = poRepository.findById(poId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase Order not found: " + poId));
        assertOwnedBySupplier(po, supplierId);
        if (!PORTAL_VISIBLE_STATUSES.contains(po.getStatus())) {
            throw new IllegalStateException("Documents cannot be uploaded in PO status " + po.getStatus());
        }
        if (asnId != null) {
            SupplierAdvanceShippingNotice asn = asnRepository.findById(asnId)
                    .orElseThrow(() -> new IllegalArgumentException("ASN not found: " + asnId));
            if (asn.getPurchaseOrder() == null || !asn.getPurchaseOrder().getId().equals(poId)
                    || !supplierId.equals(asn.getSupplierId())) {
                throw new IllegalArgumentException("ASN #" + asnId + " does not belong to PO " + po.getPoNumber() + ".");
            }
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded document file cannot be empty.");
        }
        String type = docType == null ? "" : docType.trim().toUpperCase();
        if (!ALLOWED_DOC_TYPES.contains(type)) {
            throw new IllegalArgumentException("Invalid document type '" + docType
                    + "'. Allowed: COC, FORM_8130_3, TEST_REPORT, MTR, FAIR, OTHER.");
        }

        byte[] bytes;
        String checksum;
        try {
            bytes = file.getBytes();
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            checksum = HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read/hash uploaded document: " + e.getMessage(), e);
        }

        String fileName = sanitizeFileName(file.getOriginalFilename());
        SupplierPoDocument saved = docRepository.save(SupplierPoDocument.builder()
                .docNumber(sequenceService.generate("SDOC"))
                .purchaseOrder(po)
                .asnId(asnId)
                .supplierId(supplierId)
                .docType(type)
                .title(title != null && !title.isBlank() ? title.trim() : fileName)
                .fileName(fileName)
                .contentType(file.getContentType())
                .fileSizeBytes((long) bytes.length)
                .sha256Checksum(checksum)
                .fileData(bytes)
                .uploadedBy(actor)
                .build());

        return PoDocumentResponse.builder()
                .id(saved.getId())
                .docNumber(saved.getDocNumber())
                .purchaseOrderId(po.getId())
                .poNumber(po.getPoNumber())
                .asnId(saved.getAsnId())
                .supplierId(saved.getSupplierId())
                .docType(saved.getDocType())
                .title(saved.getTitle())
                .fileName(saved.getFileName())
                .contentType(saved.getContentType())
                .fileSizeBytes(saved.getFileSizeBytes())
                .sha256Checksum(saved.getSha256Checksum())
                .uploadedBy(saved.getUploadedBy())
                .createdAt(saved.getCreatedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PoDocumentResponse> getDocumentsForPo(Long poId, Long supplierIdOrNull) {
        PurchaseOrder po = poRepository.findById(poId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase Order not found: " + poId));
        if (supplierIdOrNull != null) {
            assertOwnedBySupplier(po, supplierIdOrNull);
        }
        return docRepository.findSummariesByPoId(poId).stream().map(this::toDocDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PoDocumentResponse> getDocumentsForSupplier(Long supplierId) {
        return docRepository.findSummariesBySupplierId(supplierId).stream().map(this::toDocDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierPoDocument getDocumentForDownload(Long docId, Long supplierIdOrNull) {
        SupplierPoDocument doc = docRepository.findById(docId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + docId));
        if (supplierIdOrNull != null && !supplierIdOrNull.equals(doc.getSupplierId())) {
            throw new AccessDeniedException("This document belongs to a different supplier.");
        }
        return doc;
    }

    private static void assertOwnedBySupplier(PurchaseOrder po, Long supplierId) {
        if (po.getSupplier() == null || !po.getSupplier().getId().equals(supplierId)) {
            throw new AccessDeniedException("Purchase Order " + po.getPoNumber() + " belongs to a different supplier.");
        }
    }

    private AsnResponse toAsnDTO(SupplierAdvanceShippingNotice a) {
        return AsnResponse.builder()
                .id(a.getId())
                .asnNumber(a.getAsnNumber())
                .purchaseOrderId(a.getPurchaseOrder() != null ? a.getPurchaseOrder().getId() : null)
                .poNumber(a.getPurchaseOrder() != null ? a.getPurchaseOrder().getPoNumber() : null)
                .supplierId(a.getSupplierId())
                .shipDate(a.getShipDate())
                .expectedArrivalDate(a.getExpectedArrivalDate())
                .carrier(a.getCarrier())
                .trackingNumber(a.getTrackingNumber())
                .packingSlipNumber(a.getPackingSlipNumber())
                .status(a.getStatus())
                .notes(a.getNotes())
                .submittedBy(a.getSubmittedBy())
                .createdAt(a.getCreatedAt())
                .lines(a.getLines() == null ? List.of() : a.getLines().stream().map(l -> AsnLineResponse.builder()
                        .id(l.getId())
                        .skuCode(l.getSkuCode())
                        .shippedQuantity(l.getShippedQuantity())
                        .batchNumber(l.getBatchNumber())
                        .serialNumbers(l.getSerialNumbers())
                        .heatLotNumber(l.getHeatLotNumber())
                        .expiryDate(l.getExpiryDate())
                        .build()).toList())
                .build();
    }

    private PoDocumentResponse toDocDTO(SupplierPoDocumentRepository.Summary s) {
        return PoDocumentResponse.builder()
                .id(s.getId())
                .docNumber(s.getDocNumber())
                .purchaseOrderId(s.getPurchaseOrderId())
                .poNumber(s.getPoNumber())
                .asnId(s.getAsnId())
                .supplierId(s.getSupplierId())
                .docType(s.getDocType())
                .title(s.getTitle())
                .fileName(s.getFileName())
                .contentType(s.getContentType())
                .fileSizeBytes(s.getFileSizeBytes())
                .sha256Checksum(s.getSha256Checksum())
                .uploadedBy(s.getUploadedBy())
                .createdAt(s.getCreatedAt())
                .build();
    }

    private static String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) return "document.pdf";
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) return "document.pdf";
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
