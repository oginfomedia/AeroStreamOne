package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.BomHeader;
import com.aerospace.inventory_service.entity.BomStatus;
import com.aerospace.inventory_service.entity.BomType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BomHeaderRepository extends JpaRepository<BomHeader, Long> {
    List<BomHeader> findByParentPartIdOrderByBomTypeAscBomRevisionDesc(Long parentPartId);
    Optional<BomHeader> findByParentPartIdAndBomTypeAndBomRevisionIgnoreCase(Long parentPartId, BomType bomType, String bomRevision);
    // Newest first by id: revision labels are free text ("9" vs "10", "B" vs "AA"), so they can't be sorted.
    List<BomHeader> findByParentPartIdAndBomTypeAndStatusOrderByIdDesc(Long parentPartId, BomType bomType, BomStatus status);
}
