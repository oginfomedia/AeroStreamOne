package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.QualityAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QualityAuditRepository extends JpaRepository<QualityAudit, Long> {
    List<QualityAudit> findAllByOrderByPlannedDateDesc();
}
