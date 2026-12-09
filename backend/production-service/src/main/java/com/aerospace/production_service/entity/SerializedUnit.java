package com.aerospace.production_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * One physical, individually serialized unit built by a production order.
 * Serial genealogy: serial -> production order -> its materials (batch + issue number)
 * and stage logs (operator + calibrated tool).
 */
@Entity
@Table(name = "serialized_units")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SerializedUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String serialNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "production_order_id", nullable = false)
    @ToString.Exclude
    private ProductionOrder productionOrder;

    // Loose reference into inventory-service (no FK), plus a denormalized snapshot.
    private Long partId;
    private String partNumber;

    private String outputBatchNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    @Builder.Default
    private UnitStatus status = UnitStatus.BUILT;

    private String builtBy;

    @Column(nullable = false)
    private LocalDateTime builtAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.builtAt == null) this.builtAt = now;
        this.createdAt = now;
    }

    public enum UnitStatus {
        BUILT
    }
}
