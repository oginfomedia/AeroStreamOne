package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "bom_headers")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BomHeader {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "parent_part_id", nullable = false)
    private Long parentPartId;

    @Enumerated(EnumType.STRING)
    @Column(name = "bom_type", nullable = false, length = 10)
    @Builder.Default
    private BomType bomType = BomType.EBOM;

    @Column(name = "bom_revision", nullable = false, length = 20)
    @Builder.Default
    private String bomRevision = "A";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private BomStatus status = BomStatus.ACTIVE;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(length = 1000)
    private String notes;

    @OneToMany(mappedBy = "bomHeader", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<BomLine> lines = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @PrePersist
    private void stampCreator() {
        var ctx = SecurityContextHolder.getContext();
        var auth = ctx != null ? ctx.getAuthentication() : null;
        this.createdBy = auth != null ? auth.getName() : "SYSTEM";
    }
}