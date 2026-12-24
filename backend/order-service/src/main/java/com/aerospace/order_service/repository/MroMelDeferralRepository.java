package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroMelDeferral;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MroMelDeferralRepository extends JpaRepository<MroMelDeferral, Long> {
    List<MroMelDeferral> findByAircraft_IdOrderByDeferredAtDesc(Long aircraftId);
}
