package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.OpenItemClearing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OpenItemClearingRepository extends JpaRepository<OpenItemClearing, Long> {
    List<OpenItemClearing> findAllByOrderByIdDesc();
    List<OpenItemClearing> findByLedgerTypeOrderByIdDesc(String ledgerType);
    List<OpenItemClearing> findByLedgerTypeAndInvoiceRef(String ledgerType, String invoiceRef);
    List<OpenItemClearing> findByLedgerTypeAndSettlementRef(String ledgerType, String settlementRef);

    /**
     * Transaction-scoped PostgreSQL advisory lock serialising AP clearing: AP payables and settlements
     * are derived from GL lines (no row to lock), so two concurrent clearings could both see the same
     * open balance. Released automatically at commit/rollback.
     */
    @org.springframework.data.jpa.repository.Query(
            value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext('AP_OPEN_ITEM_CLEARING'))) l", nativeQuery = true)
    Integer lockApClearing();
}
