package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.CashReceipt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CashReceiptRepository extends JpaRepository<CashReceipt, Long> {
    Optional<CashReceipt> findByReceiptNumber(String receiptNumber);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM CashReceipt r WHERE r.id = :id")
    Optional<CashReceipt> lockById(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM CashReceipt r WHERE r.receiptNumber = :receiptNumber")
    Optional<CashReceipt> lockByReceiptNumber(@Param("receiptNumber") String receiptNumber);
    List<CashReceipt> findAllByOrderByIdDesc();
}
