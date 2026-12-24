package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.CustomerCreditMemo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CustomerCreditMemoRepository extends JpaRepository<CustomerCreditMemo, Long> {
    Optional<CustomerCreditMemo> findByCreditMemoNumber(String creditMemoNumber);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CustomerCreditMemo c WHERE c.id = :id")
    Optional<CustomerCreditMemo> lockById(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CustomerCreditMemo c WHERE c.creditMemoNumber = :creditMemoNumber")
    Optional<CustomerCreditMemo> lockByCreditMemoNumber(@Param("creditMemoNumber") String creditMemoNumber);
    List<CustomerCreditMemo> findAllByOrderByIdDesc();
}
