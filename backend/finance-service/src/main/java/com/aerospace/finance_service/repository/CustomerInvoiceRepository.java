package com.aerospace.finance_service.repository;

import com.aerospace.finance_service.entity.CustomerInvoice;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CustomerInvoiceRepository extends JpaRepository<CustomerInvoice, Long> {
    Optional<CustomerInvoice> findByInvoiceNumber(String invoiceNumber);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM CustomerInvoice i WHERE i.id = :id")
    Optional<CustomerInvoice> lockById(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM CustomerInvoice i WHERE i.invoiceNumber = :invoiceNumber")
    Optional<CustomerInvoice> lockByInvoiceNumber(@Param("invoiceNumber") String invoiceNumber);
    Optional<CustomerInvoice> findByDispatchNumber(String dispatchNumber);
    List<CustomerInvoice> findAllByOrderByIdDesc();
    List<CustomerInvoice> findByCustomer_IdOrderByIdDesc(Long customerId);
}
