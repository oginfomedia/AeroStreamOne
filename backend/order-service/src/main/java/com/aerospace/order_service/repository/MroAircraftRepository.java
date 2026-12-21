package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroAircraft;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MroAircraftRepository extends JpaRepository<MroAircraft, Long> {
    Optional<MroAircraft> findByTailNumberIgnoreCase(String tailNumber);
    boolean existsByTailNumberIgnoreCase(String tailNumber);
    List<MroAircraft> findAllByOrderByTailNumberAsc();
}
