package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "out_time_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutTimeLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "batch_out_time_id", nullable = false)
    private Long batchOutTimeId;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "batch_number", nullable = false, length = 100)
    private String batchNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 30)
    private OutTimeActionType actionType;

    @Builder.Default
    @Column(name = "minutes_delta", nullable = false)
    private Integer minutesDelta = 0;

    @Column(name = "total_after_minutes", nullable = false)
    private Integer totalAfterMinutes;

    @Column(name = "remaining_after_minutes", nullable = false)
    private Integer remainingAfterMinutes;

    @Column(name = "purpose_or_ref", length = 255)
    private String purposeOrRef;

    @Column(length = 1000)
    private String remarks;

    @Column(name = "actor_username", length = 100)
    private String actorUsername;

    @Builder.Default
    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt = LocalDateTime.now();
}