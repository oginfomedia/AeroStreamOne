package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mro_labour_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroLabourLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_card_id", nullable = false)
    @ToString.Exclude
    private MroTaskCard taskCard;

    @Column(name = "mechanic_username", nullable = false, length = 100)
    private String mechanicUsername;

    @Column(name = "mechanic_licence_no", length = 80)
    private String mechanicLicenceNo;

    @Column(name = "clock_in_at", nullable = false)
    private LocalDateTime clockInAt;

    @Column(name = "clock_out_at")
    private LocalDateTime clockOutAt;

    @Builder.Default
    @Column(name = "minutes_logged", nullable = false)
    private Integer minutesLogged = 0;

    @Builder.Default
    @Column(name = "hourly_rate", nullable = false, precision = 10, scale = 2)
    private BigDecimal hourlyRate = new BigDecimal("85.00");

    @Builder.Default
    @Column(name = "labour_cost", nullable = false, precision = 14, scale = 2)
    private BigDecimal labourCost = BigDecimal.ZERO;

    @Column(name = "work_notes", length = 500)
    private String workNotes;

    // ACTIVE | COMPLETED
    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";
}
