package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.PartAlternate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PartAlternateRepository extends JpaRepository<PartAlternate, Long> {
    List<PartAlternate> findByPartIdAndActiveTrueOrderByPriorityAsc(Long partId);
    Optional<PartAlternate> findByPartIdAndAlternatePartId(Long partId, Long alternatePartId);
    void deleteByPartIdAndAlternatePartId(Long partId, Long alternatePartId);
}