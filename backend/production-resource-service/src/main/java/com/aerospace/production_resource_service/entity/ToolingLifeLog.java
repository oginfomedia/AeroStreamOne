package com.aerospace.production_resource_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Append-only audit log of tool usage (shots), regrinds, and wear events.
@Entity
@Table(name = "tooling_life_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolingLifeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tooling_id", nullable = false)
    @ToString.Exclude
    private Tooling tooling;

    @Column(nullable = false, length = 30)
    private String eventType; // USAGE, REGRIND, WEAR_CHECK

    @Column(nullable = false)
    private Integer shotsAdded;

    @Column(nullable = false)
    private Integer shotsAfter;

    @Column(nullable = false)
    private Integer regrindCountAfter;

    @Column(length = 100)
    private String performedBy;

    @Column(length = 500)
    private String remarks;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
    }
}
