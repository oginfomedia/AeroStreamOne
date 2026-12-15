package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.*;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.BomHeaderRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.service.BomService;
import com.aerospace.inventory_service.service.PartAlternateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@RequiredArgsConstructor
public class BomServiceImpl implements BomService {

    private final BomHeaderRepository bomHeaderRepository;
    private final PartRepository partRepository;
    private final PartAlternateService alternateService;

    @Override
    @Transactional
    public BomHeaderResponseDTO saveOrUpdateBom(BomHeaderRequestDTO req) {
        Part parent = partRepository.findById(req.getParentPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Parent part not found: " + req.getParentPartId()));

        BomType type = parseBomType(req.getBomType());
        String rev = (req.getBomRevision() != null && !req.getBomRevision().isBlank())
                ? req.getBomRevision().trim().toUpperCase()
                : (parent.getRevision() != null ? parent.getRevision() : "A");
        BomStatus status = (req.getStatus() != null && !req.getStatus().isBlank())
                ? BomStatus.valueOf(req.getStatus().trim().toUpperCase())
                : BomStatus.ACTIVE;

        BomHeader header = bomHeaderRepository
                .findByParentPartIdAndBomTypeAndBomRevisionIgnoreCase(parent.getId(), type, rev)
                .orElseGet(() -> BomHeader.builder()
                        .parentPartId(parent.getId())
                        .bomType(type)
                        .bomRevision(rev)
                        .build());

        header.setStatus(status);
        header.setEffectiveFrom(req.getEffectiveFrom());
        header.setNotes(req.getNotes());

        // Cycle Detection: स्वतःच स्वतःच्या BOM मध्ये किंवा subassembly loop मध्ये येऊ नये
        Set<Integer> seenLines = new HashSet<>();
        List<BomLine> newLines = new ArrayList<>();
        for (BomLineRequestDTO lineDto : req.getLines()) {
            if (!seenLines.add(lineDto.getLineNumber())) {
                throw new IllegalArgumentException("Duplicate BOM line number: " + lineDto.getLineNumber());
            }
            if (parent.getId().equals(lineDto.getComponentPartId())) {
                throw new IllegalArgumentException("Part cannot contain itself in its BOM.");
            }
            Part comp = partRepository.findById(lineDto.getComponentPartId())
                    .orElseThrow(() -> new ResourceNotFoundException("Component part not found: " + lineDto.getComponentPartId()));

            assertNoCycle(parent.getId(), comp.getId(), type, new HashSet<>());

            BigDecimal scrap = lineDto.getScrapFactorPercent() != null ? lineDto.getScrapFactorPercent() : BigDecimal.ZERO;
            BigDecimal yield = lineDto.getYieldPercent() != null ? lineDto.getYieldPercent() : new BigDecimal("100.00");

            newLines.add(BomLine.builder()
                    .bomHeader(header)
                    .lineNumber(lineDto.getLineNumber())
                    .componentPartId(comp.getId())
                    .quantityPer(lineDto.getQuantityPer())
                    .uom(lineDto.getUom() != null && !lineDto.getUom().isBlank() ? lineDto.getUom() : comp.getUom())
                    .scrapFactorPercent(scrap)
                    .yieldPercent(yield)
                    .phantom(Boolean.TRUE.equals(lineDto.getPhantom()))
                    .referenceDesignator(lineDto.getReferenceDesignator())
                    .notes(lineDto.getNotes())
                    .build());
        }

        header.getLines().clear();
        header.getLines().addAll(newLines);
        return toHeaderDTO(bomHeaderRepository.save(header));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BomHeaderResponseDTO> getBomsForPart(Long parentPartId) {
        return bomHeaderRepository.findByParentPartIdOrderByBomTypeAscBomRevisionDesc(parentPartId)
                .stream().map(this::toHeaderDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BomExplodedNodeDTO> explodeBom(Long parentPartId, String bomType, BigDecimal parentQty, boolean flattenPhantoms) {
        BomType type = parseBomType(bomType);
        BigDecimal rootQty = (parentQty != null && parentQty.compareTo(BigDecimal.ZERO) > 0) ? parentQty : BigDecimal.ONE;

        BomHeader root = resolveActiveBom(parentPartId, type)
                .orElseThrow(() -> new ResourceNotFoundException("No ACTIVE " + type + " found for partId=" + parentPartId));

        return explodeLines(root, type, 1, rootQty, flattenPhantoms, new HashSet<>(Set.of(parentPartId)));
    }

    @Override
    @Transactional
    public BomHeaderResponseDTO cloneEbomToMbom(Long ebomId, String targetRevision) {
        BomHeader source = bomHeaderRepository.findById(ebomId)
                .orElseThrow(() -> new ResourceNotFoundException("BOM not found: " + ebomId));
        if (source.getBomType() != BomType.EBOM) {
            throw new IllegalArgumentException("Only an EBOM can be cloned to MBOM.");
        }
        String rev = (targetRevision != null && !targetRevision.isBlank())
                ? targetRevision.trim().toUpperCase() : source.getBomRevision();

        if (bomHeaderRepository.findByParentPartIdAndBomTypeAndBomRevisionIgnoreCase(
                source.getParentPartId(), BomType.MBOM, rev).isPresent()) {
            throw new IllegalStateException("MBOM revision " + rev + " already exists for this part.");
        }

        BomHeader mbom = BomHeader.builder()
                .parentPartId(source.getParentPartId())
                .bomType(BomType.MBOM)
                .bomRevision(rev)
                .status(BomStatus.DRAFT)
                .notes("Cloned from EBOM rev " + source.getBomRevision())
                .build();

        for (BomLine l : source.getLines()) {
            mbom.getLines().add(BomLine.builder()
                    .bomHeader(mbom)
                    .lineNumber(l.getLineNumber())
                    .componentPartId(l.getComponentPartId())
                    .quantityPer(l.getQuantityPer())
                    .uom(l.getUom())
                    .scrapFactorPercent(l.getScrapFactorPercent())
                    .yieldPercent(l.getYieldPercent())
                    .phantom(l.isPhantom())
                    .referenceDesignator(l.getReferenceDesignator())
                    .notes(l.getNotes())
                    .build());
        }
        return toHeaderDTO(bomHeaderRepository.save(mbom));
    }

    @Override
    @Transactional
    public void deleteBom(Long bomId) {
        BomHeader header = bomHeaderRepository.findById(bomId)
                .orElseThrow(() -> new ResourceNotFoundException("BOM not found: " + bomId));
        bomHeaderRepository.delete(header);
    }

    private List<BomExplodedNodeDTO> explodeLines(BomHeader header, BomType preferredType, int level,
                                                  BigDecimal parentQty, boolean flattenPhantoms, Set<Long> path) {
        List<BomExplodedNodeDTO> result = new ArrayList<>();
        for (BomLine line : header.getLines()) {
            Part comp = partRepository.findById(line.getComponentPartId()).orElse(null);
            // Scrap व Yield नुसार प्रत्यक्ष लागणारी qty: qtyPer * (1 + scrap/100) / (yield/100)
            BigDecimal scrapMultiplier = BigDecimal.ONE.add(
                    line.getScrapFactorPercent().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal yieldDivisor = line.getYieldPercent().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            BigDecimal extendedQty = parentQty.multiply(line.getQuantityPer())
                    .multiply(scrapMultiplier)
                    .divide(yieldDivisor, 4, RoundingMode.HALF_UP);

            Optional<BomHeader> childBom = resolveActiveBom(line.getComponentPartId(), preferredType)
                    .or(() -> preferredType == BomType.MBOM ? resolveActiveBom(line.getComponentPartId(), BomType.EBOM) : Optional.empty());

            List<BomExplodedNodeDTO> children = List.of();
            if (childBom.isPresent() && !path.contains(line.getComponentPartId())) {
                Set<Long> nextPath = new HashSet<>(path);
                nextPath.add(line.getComponentPartId());
                children = explodeLines(childBom.get(), preferredType, level + 1, extendedQty, flattenPhantoms, nextPath);
            }

            if (flattenPhantoms && line.isPhantom() && !children.isEmpty()) {
                // Phantom assembly ला skip करून तिचे खरे child parts थेट या पातळीवर आणा
                result.addAll(children);
                continue;
            }

            result.add(BomExplodedNodeDTO.builder()
                    .level(level)
                    .partId(line.getComponentPartId())
                    .skuCode(comp != null ? comp.getSkuCode() : null)
                    .partName(comp != null ? comp.getName() : null)
                    .revision(comp != null ? comp.getRevision() : null)
                    .procurementType(comp != null && comp.getProcurementType() != null ? comp.getProcurementType().name() : null)
                    .uom(line.getUom())
                    .quantityPer(line.getQuantityPer())
                    .scrapFactorPercent(line.getScrapFactorPercent())
                    .yieldPercent(line.getYieldPercent())
                    .extendedQuantity(extendedQty)
                    .phantom(line.isPhantom())
                    .referenceDesignator(line.getReferenceDesignator())
                    .alternates(alternateService.getAlternates(line.getComponentPartId()))
                    .children(children)
                    .build());
        }
        return result;
    }

    private Optional<BomHeader> resolveActiveBom(Long partId, BomType type) {
        return bomHeaderRepository.findFirstByParentPartIdAndBomTypeAndStatusOrderByBomRevisionDesc(
                partId, type, BomStatus.ACTIVE);
    }

    private void assertNoCycle(Long rootParentId, Long candidateCompId, BomType type, Set<Long> visited) {
        if (!visited.add(candidateCompId)) return;
        resolveActiveBom(candidateCompId, type).ifPresent(bom -> {
            for (BomLine l : bom.getLines()) {
                if (rootParentId.equals(l.getComponentPartId())) {
                    throw new IllegalArgumentException(
                            "Circular BOM reference detected involving partId=" + rootParentId);
                }
                assertNoCycle(rootParentId, l.getComponentPartId(), type, visited);
            }
        });
    }

    private BomType parseBomType(String raw) {
        if (raw == null || raw.isBlank()) return BomType.EBOM;
        return BomType.valueOf(raw.trim().toUpperCase());
    }

    private BomHeaderResponseDTO toHeaderDTO(BomHeader h) {
        Part parent = partRepository.findById(h.getParentPartId()).orElse(null);
        List<BomLineResponseDTO> lineDTOs = h.getLines().stream().map(l -> {
            Part c = partRepository.findById(l.getComponentPartId()).orElse(null);
            return BomLineResponseDTO.builder()
                    .id(l.getId())
                    .lineNumber(l.getLineNumber())
                    .componentPartId(l.getComponentPartId())
                    .componentSkuCode(c != null ? c.getSkuCode() : null)
                    .componentName(c != null ? c.getName() : null)
                    .componentRevision(c != null ? c.getRevision() : null)
                    .procurementType(c != null && c.getProcurementType() != null ? c.getProcurementType().name() : null)
                    .quantityPer(l.getQuantityPer())
                    .uom(l.getUom())
                    .scrapFactorPercent(l.getScrapFactorPercent())
                    .yieldPercent(l.getYieldPercent())
                    .phantom(l.isPhantom())
                    .referenceDesignator(l.getReferenceDesignator())
                    .notes(l.getNotes())
                    .build();
        }).toList();

        return BomHeaderResponseDTO.builder()
                .id(h.getId())
                .parentPartId(h.getParentPartId())
                .parentSkuCode(parent != null ? parent.getSkuCode() : null)
                .parentPartName(parent != null ? parent.getName() : null)
                .bomType(h.getBomType().name())
                .bomRevision(h.getBomRevision())
                .status(h.getStatus().name())
                .effectiveFrom(h.getEffectiveFrom())
                .notes(h.getNotes())
                .lines(lineDTOs)
                .createdAt(h.getCreatedAt())
                .updatedAt(h.getUpdatedAt())
                .createdBy(h.getCreatedBy())
                .build();
    }
}