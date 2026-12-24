package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.AuditFindingRequestDTO;
import com.aerospace.inventory_service.dto.AuditFindingResponseDTO;
import com.aerospace.inventory_service.dto.CapaOpenRequest;
import com.aerospace.inventory_service.dto.QualityAuditRequestDTO;
import com.aerospace.inventory_service.dto.QualityAuditResponseDTO;

import java.util.List;

public interface QualityAuditService {
    QualityAuditResponseDTO createAudit(QualityAuditRequestDTO dto, String createdBy);
    List<QualityAuditResponseDTO> listAudits(String auditType, String status);
    QualityAuditResponseDTO getAudit(Long id);
    QualityAuditResponseDTO updateAuditStatus(Long id, String status, String summaryNotes);
    AuditFindingResponseDTO addFinding(Long auditId, AuditFindingRequestDTO dto);
    AuditFindingResponseDTO raiseCapaFromFinding(Long findingId, CapaOpenRequest request, String createdBy);
    AuditFindingResponseDTO verifyCloseFinding(Long findingId, String verificationNotes, String verifiedBy);
}
