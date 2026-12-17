package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.BatchOutTime;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BatchOutTimeRepository extends JpaRepository<BatchOutTime, Long> {
    Optional<BatchOutTime> findByPartIdAndBatchNumber(Long partId, String batchNumber);
    List<BatchOutTime> findByPartIdOrderByIdDesc(Long partId);
}