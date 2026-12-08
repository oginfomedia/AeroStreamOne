package com.aerospace.qa_service.service.impl;

import com.aerospace.qa_service.dto.CocGenerateRequest;
import com.aerospace.qa_service.dto.CocResponse;
import com.aerospace.qa_service.entity.CertificateOfConformance;
import com.aerospace.qa_service.entity.InspectionReport;
import com.aerospace.qa_service.exception.ResourceNotFoundException;
import com.aerospace.qa_service.repository.CertificateOfConformanceRepository;
import com.aerospace.qa_service.repository.InspectionRepository;
import com.aerospace.qa_service.security.SignaturePayload;
import com.aerospace.qa_service.service.CocService;
import com.aerospace.common.numbering.DocumentSequenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CocServiceImpl implements CocService {

    static final int CURRENT_SIGNATURE_VERSION = 2;

    private final CertificateOfConformanceRepository cocRepository;
    private final InspectionRepository inspectionRepository;
    private final DocumentSequenceService documentSequenceService;

    @Override
    @Transactional
    public CocResponse generate(CocGenerateRequest request) {
        var existing = cocRepository.findByInspectionReportId(request.getInspectionReportId());
        if (existing.isPresent()) {
            return toDTO(existing.get()); // idempotent — same inspection, same certificate
        }

        if (request.getIssuedByUsername() == null || request.getIssuedByUsername().isBlank()) {
            throw new IllegalStateException("Cannot issue CoC: no authenticated issuer.");
        }

        InspectionReport report = inspectionRepository.findById(request.getInspectionReportId())
                .orElseThrow(() -> new ResourceNotFoundException("Inspection report not found: " + request.getInspectionReportId()));

        if (report.getApprovedQty() == null || report.getApprovedQty() <= 0) {
            throw new IllegalStateException("Cannot certify a report with 0 approved quantity.");
        }

        // Postgres timestamp(6) keeps microseconds; truncating here means the value that is
        // hashed is exactly the value that comes back from the DB, so verification is stable.
        LocalDateTime issuedAt = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        CertificateOfConformance coc = CertificateOfConformance.builder()
                .cocNumber(documentSequenceService.generate("COC"))
                .partId(report.getPartId())
                .partName(request.getPartName())
                .skuCode(request.getSkuCode())
                .batchNumber(report.getBatchNumber())
                .poNumber(request.getPoNumber())
                .quantityCertified(report.getApprovedQty())
                .inspectionReport(report)
                .certifyingStandard(request.getCertifyingStandard())
                .issuedBy(request.getIssuedBy())
                .issuedByUsername(request.getIssuedByUsername())
                .issuedAt(issuedAt)                       // stored = signed (was never set before)
                .signatureVersion(CURRENT_SIGNATURE_VERSION)
                .build();
        coc.setSignatureHash(computeSignatureHashV2(coc));

        CertificateOfConformance saved = cocRepository.save(coc);
        log.info("[COC] {} issued by {} for batch {} ({} units)",
                saved.getCocNumber(), saved.getIssuedByUsername(), saved.getBatchNumber(), saved.getQuantityCertified());
        return toDTO(saved);
    }

    @Override
    public CocResponse getById(Long id) {
        return toDTO(findOrThrow(id));
    }

    @Override
    public List<CocResponse> getByBatch(String batchNumber) {
        return cocRepository.findByBatchNumberOrderByIssuedAtDesc(batchNumber).stream().map(this::toDTO).toList();
    }

    @Override
    public List<CocResponse> getByPart(Long partId) {
        return cocRepository.findByPartIdOrderByIssuedAtDesc(partId).stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CocResponse verifySignature(Long id) {
        CertificateOfConformance c = findOrThrow(id);
        CocResponse dto = toDTO(c);
        dto.setSignatureValid(isSignatureValid(c));
        return dto;
    }

    private CertificateOfConformance findOrThrow(Long id) {
        return cocRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Certificate not found: " + id));
    }

    // v2 — every field printed on the certificate. The DB id is not included because it
    // only exists after INSERT; cocNumber is unique and already identifies the certificate.
    String computeSignatureHashV2(CertificateOfConformance c) {
        return new SignaturePayload()
                .put("v", "2")
                .put("cocNumber", c.getCocNumber())
                .put("inspectionReportId", c.getInspectionReport() != null ? c.getInspectionReport().getId() : null)
                .put("partId", c.getPartId())
                .put("partName", c.getPartName())
                .put("sku", c.getSkuCode())
                .put("batch", c.getBatchNumber())
                .put("po", c.getPoNumber())
                .put("qty", c.getQuantityCertified())
                .put("standard", c.getCertifyingStandard())
                .put("issuerUser", c.getIssuedByUsername())
                .put("issuerName", c.getIssuedBy())
                .put("issuedAt", c.getIssuedAt())
                .sha256Hex();
    }

    // Returns null for legacy v1 certificates: v1 hashed a local issuedAt that was never
    // saved (@PrePersist stamped a different now()), so it can't be recomputed. Reporting
    // INVALID for certificates nobody touched would be wrong, so v1 = "cannot be re-verified".
    private Boolean isSignatureValid(CertificateOfConformance c) {
        if (c.getSignatureVersion() == null || c.getSignatureVersion() < CURRENT_SIGNATURE_VERSION) {
            return null;
        }
        if (c.getSignatureHash() == null) return false;
        return SignaturePayload.matches(computeSignatureHashV2(c), c.getSignatureHash());
    }

    private CocResponse toDTO(CertificateOfConformance c) {
        return CocResponse.builder()
                .id(c.getId())
                .cocNumber(c.getCocNumber())
                .partId(c.getPartId())
                .partName(c.getPartName())
                .skuCode(c.getSkuCode())
                .batchNumber(c.getBatchNumber())
                .poNumber(c.getPoNumber())
                .quantityCertified(c.getQuantityCertified())
                .inspectionReportId(c.getInspectionReport().getId())
                .certifyingStandard(c.getCertifyingStandard())
                .issuedBy(c.getIssuedBy())
                .issuedByUsername(c.getIssuedByUsername())
                .issuedAt(c.getIssuedAt())
                .signatureHash(c.getSignatureHash())
                .signatureVersion(c.getSignatureVersion())
                .build();
    }
}
