package com.aerospace.inventory_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Published when a controlled document is uploaded and is waiting for someone other than
 * the uploader to release it. Consumed by notification-service (field names must match its copy).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentPendingReleaseEvent {
    private Long documentId;
    private String docNumber;
    private Long partId;
    private String partSkuCode;
    private String partName;
    private String partRevision;
    private String docType;
    private String title;
    private String uploadedBy;
    private LocalDateTime uploadedAt;
}
