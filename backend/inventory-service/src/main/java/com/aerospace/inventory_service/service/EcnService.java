package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.*;
import com.aerospace.inventory_service.security.Signer;

import java.util.List;

public interface EcnService {
    EcnResponseDTO createEco(EcnCreateRequestDTO request, Signer creator);
    List<EcnResponseDTO> listAll();
    List<EcnResponseDTO> listByPart(Long partId);
    EcnResponseDTO analyzeImpact(Long ecoId);
    EcnResponseDTO submitForApproval(Long ecoId, Signer actor);
    EcnResponseDTO approveEngineering(Long ecoId, EcnApprovalRequestDTO req, Signer signer);
    EcnResponseDTO approveQa(Long ecoId, EcnApprovalRequestDTO req, Signer signer);
    EcnResponseDTO approveCustomerMrb(Long ecoId, EcnApprovalRequestDTO req, Signer signer);
    EcnResponseDTO reject(Long ecoId, EcnApprovalRequestDTO req, Signer signer);
    EcnResponseDTO cutOver(Long ecoId, Signer actor);
    EcnResponseDTO cancel(Long ecoId, EcnApprovalRequestDTO req, Signer actor);
}