package com.aerospace.procurement_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "supplier_po_documents")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierPoDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doc_number", unique = true, nullable = false, length = 100)
    private String docNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "asn_id")
    private Long asnId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "doc_type", nullable = false, length = 40)
    private String docType; // COC | FORM_8130_3 | TEST_REPORT | MTR | FAIR | OTHER

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", length = 120)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Column(name = "sha256_checksum", nullable = false, length = 64)
    private String sha256Checksum;

    // Plain byte[] maps to PostgreSQL BYTEA cleanly under Hibernate 6; @Lob maps to OID/bigint and fails at insert time.
    @Column(name = "file_data", nullable = false, columnDefinition = "bytea")
    @ToString.Exclude
    private byte[] fileData;

    @Column(name = "uploaded_by")
    private String uploadedBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
