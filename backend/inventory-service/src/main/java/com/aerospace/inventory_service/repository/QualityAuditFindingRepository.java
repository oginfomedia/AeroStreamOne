package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.QualityAuditFinding;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QualityAuditFindingRepository extends JpaRepository<QualityAuditFinding, Long> {
    List<QualityAuditFinding> findByAuditIdOrderByIdAsc(Long auditId);
    List<QualityAuditFinding> findByAuditIdInOrderByIdAsc(Collection<Long> auditIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from QualityAuditFinding f where f.id = :id")
    Optional<QualityAuditFinding> findByIdForUpdate(@Param("id") Long id);
}
