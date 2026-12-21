package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.dto.ControlledDocumentResponseDTO;
import com.aerospace.inventory_service.dto.ControlledDocumentSummary;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.event.DocumentPendingReleaseEvent;
import com.aerospace.inventory_service.event.producer.InventoryProducer;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.ControlledDocumentRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.security.Signer;
import com.aerospace.inventory_service.security.TradeComplianceGuard;
import com.aerospace.inventory_service.service.ControlledDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ControlledDocumentServiceImpl implements ControlledDocumentService {

    private final ControlledDocumentRepository docRepository;
    private final PartRepository partRepository;
    private final DocumentSequenceService sequenceService;
    private final InventoryProducer inventoryProducer;
    private final TradeComplianceGuard tradeComplianceGuard;

    @Override
    @Transactional
    public ControlledDocumentResponseDTO upload(Long partId, String partRevision, String docType,
                                                String title, String docRevision, MultipartFile file, Signer actor) {
        Part part = partRepository.findById(partId)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + partId));
        tradeComplianceGuard.assertCanAccessTechnicalData(part);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file cannot be empty.");
        }
        if (docType == null || docType.isBlank()) {
            throw new IllegalArgumentException("Document type is required.");
        }
        ControlledDocType type;
        try {
            type = ControlledDocType.valueOf(docType.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown document type: " + docType);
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

        String partRev = (partRevision != null && !partRevision.isBlank())
                ? partRevision.trim().toUpperCase() : (part.getRevision() != null ? part.getRevision() : "A");
        String fileName = sanitizeFileName(file.getOriginalFilename());

        ControlledDocument saved = docRepository.save(ControlledDocument.builder()
                .docNumber(sequenceService.generate("DOC"))
                .partId(part.getId())
                .partRevision(partRev)
                .docType(type)
                .title(title != null && !title.isBlank() ? title.trim() : fileName)
                .fileName(fileName)
                .contentType(file.getContentType())
                .fileSizeBytes((long) bytes.length)
                .sha256Checksum(checksum)
                .fileData(bytes)
                .docRevision(docRevision != null && !docRevision.isBlank() ? docRevision.trim() : "1")
                .status(ControlledDocStatus.DRAFT)
                .uploadedBy(actor.username())
                .build());

        notifyPendingRelease(saved, part);
        return toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ControlledDocumentResponseDTO> listByPart(Long partId) {
        Part part = partRepository.findById(partId)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + partId));
        tradeComplianceGuard.assertCanAccessTechnicalData(part);
        return docRepository.findSummariesByPartId(partId).stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional
    public ControlledDocumentResponseDTO release(Long docId, Signer approver) {
        ControlledDocument doc = docRepository.findById(docId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + docId));
        Part part = partRepository.findById(doc.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + doc.getPartId()));
        tradeComplianceGuard.assertCanAccessTechnicalData(part);
        if (doc.getStatus() != ControlledDocStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT documents can be released.");
        }
        if (doc.getUploadedBy() != null && doc.getUploadedBy().equalsIgnoreCase(approver.username())) {
            throw new IllegalStateException("Separation of Duties: uploader cannot release their own document.");
        }
        doc.setStatus(ControlledDocStatus.RELEASED);
        doc.setApprovedBy(approver.username());
        doc.setApprovedAt(LocalDateTime.now());
        ControlledDocument saved = docRepository.saveAndFlush(doc);
        ControlledDocumentResponseDTO dto = toDTO(saved);
        docRepository.obsoletePreviousReleases(saved.getPartId(), saved.getDocType(), saved.getTitle(), saved.getId());
        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public ControlledDocument getForDownload(Long docId) {
        ControlledDocument doc = docRepository.findById(docId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + docId));
        Part part = partRepository.findById(doc.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + doc.getPartId()));
        tradeComplianceGuard.assertCanAccessTechnicalData(part);
        return doc;
    }

    @Override
    @Transactional
    public void deleteDraft(Long docId) {
        ControlledDocument doc = docRepository.findById(docId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + docId));
        Part part = partRepository.findById(doc.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + doc.getPartId()));
        tradeComplianceGuard.assertCanAccessTechnicalData(part);
        if (doc.getStatus() != ControlledDocStatus.DRAFT) {
            throw new IllegalStateException("Released or obsolete controlled documents cannot be deleted.");
        }
        docRepository.delete(doc);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ControlledDocumentResponseDTO> listPendingRelease() {
        List<ControlledDocumentSummary> drafts = docRepository.findSummariesByStatus(ControlledDocStatus.DRAFT);
        Map<Long, Part> parts = partRepository.findAllById(
                        drafts.stream().map(ControlledDocumentSummary::partId).distinct().toList())
                .stream().collect(Collectors.toMap(Part::getId, Function.identity()));
        return drafts.stream()
                .filter(d -> tradeComplianceGuard.canAccessPart(parts.get(d.partId())))
                .map(d -> {
                    ControlledDocumentResponseDTO dto = toDTO(d);
                    Part p = parts.get(d.partId());
                    if (p != null) {
                        dto.setPartSkuCode(p.getSkuCode());
                        dto.setPartName(p.getName());
                    }
                    return dto;
                }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countPendingRelease() {
        return listPendingRelease().size();
    }

    // Tell the people who can release it. Sent only after the upload commits, so nobody is
    // alerted about a document that was rolled back; a Kafka failure never blocks the upload.
    private void notifyPendingRelease(ControlledDocument doc, Part part) {
        DocumentPendingReleaseEvent event = DocumentPendingReleaseEvent.builder()
                .documentId(doc.getId())
                .docNumber(doc.getDocNumber())
                .partId(part.getId())
                .partSkuCode(part.getSkuCode())
                .partName(part.getName())
                .partRevision(doc.getPartRevision())
                .docType(doc.getDocType().name())
                .title(doc.getTitle())
                .uploadedBy(doc.getUploadedBy())
                .uploadedAt(LocalDateTime.now())
                .build();
        Runnable send = () -> {
            try {
                inventoryProducer.sendDocumentPendingReleaseEvent(event);
            } catch (Exception ex) {
                log.warn("Could not publish pending-release notification for {}: {}", doc.getDocNumber(), ex.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { send.run(); }
            });
        } else {
            send.run();
        }
    }

    // Keep only the base name (browsers may send a full client path) and cap it at the column size.
    private static String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) return "document.bin";
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) return "document.bin";
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private ControlledDocumentResponseDTO toDTO(ControlledDocument d) {
        return ControlledDocumentResponseDTO.builder()
                .id(d.getId())
                .docNumber(d.getDocNumber())
                .partId(d.getPartId())
                .partRevision(d.getPartRevision())
                .docType(d.getDocType().name())
                .title(d.getTitle())
                .fileName(d.getFileName())
                .contentType(d.getContentType())
                .fileSizeBytes(d.getFileSizeBytes())
                .sha256Checksum(d.getSha256Checksum())
                .docRevision(d.getDocRevision())
                .status(d.getStatus().name())
                .uploadedBy(d.getUploadedBy())
                .approvedBy(d.getApprovedBy())
                .approvedAt(d.getApprovedAt())
                .createdAt(d.getCreatedAt())
                .build();
    }

    private ControlledDocumentResponseDTO toDTO(ControlledDocumentSummary d) {
        return ControlledDocumentResponseDTO.builder()
                .id(d.id())
                .docNumber(d.docNumber())
                .partId(d.partId())
                .partRevision(d.partRevision())
                .docType(d.docType().name())
                .title(d.title())
                .fileName(d.fileName())
                .contentType(d.contentType())
                .fileSizeBytes(d.fileSizeBytes())
                .sha256Checksum(d.sha256Checksum())
                .docRevision(d.docRevision())
                .status(d.status().name())
                .uploadedBy(d.uploadedBy())
                .approvedBy(d.approvedBy())
                .approvedAt(d.approvedAt())
                .createdAt(d.createdAt())
                .build();
    }
}
