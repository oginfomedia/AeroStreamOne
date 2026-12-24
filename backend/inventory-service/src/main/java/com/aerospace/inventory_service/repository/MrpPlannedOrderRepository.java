package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.MrpPlannedOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MrpPlannedOrderRepository extends JpaRepository<MrpPlannedOrder, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM MrpPlannedOrder o WHERE o.id = :id")
    Optional<MrpPlannedOrder> lockById(@Param("id") Long id);
}
