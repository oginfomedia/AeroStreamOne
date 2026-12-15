package com.aerospace.inventory_service.dto;

import lombok.*;
import java.time.LocalDateTime;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class ControlledDocumentResponseDTO {
    private Long id;
    private String docNumber;
    private Long partId;
    private String partRevision;
    private String docType;
    private String title;
    private String fileName;
    private String contentType;
    private Long fileSizeBytes;
    private String sha256Checksum;
    private String docRevision;
    private String status;
    private String uploadedBy;
    private String approvedBy;
    private LocalDateTime approvedAt;
    private LocalDateTime createdAt;
}