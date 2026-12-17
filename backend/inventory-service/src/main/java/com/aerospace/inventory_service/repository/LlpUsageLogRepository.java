package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.LlpUsageLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LlpUsageLogRepository extends JpaRepository<LlpUsageLog, Long> {
    List<LlpUsageLog> findByStockSerialIdOrderByRecordedAtDescIdDesc(Long stockSerialId);
}