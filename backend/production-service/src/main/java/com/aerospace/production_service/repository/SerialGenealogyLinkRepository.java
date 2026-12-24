package com.aerospace.production_service.repository;

import com.aerospace.production_service.entity.SerialGenealogyLink;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SerialGenealogyLinkRepository extends JpaRepository<SerialGenealogyLink, Long> {
    List<SerialGenealogyLink> findByProductionOrderIdOrderByIdAsc(Long productionOrderId);
    List<SerialGenealogyLink> findByParentSerialNumberIgnoreCaseOrderByIdAsc(String parentSerialNumber);
    List<SerialGenealogyLink> findByChildSerialNumberIgnoreCaseOrderByIdDesc(String childSerialNumber);
    void deleteByProductionOrderIdAndParentSerialNumberIgnoreCase(Long orderId, String parentSerialNumber);
}