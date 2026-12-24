package com.aerospace.procurement_service.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.aerospace.procurement_service.entity.VendorInvoice;

@Repository
public interface VendorInvoiceRepository extends JpaRepository<VendorInvoice, Long> {

   // Row-locked read for approve/reject/markPaid — same pattern as
   // PurchaseOrderRepository.lockById, prevents two concurrent actions (double-click, or
   // a retry) from both reading the same pre-transition status and double-firing AP posting.
   @Lock(LockModeType.PESSIMISTIC_WRITE)
   @Query("select v from VendorInvoice v where v.id = :id")
   Optional<VendorInvoice> lockById(@Param("id") Long id);

   // Quantity of a PO line already claimed by earlier (non-rejected) invoices — partial
   // invoicing must be matched against accepted MINUS already billed, not accepted alone.
   @Query("select coalesce(sum(li.invoicedQuantity), 0) from VendorInvoiceLineItem li "
        + "where li.vendorInvoice.purchaseOrder.id = :poId and li.skuCode = :sku "
        + "and li.vendorInvoice.status <> com.aerospace.procurement_service.entity.InvoiceStatus.REJECTED")
   Long sumBilledQuantity(@Param("poId") Long poId, @Param("sku") String sku);

   List<VendorInvoice> findByPurchaseOrder_Supplier_IdOrderByInvoiceDateDesc(Long supplierId);
}
