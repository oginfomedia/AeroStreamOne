package com.aerospace.procurement_service.repository;

import com.aerospace.procurement_service.entity.ExportLicence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExportLicenceRepository extends JpaRepository<ExportLicence, Long> {
    boolean existsByLicenceNumberIgnoreCase(String licenceNumber);
    List<ExportLicence> findAllByOrderByExpiryDateAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM ExportLicence e WHERE e.id = :id")
    Optional<ExportLicence> lockById(@Param("id") Long id);
}
