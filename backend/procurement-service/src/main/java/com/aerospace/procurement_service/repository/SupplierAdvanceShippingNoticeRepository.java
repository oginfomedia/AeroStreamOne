package com.aerospace.procurement_service.repository;

import com.aerospace.procurement_service.entity.SupplierAdvanceShippingNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupplierAdvanceShippingNoticeRepository extends JpaRepository<SupplierAdvanceShippingNotice, Long> {
    List<SupplierAdvanceShippingNotice> findBySupplierIdOrderByCreatedAtDesc(Long supplierId);
    List<SupplierAdvanceShippingNotice> findByPurchaseOrder_IdOrderByCreatedAtDesc(Long purchaseOrderId);
}
