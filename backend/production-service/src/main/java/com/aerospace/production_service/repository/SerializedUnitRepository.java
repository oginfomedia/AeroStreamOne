package com.aerospace.production_service.repository;

import com.aerospace.production_service.entity.SerializedUnit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SerializedUnitRepository extends JpaRepository<SerializedUnit, Long> {

    Optional<SerializedUnit> findBySerialNumber(String serialNumber);

    boolean existsBySerialNumber(String serialNumber);

    List<SerializedUnit> findByProductionOrderIdOrderBySerialNumberAsc(Long productionOrderId);
}
