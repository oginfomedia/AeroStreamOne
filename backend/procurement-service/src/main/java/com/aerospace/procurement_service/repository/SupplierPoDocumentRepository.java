package com.aerospace.procurement_service.repository;

import com.aerospace.procurement_service.entity.SupplierPoDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface SupplierPoDocumentRepository extends JpaRepository<SupplierPoDocument, Long> {

    interface Summary {
        Long getId();
        String getDocNumber();
        Long getPurchaseOrderId();
        String getPoNumber();
        Long getAsnId();
        Long getSupplierId();
        String getDocType();
        String getTitle();
        String getFileName();
        String getContentType();
        Long getFileSizeBytes();
        String getSha256Checksum();
        String getUploadedBy();
        LocalDateTime getCreatedAt();
    }

    @Query("SELECT d.id AS id, d.docNumber AS docNumber, d.purchaseOrder.id AS purchaseOrderId, "
            + "d.purchaseOrder.poNumber AS poNumber, d.asnId AS asnId, d.supplierId AS supplierId, "
            + "d.docType AS docType, d.title AS title, d.fileName AS fileName, d.contentType AS contentType, "
            + "d.fileSizeBytes AS fileSizeBytes, d.sha256Checksum AS sha256Checksum, "
            + "d.uploadedBy AS uploadedBy, d.createdAt AS createdAt "
            + "FROM SupplierPoDocument d WHERE d.purchaseOrder.id = :poId ORDER BY d.createdAt DESC")
    List<Summary> findSummariesByPoId(@Param("poId") Long poId);

    @Query("SELECT d.id AS id, d.docNumber AS docNumber, d.purchaseOrder.id AS purchaseOrderId, "
            + "d.purchaseOrder.poNumber AS poNumber, d.asnId AS asnId, d.supplierId AS supplierId, "
            + "d.docType AS docType, d.title AS title, d.fileName AS fileName, d.contentType AS contentType, "
            + "d.fileSizeBytes AS fileSizeBytes, d.sha256Checksum AS sha256Checksum, "
            + "d.uploadedBy AS uploadedBy, d.createdAt AS createdAt "
            + "FROM SupplierPoDocument d WHERE d.supplierId = :supplierId ORDER BY d.createdAt DESC")
    List<Summary> findSummariesBySupplierId(@Param("supplierId") Long supplierId);
}
