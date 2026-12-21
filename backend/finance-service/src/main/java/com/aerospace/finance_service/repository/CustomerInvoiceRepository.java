package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.CustomerInvoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerInvoiceRepository extends JpaRepository<CustomerInvoice, Long> {
    Optional<CustomerInvoice> findByInvoiceNumber(String invoiceNumber);
    Optional<CustomerInvoice> findByDispatchNumber(String dispatchNumber);
    List<CustomerInvoice> findAllByOrderByIdDesc();
    List<CustomerInvoice> findByCustomer_IdOrderByIdDesc(Long customerId);
}
