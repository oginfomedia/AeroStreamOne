package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "controlled_documents")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ControlledDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doc_number", nullable = false, unique = true, length = 50)
    private String docNumber;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "part_revision", nullable = false, length = 20)
    @Builder.Default
    private String partRevision = "A";

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false, length = 30)
    private ControlledDocType docType;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", length = 150)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Column(name = "sha256_checksum", nullable = false, length = 64)
    private String sha256Checksum;

    // Plain byte[] maps to PostgreSQL BYTEA (V10). @Lob must NOT be used here: with Hibernate 6
    // it maps to an OID large object, which fails ddl-auto=validate against the BYTEA column.
    // The bytes are never loaded for listings — see ControlledDocumentRepository.findSummariesByPartId.
    @Column(name = "file_data", nullable = false, columnDefinition = "bytea")
    @ToString.Exclude
    private byte[] fileData;

    @Column(name = "doc_revision", nullable = false, length = 20)
    @Builder.Default
    private String docRevision = "1";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ControlledDocStatus status = ControlledDocStatus.DRAFT;

    @Column(name = "uploaded_by", length = 100)
    private String uploadedBy;

    @Column(name = "approved_by", length = 100)
    private String approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}