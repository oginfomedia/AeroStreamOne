package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.dto.ControlledDocumentSummary;
import com.aerospace.inventory_service.entity.ControlledDocStatus;
import com.aerospace.inventory_service.entity.ControlledDocType;
import com.aerospace.inventory_service.entity.ControlledDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ControlledDocumentRepository extends JpaRepository<ControlledDocument, Long> {

    // Metadata only: listing a part's documents must not pull every file's bytes (up to 25 MB each)
    // into memory. A JPQL constructor projection never selects the file_data column.
    @Query("SELECT new com.aerospace.inventory_service.dto.ControlledDocumentSummary("
            + "d.id, d.docNumber, d.partId, d.partRevision, d.docType, d.title, d.fileName, d.contentType, "
            + "d.fileSizeBytes, d.sha256Checksum, d.docRevision, d.status, d.uploadedBy, d.approvedBy, "
            + "d.approvedAt, d.createdAt) "
            + "FROM ControlledDocument d WHERE d.partId = :partId ORDER BY d.createdAt DESC")
    List<ControlledDocumentSummary> findSummariesByPartId(@Param("partId") Long partId);

    // Documents awaiting release across all parts, oldest first (metadata only, no file bytes).
    @Query("SELECT new com.aerospace.inventory_service.dto.ControlledDocumentSummary("
            + "d.id, d.docNumber, d.partId, d.partRevision, d.docType, d.title, d.fileName, d.contentType, "
            + "d.fileSizeBytes, d.sha256Checksum, d.docRevision, d.status, d.uploadedBy, d.approvedBy, "
            + "d.approvedAt, d.createdAt) "
            + "FROM ControlledDocument d WHERE d.status = :status ORDER BY d.createdAt ASC")
    List<ControlledDocumentSummary> findSummariesByStatus(@Param("status") ControlledDocStatus status);

    long countByStatus(ControlledDocStatus status);

    // Releasing a new version of a document (same part, type and title) supersedes the
    // previously released one, so only one RELEASED version is ever current on the shop floor.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ControlledDocument d SET d.status = com.aerospace.inventory_service.entity.ControlledDocStatus.OBSOLETE "
            + "WHERE d.partId = :partId AND d.docType = :docType AND LOWER(d.title) = LOWER(:title) "
            + "AND d.status = com.aerospace.inventory_service.entity.ControlledDocStatus.RELEASED AND d.id <> :keepId")
    int obsoletePreviousReleases(@Param("partId") Long partId, @Param("docType") ControlledDocType docType,
                                 @Param("title") String title, @Param("keepId") Long keepId);
}
