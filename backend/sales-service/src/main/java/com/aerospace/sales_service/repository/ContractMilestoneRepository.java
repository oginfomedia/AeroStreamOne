package com.aerospace.sales_service.repository;

import com.aerospace.sales_service.entity.ContractMilestone;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ContractMilestoneRepository extends JpaRepository<ContractMilestone, Long> {

    /** Row lock so two concurrent bill requests cannot both see an unbilled milestone. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM ContractMilestone m WHERE m.id = :id")
    Optional<ContractMilestone> lockById(@Param("id") Long id);
}
