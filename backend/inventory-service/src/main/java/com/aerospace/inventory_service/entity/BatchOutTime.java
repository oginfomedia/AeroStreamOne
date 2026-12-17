package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "batch_out_times",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_batch_out_time_part_batch",
                columnNames = {"part_id", "batch_number"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchOutTime {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "batch_number", nullable = false, length = 100)
    private String batchNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "out_time_state", nullable = false, length = 30)
    @Builder.Default
    private OutTimeState outTimeState = OutTimeState.IN_FREEZER;

    @Column(name = "last_checked_out_at")
    private LocalDateTime lastCheckedOutAt;

    @Builder.Default
    @Column(name = "accumulated_out_minutes", nullable = false)
    private Integer accumulatedOutMinutes = 0;

    @Builder.Default
    @Column(name = "extended_out_minutes", nullable = false)
    private Integer extendedOutMinutes = 0;

    @Column(name = "retested_by", length = 100)
    private String retestedBy;

    @Column(name = "retest_cert_ref", length = 255)
    private String retestCertRef;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}