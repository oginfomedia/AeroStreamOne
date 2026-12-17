package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.OutTimeLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutTimeLogRepository extends JpaRepository<OutTimeLog, Long> {
    List<OutTimeLog> findByBatchOutTimeIdOrderByRecordedAtDescIdDesc(Long batchOutTimeId);
}