package com.aerospace.inventory_service.dto;

import com.aerospace.inventory_service.entity.ControlledDocStatus;
import com.aerospace.inventory_service.entity.ControlledDocType;

import java.time.LocalDateTime;

// Metadata-only view of a controlled document, built by a JPQL constructor projection so a
// listing never selects the file bytes (file_data).
public record ControlledDocumentSummary(Long id, String docNumber, Long partId, String partRevision,
                                        ControlledDocType docType, String title, String fileName,
                                        String contentType, Long fileSizeBytes, String sha256Checksum,
                                        String docRevision, ControlledDocStatus status, String uploadedBy,
                                        String approvedBy, LocalDateTime approvedAt, LocalDateTime createdAt) {}
