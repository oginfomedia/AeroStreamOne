package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.BomExplodedNodeDTO;
import com.aerospace.inventory_service.dto.BomHeaderRequestDTO;
import com.aerospace.inventory_service.dto.BomHeaderResponseDTO;

import java.math.BigDecimal;
import java.util.List;

public interface BomService {
    BomHeaderResponseDTO saveOrUpdateBom(BomHeaderRequestDTO request);
    List<BomHeaderResponseDTO> getBomsForPart(Long parentPartId);
    List<BomExplodedNodeDTO> explodeBom(Long parentPartId, String bomType, BigDecimal parentQty, boolean flattenPhantoms);
    BomHeaderResponseDTO cloneEbomToMbom(Long ebomId, String targetRevision);
    void deleteBom(Long bomId);
}