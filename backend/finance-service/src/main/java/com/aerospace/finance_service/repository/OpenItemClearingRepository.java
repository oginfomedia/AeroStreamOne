package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.OpenItemClearing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OpenItemClearingRepository extends JpaRepository<OpenItemClearing, Long> {
    List<OpenItemClearing> findAllByOrderByIdDesc();
    List<OpenItemClearing> findByLedgerTypeOrderByIdDesc(String ledgerType);
    List<OpenItemClearing> findByLedgerTypeAndInvoiceRef(String ledgerType, String invoiceRef);
    List<OpenItemClearing> findByLedgerTypeAndSettlementRef(String ledgerType, String settlementRef);
}
