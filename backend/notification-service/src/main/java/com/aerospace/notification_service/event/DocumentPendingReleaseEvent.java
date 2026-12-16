package com.aerospace.notification_service.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Published by inventory-service when a controlled document is uploaded and waits for
 * release. Local mirror: field names must match inventory-service's copy.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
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
