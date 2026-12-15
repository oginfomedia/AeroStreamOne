package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.EcnStatus;
import com.aerospace.inventory_service.entity.EngineeringChangeOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EngineeringChangeOrderRepository extends JpaRepository<EngineeringChangeOrder, Long> {
    List<EngineeringChangeOrder> findAllByOrderByCreatedAtDesc();
    List<EngineeringChangeOrder> findByPartIdOrderByCreatedAtDesc(Long partId);
    boolean existsByPartIdAndStatusIn(Long partId, List<EcnStatus> statuses);
}