package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.PartAlternateRequestDTO;
import com.aerospace.inventory_service.dto.PartAlternateResponseDTO;

import java.util.List;

public interface PartAlternateService {
    List<PartAlternateResponseDTO> getAlternates(Long partId);
    PartAlternateResponseDTO addAlternate(Long partId, PartAlternateRequestDTO request);
    void removeAlternate(Long partId, Long alternatePartId);
}