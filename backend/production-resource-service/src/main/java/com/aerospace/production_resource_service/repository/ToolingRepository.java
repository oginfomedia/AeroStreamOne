package com.aerospace.production_resource_service.repository;

import com.aerospace.production_resource_service.entity.Tooling;
import com.aerospace.production_resource_service.entity.ToolingStatus;
import com.aerospace.production_resource_service.entity.ToolingType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ToolingRepository extends JpaRepository<Tooling, Long> {
    List<Tooling> findByStatus(ToolingStatus status);
    List<Tooling> findByToolingType(ToolingType toolingType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Tooling t where t.id = :id")
    Optional<Tooling> findByIdForUpdate(@Param("id") Long id);
}
