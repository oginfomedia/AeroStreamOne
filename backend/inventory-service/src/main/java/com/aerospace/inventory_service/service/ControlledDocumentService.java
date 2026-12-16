package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.ControlledDocumentResponseDTO;
import com.aerospace.inventory_service.entity.ControlledDocument;
import com.aerospace.inventory_service.security.Signer;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface ControlledDocumentService {
    ControlledDocumentResponseDTO upload(Long partId, String partRevision, String docType,
                                         String title, String docRevision, MultipartFile file, Signer actor);
    List<ControlledDocumentResponseDTO> listByPart(Long partId);
    ControlledDocumentResponseDTO release(Long docId, Signer approver);
    ControlledDocument getForDownload(Long docId);
    void deleteDraft(Long docId);
    List<ControlledDocumentResponseDTO> listPendingRelease();
    long countPendingRelease();
}