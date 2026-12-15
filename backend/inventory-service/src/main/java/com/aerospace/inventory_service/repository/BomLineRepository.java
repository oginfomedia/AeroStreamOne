package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.BomLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BomLineRepository extends JpaRepository<BomLine, Long> {
    List<BomLine> findByComponentPartId(Long componentPartId); //use for where-used search
}