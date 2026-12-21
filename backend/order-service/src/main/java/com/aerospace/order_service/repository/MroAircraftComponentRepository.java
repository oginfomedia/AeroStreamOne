package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroAircraftComponent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MroAircraftComponentRepository extends JpaRepository<MroAircraftComponent, Long> {
    List<MroAircraftComponent> findByAircraft_IdOrderByIdAsc(Long aircraftId);
    List<MroAircraftComponent> findByAircraft_IdAndStatus(Long aircraftId, String status);
    List<MroAircraftComponent> findByPartNumberIgnoreCaseAndSerialNumberIgnoreCaseAndStatus(
            String partNumber, String serialNumber, String status);
}
