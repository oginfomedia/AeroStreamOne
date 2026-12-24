package com.aerospace.qa_service.repository;

import com.aerospace.qa_service.entity.GageRrStudy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GageRrStudyRepository extends JpaRepository<GageRrStudy, Long> {
    List<GageRrStudy> findByEquipmentIdOrderByStudyDateDesc(Long equipmentId);
}
