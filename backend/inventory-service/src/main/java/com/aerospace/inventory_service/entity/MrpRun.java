package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "mrp_runs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MrpRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_number", unique = true, nullable = false, length = 100)
    private String runNumber;

    @Column(name = "horizon_days", nullable = false)
    private int horizonDays;

    @Column(name = "include_draft_sales_orders", nullable = false)
    private boolean includeDraftSalesOrders;

    @Column(name = "include_forecasts", nullable = false)
    private boolean includeForecasts;

    @Column(name = "bom_type", nullable = false, length = 20)
    private String bomType;

    @Column(name = "total_parts_evaluated", nullable = false)
    private int totalPartsEvaluated;

    @Column(name = "total_shortages", nullable = false)
    private int totalShortages;

    @Column(columnDefinition = "text")
    private String warnings;

    @Column(name = "executed_by")
    private String executedBy;

    @Column(name = "executed_at", nullable = false)
    private LocalDateTime executedAt;

    @OneToMany(mappedBy = "mrpRun", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("bomLevel ASC, suggestedReleaseDate ASC, id ASC")
    @Builder.Default
    private List<MrpPlannedOrder> plannedOrders = new ArrayList<>();
}
