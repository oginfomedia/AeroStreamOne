package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroTaskCard;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MroTaskCardRepository extends JpaRepository<MroTaskCard, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from MroTaskCard c where c.id = :id")
    Optional<MroTaskCard> findByIdForUpdate(@Param("id") Long id);

    List<MroTaskCard> findAllByOrderByIdDesc();
    List<MroTaskCard> findByAircraft_IdOrderByIdDesc(Long aircraftId);
    List<MroTaskCard> findByWorkOrderIdOrderByIdDesc(Long workOrderId);
}
