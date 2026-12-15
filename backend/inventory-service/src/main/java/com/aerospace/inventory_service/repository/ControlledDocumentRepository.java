package com.aerospace.inventory_service.repository;

import com.aerospace.inventory_service.entity.ControlledDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ControlledDocumentRepository extends JpaRepository<ControlledDocument, Long> {
    List<ControlledDocument> findByPartIdOrderByCreatedAtDesc(Long partId);
}