package com.aerospace.reporting_service.repository;

import com.aerospace.reporting_service.entity.PartDimension;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartDimensionRepository extends JpaRepository<PartDimension, Long> {
}
