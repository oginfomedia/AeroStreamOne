package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.DemandForecast;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DemandForecastRepository extends JpaRepository<DemandForecast, Long> {
    List<DemandForecast> findAllByOrderByPeriodDateAscIdAsc();
    List<DemandForecast> findByStatusOrderByPeriodDateAsc(String status);
}
