package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.CashReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CashReceiptRepository extends JpaRepository<CashReceipt, Long> {
    Optional<CashReceipt> findByReceiptNumber(String receiptNumber);
    List<CashReceipt> findAllByOrderByIdDesc();
}
