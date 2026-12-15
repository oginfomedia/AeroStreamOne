package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.PartAlternateRequestDTO;
import com.aerospace.inventory_service.dto.PartAlternateResponseDTO;
import com.aerospace.inventory_service.entity.AlternateType;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.entity.PartAlternate;
import com.aerospace.inventory_service.exception.DuplicateResourceException;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.PartAlternateRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.service.PartAlternateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PartAlternateServiceImpl implements PartAlternateService {

    private final PartAlternateRepository alternateRepository;
    private final PartRepository partRepository;

    @Override
    public List<PartAlternateResponseDTO> getAlternates(Long partId) {
        if (!partRepository.existsById(partId)) {
            throw new ResourceNotFoundException("Part not found: " + partId);
        }
        return alternateRepository.findByPartIdAndActiveTrueOrderByPriorityAsc(partId).stream()
                .map(this::toDTO)
                .toList();
    }

    @Override
    @Transactional
    public PartAlternateResponseDTO addAlternate(Long partId, PartAlternateRequestDTO req) {
        if (partId.equals(req.getAlternatePartId())) {
            throw new IllegalArgumentException("A part cannot be an alternate to itself.");
        }
        if (!partRepository.existsById(partId)) {
            throw new ResourceNotFoundException("Primary part not found: " + partId);
        }
        Part altPart = partRepository.findById(req.getAlternatePartId())
                .orElseThrow(() -> new ResourceNotFoundException("Alternate part not found: " + req.getAlternatePartId()));
        if ("INACTIVE".equalsIgnoreCase(altPart.getStatus())) {
            throw new IllegalArgumentException("Inactive part cannot be linked as an alternate.");
        }
        if (alternateRepository.findByPartIdAndAlternatePartId(partId, req.getAlternatePartId()).isPresent()) {
            throw new DuplicateResourceException("This alternate part is already linked.");
        }

        AlternateType type = AlternateType.SUBSTITUTE;
        if (req.getAlternateType() != null && !req.getAlternateType().isBlank()) {
            type = AlternateType.valueOf(req.getAlternateType().trim().toUpperCase());
        }

        PartAlternate saved = alternateRepository.save(PartAlternate.builder()
                .partId(partId)
                .alternatePartId(req.getAlternatePartId())
                .alternateType(type)
                .priority(req.getPriority() != null ? req.getPriority() : 1)
                .approvalRef(req.getApprovalRef())
                .notes(req.getNotes())
                .active(true)
                .build());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public void removeAlternate(Long partId, Long alternatePartId) {
        alternateRepository.deleteByPartIdAndAlternatePartId(partId, alternatePartId);
    }

    private PartAlternateResponseDTO toDTO(PartAlternate pa) {
        Part alt = partRepository.findById(pa.getAlternatePartId()).orElse(null);
        return PartAlternateResponseDTO.builder()
                .id(pa.getId())
                .partId(pa.getPartId())
                .alternatePartId(pa.getAlternatePartId())
                .alternateSkuCode(alt != null ? alt.getSkuCode() : null)
                .alternatePartName(alt != null ? alt.getName() : null)
                .alternateRevision(alt != null ? alt.getRevision() : null)
                .alternateType(pa.getAlternateType().name())
                .priority(pa.getPriority())
                .approvalRef(pa.getApprovalRef())
                .notes(pa.getNotes())
                .active(pa.isActive())
                .createdAt(pa.getCreatedAt())
                .createdBy(pa.getCreatedBy())
                .build();
    }
}