package com.aerospace.sales_service.repository;

import com.aerospace.sales_service.entity.ProgramContract;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProgramContractRepository extends JpaRepository<ProgramContract, Long> {
    Optional<ProgramContract> findByContractNumber(String contractNumber);
    boolean existsByContractNumberIgnoreCase(String contractNumber);
    List<ProgramContract> findAllByOrderByIdDesc();
}
