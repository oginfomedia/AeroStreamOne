package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.MrpPlannedOrder;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MrpPlannedOrderRepository extends JpaRepository<MrpPlannedOrder, Long> {
}
