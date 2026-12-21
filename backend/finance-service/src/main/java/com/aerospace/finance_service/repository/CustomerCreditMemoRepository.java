package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.CustomerCreditMemo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerCreditMemoRepository extends JpaRepository<CustomerCreditMemo, Long> {
    Optional<CustomerCreditMemo> findByCreditMemoNumber(String creditMemoNumber);
    List<CustomerCreditMemo> findAllByOrderByIdDesc();
}
