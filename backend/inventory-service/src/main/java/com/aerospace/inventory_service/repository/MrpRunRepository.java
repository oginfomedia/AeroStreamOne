package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.MrpRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MrpRunRepository extends JpaRepository<MrpRun, Long> {
    List<MrpRun> findTop20ByOrderByExecutedAtDesc();
}
