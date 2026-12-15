package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;

@Entity
@Table(name = "part_alternates")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartAlternate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "alternate_part_id", nullable = false)
    private Long alternatePartId;

    @Enumerated(EnumType.STRING)
    @Column(name = "alternate_type", nullable = false, length = 30)
    @Builder.Default
    private AlternateType alternateType = AlternateType.SUBSTITUTE;

    @Column(nullable = false)
    @Builder.Default
    private Integer priority = 1;

    @Column(name = "approval_ref", length = 120)
    private String approvalRef;

    @Column(length = 500)
    private String notes;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @PrePersist
    private void stampActor() {
        var ctx = SecurityContextHolder.getContext();
        var auth = ctx != null ? ctx.getAuthentication() : null;
        this.createdBy = auth != null ? auth.getName() : "SYSTEM";
    }
}