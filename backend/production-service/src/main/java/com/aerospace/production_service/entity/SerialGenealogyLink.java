package com.aerospace.production_service.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "serial_genealogy_links")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SerialGenealogyLink {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "production_order_id", nullable = false)
    @ToString.Exclude
    private ProductionOrder productionOrder;

    @Column(name = "parent_serial_number", nullable = false, length = 100)
    private String parentSerialNumber;

    private Long parentPartId;
    private String parentPartNumber;

    private Long childMaterialId;
    private Long childPartId;
    private String childPartNumber;
    private String childPartName;

    private String childSerialNumber;
    private String childBatchNumber;
    private String heatLotNumber;
    private String materialIssueNumber;

    @Builder.Default
    private Integer quantityUsed = 1;

    private String linkedBy;

    @Builder.Default
    private LocalDateTime linkedAt = LocalDateTime.now();
}