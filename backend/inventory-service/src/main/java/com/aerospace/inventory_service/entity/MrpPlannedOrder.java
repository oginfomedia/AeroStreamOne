package com.aerospace.inventory_service.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "mrp_planned_orders")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MrpPlannedOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mrp_run_id", nullable = false)
    private MrpRun mrpRun;

    @Column(name = "planned_order_number", nullable = false, length = 100)
    private String plannedOrderNumber;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "sku_code", nullable = false, length = 100)
    private String skuCode;

    @Column(name = "part_name", nullable = false, length = 255)
    private String partName;

    @Column(name = "procurement_type", nullable = false, length = 30)
    private String procurementType; // BUY | MAKE | MAKE_OR_BUY

    @Column(name = "action_type", nullable = false, length = 40)
    private String actionType; // PURCHASE_REQUISITION | PRODUCTION_ORDER

    @Column(name = "bom_level", nullable = false)
    private int bomLevel;

    @Column(name = "parent_sku_code", length = 100)
    private String parentSkuCode;

    @Column(name = "gross_requirement", nullable = false)
    private int grossRequirement;

    @Column(name = "safety_stock", nullable = false)
    private int safetyStock;

    @Column(name = "on_hand_stock", nullable = false)
    private int onHandStock;

    @Column(name = "open_po_supply", nullable = false)
    private int openPoSupply;

    @Column(name = "open_production_supply", nullable = false)
    private int openProductionSupply;

    @Column(name = "net_requirement", nullable = false)
    private int netRequirement;

    @Column(name = "lead_time_days", nullable = false)
    private int leadTimeDays;

    @Column(name = "required_date", nullable = false)
    private LocalDate requiredDate;

    @Column(name = "suggested_release_date", nullable = false)
    private LocalDate suggestedReleaseDate;

    @Column(name = "late_flag", nullable = false)
    private boolean lateFlag;

    @Column(name = "demand_sources", length = 1000)
    private String demandSources;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "PLANNED"; // PLANNED | CONVERTED | DISMISSED

    @Column(name = "converted_ref", length = 120)
    private String convertedRef;
}
