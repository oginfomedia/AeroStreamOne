package com.aerospace.sales_service.repository;

import com.aerospace.sales_service.entity.ProgramContract;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProgramContractRepository extends JpaRepository<ProgramContract, Long> {
    Optional<ProgramContract> findByContractNumber(String contractNumber);
    boolean existsByContractNumberIgnoreCase(String contractNumber);
    List<ProgramContract> findAllByOrderByIdDesc();

    /** Row lock used to serialise child-line changes (e.g. CLIN numbering) on one contract. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ProgramContract c WHERE c.id = :id")
    Optional<ProgramContract> lockById(@Param("id") Long id);
}
