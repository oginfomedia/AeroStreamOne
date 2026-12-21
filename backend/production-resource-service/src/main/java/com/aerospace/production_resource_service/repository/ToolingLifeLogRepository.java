package com.aerospace.production_resource_service.repository;

import com.aerospace.production_resource_service.entity.ToolingLifeLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ToolingLifeLogRepository extends JpaRepository<ToolingLifeLog, Long> {
    List<ToolingLifeLog> findByToolingIdOrderByCreatedAtDesc(Long toolingId);
}
