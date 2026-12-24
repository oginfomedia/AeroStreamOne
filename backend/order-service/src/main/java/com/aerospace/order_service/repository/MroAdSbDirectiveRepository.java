package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroAdSbDirective;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MroAdSbDirectiveRepository extends JpaRepository<MroAdSbDirective, Long> {
    List<MroAdSbDirective> findByAircraft_IdOrderByIdDesc(Long aircraftId);
}
