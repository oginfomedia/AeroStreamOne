package com.aerospace.production_resource_service.repository;

import com.aerospace.production_resource_service.entity.ToolingReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ToolingReservationRepository extends JpaRepository<ToolingReservation, Long> {
    List<ToolingReservation> findByToolingIdOrderByReservedFromAsc(Long toolingId);
    List<ToolingReservation> findByProductionOrderId(Long productionOrderId);

    @Query("select r from ToolingReservation r where r.tooling.id = :toolingId " +
            "and r.status = com.aerospace.production_resource_service.entity.ReservationStatus.ACTIVE " +
            "and r.id <> :excludeId " +
            "and r.reservedFrom < :to and r.reservedTo > :from")
    List<ToolingReservation> findOverlapping(@Param("toolingId") Long toolingId,
                                               @Param("from") LocalDateTime from,
                                               @Param("to") LocalDateTime to,
                                               @Param("excludeId") Long excludeId);

    @Query("select r from ToolingReservation r where r.tooling.id = :toolingId " +
            "and r.status = com.aerospace.production_resource_service.entity.ReservationStatus.ACTIVE " +
            "and r.reservedFrom <= :at and r.reservedTo > :at " +
            "and (r.productionOrderId is null or r.productionOrderId <> :excludeProductionOrderId)")
    List<ToolingReservation> findActiveConflict(@Param("toolingId") Long toolingId,
                                                  @Param("at") LocalDateTime at,
                                                  @Param("excludeProductionOrderId") Long excludeProductionOrderId);
}
