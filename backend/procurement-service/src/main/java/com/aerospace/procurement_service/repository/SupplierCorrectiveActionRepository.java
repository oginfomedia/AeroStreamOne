package com.aerospace.procurement_service.repository;

import com.aerospace.procurement_service.entity.ScarStatus;
import com.aerospace.procurement_service.entity.SupplierCorrectiveAction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SupplierCorrectiveActionRepository extends JpaRepository<SupplierCorrectiveAction, Long> {
    List<SupplierCorrectiveAction> findBySupplier_IdOrderByCreatedAtDesc(Long supplierId);
    List<SupplierCorrectiveAction> findAllByOrderByCreatedAtDesc();
    // Kafka-redelivery guard: one SCAR per NCR + batch (batchNumber null → IS NULL).
    Optional<SupplierCorrectiveAction> findFirstByNcrNumberAndBatchNumber(String ncrNumber, String batchNumber);
    long countBySupplier_IdAndStatusIn(Long supplierId, List<ScarStatus> statuses);
    List<SupplierCorrectiveAction> findBySupplier_IdAndStatusInOrderByCreatedAtAsc(Long supplierId, List<ScarStatus> statuses);
}
