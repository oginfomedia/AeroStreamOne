package com.aerospace.reporting_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// Part dimension of the reporting star schema (was an empty placeholder class). Kept up to
// date from stock-received events, so inventory facts can be valued and grouped by SKU.
@Entity
@Table(name = "part_dimension")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartDimension {
    @Id
    private Long partId;              // inventory-service Part.id

    private String partName;
    @Column(length = 100)
    private String skuCode;
    @Column(length = 20)
    private String uom;
    private Double unitPrice;         // latest standard unit cost
    private LocalDateTime lastUpdated;
}
