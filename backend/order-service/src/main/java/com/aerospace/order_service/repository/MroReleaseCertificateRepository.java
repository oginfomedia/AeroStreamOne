package com.aerospace.order_service.repository;

import com.aerospace.order_service.entity.MroReleaseCertificate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MroReleaseCertificateRepository extends JpaRepository<MroReleaseCertificate, Long> {
    List<MroReleaseCertificate> findAllByOrderByIssuedAtDesc();
    List<MroReleaseCertificate> findByAircraft_IdOrderByIssuedAtDesc(Long aircraftId);
}
