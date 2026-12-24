package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroLabourLog;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MroLabourLogRepository extends JpaRepository<MroLabourLog, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from MroLabourLog l where l.id = :id")
    Optional<MroLabourLog> findByIdForUpdate(@Param("id") Long id);

    List<MroLabourLog> findByTaskCard_IdOrderByClockInAtDesc(Long taskCardId);
    List<MroLabourLog> findByTaskCard_Aircraft_Id(Long aircraftId);
    Optional<MroLabourLog> findFirstByTaskCard_IdAndMechanicUsernameAndStatus(Long taskCardId, String mechanicUsername, String status);
    List<MroLabourLog> findAllByOrderByClockInAtDesc();
}
