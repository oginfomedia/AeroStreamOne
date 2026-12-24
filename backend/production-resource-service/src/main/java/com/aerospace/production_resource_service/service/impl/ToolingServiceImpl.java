package com.aerospace.production_resource_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.production_resource_service.dto.ToolingLifeLogResponseDTO;
import com.aerospace.production_resource_service.dto.ToolingRegrindRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingResponseDTO;
import com.aerospace.production_resource_service.entity.Tooling;
import com.aerospace.production_resource_service.entity.ToolingLifeLog;
import com.aerospace.production_resource_service.entity.ToolingOccupancy;
import com.aerospace.production_resource_service.entity.ToolingStatus;
import com.aerospace.production_resource_service.entity.ToolingType;
import com.aerospace.production_resource_service.exception.ResourceNotFoundException;
import com.aerospace.production_resource_service.repository.ToolingLifeLogRepository;
import com.aerospace.production_resource_service.repository.ToolingRepository;
import com.aerospace.production_resource_service.service.ToolingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ToolingServiceImpl implements ToolingService {

    private final ToolingRepository toolingRepository;
    private final ToolingLifeLogRepository lifeLogRepository;
    private final DocumentSequenceService documentSequenceService;

    @Override
    @Transactional
    public ToolingResponseDTO registerTooling(ToolingRequestDTO dto) {
        if (dto.getMaxShotLimit() != null && dto.getMaxShotLimit() < 1) {
            throw new IllegalArgumentException("maxShotLimit must be at least 1");
        }
        if (dto.getMaxRegrindLimit() != null && dto.getMaxRegrindLimit() < 0) {
            throw new IllegalArgumentException("maxRegrindLimit cannot be negative");
        }
        Tooling tooling = Tooling.builder()
                .toolCode(documentSequenceService.generate("TOOL"))
                .name(dto.getName())
                .toolingType(ToolingType.valueOf(dto.getToolingType()))
                .location(dto.getLocation())
                .maxShotLimit(dto.getMaxShotLimit())
                .maxRegrindLimit(dto.getMaxRegrindLimit())
                .purchaseCost(dto.getPurchaseCost())
                .amortizationUnits(dto.getAmortizationUnits())
                .status(ToolingStatus.ACTIVE)
                .build();

        Tooling saved = toolingRepository.save(tooling);
        log.info("Tooling registered — toolCode: {}, name: {}", saved.getToolCode(), saved.getName());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ToolingResponseDTO updateTooling(Long id, ToolingRequestDTO dto) {
        if (dto.getMaxShotLimit() != null && dto.getMaxShotLimit() < 1) {
            throw new IllegalArgumentException("maxShotLimit must be at least 1");
        }
        if (dto.getMaxRegrindLimit() != null && dto.getMaxRegrindLimit() < 0) {
            throw new IllegalArgumentException("maxRegrindLimit cannot be negative");
        }
        Tooling tooling = findForUpdateOrThrow(id);

        // RETIRED is terminal — a retired tool cannot be brought back to ACTIVE/WORN
        // without a real re-inspection process, which doesn't exist yet. Everything
        // else (name, type, location) can still be edited even while retired, for
        // record-keeping (e.g. fixing a typo in the name).
        if (tooling.getStatus() == ToolingStatus.RETIRED && dto.getStatus() != null
                && !"RETIRED".equals(dto.getStatus())) {
            throw new IllegalStateException(
                    "Tool " + tooling.getToolCode() + " is RETIRED and cannot be reactivated");
        }

        if (dto.getStatus() != null) {
            ToolingStatus target = ToolingStatus.valueOf(dto.getStatus());
            if (tooling.getStatus() == ToolingStatus.WORN && target == ToolingStatus.ACTIVE) {
                throw new IllegalStateException(
                        "Tool " + tooling.getToolCode()
                                + " is WORN and cannot be reactivated by editing — record a Regrind / Resharpen before reactivating.");
            }
            if (target == ToolingStatus.ACTIVE && dto.getMaxShotLimit() != null
                    && tooling.getCurrentShotCount() != null
                    && tooling.getCurrentShotCount() >= dto.getMaxShotLimit()) {
                throw new IllegalStateException(
                        "Tool " + tooling.getToolCode() + " has reached its shot limit (" + dto.getMaxShotLimit()
                                + ") — record a Regrind / Resharpen before reactivating.");
            }
            tooling.setStatus(target);
        }

        tooling.setName(dto.getName());
        tooling.setToolingType(ToolingType.valueOf(dto.getToolingType()));
        tooling.setLocation(dto.getLocation());
        tooling.setMaxShotLimit(dto.getMaxShotLimit());
        tooling.setMaxRegrindLimit(dto.getMaxRegrindLimit());
        tooling.setPurchaseCost(dto.getPurchaseCost());
        tooling.setAmortizationUnits(dto.getAmortizationUnits());
        tooling.setWearPercent(computeWearPercent(
                tooling.getCurrentShotCount() != null ? tooling.getCurrentShotCount() : 0,
                tooling.getMaxShotLimit()));
        if (tooling.getStatus() == ToolingStatus.ACTIVE && tooling.getMaxShotLimit() != null
                && tooling.getCurrentShotCount() != null
                && tooling.getCurrentShotCount() >= tooling.getMaxShotLimit()) {
            tooling.setStatus(ToolingStatus.WORN);
        }

        Tooling saved = toolingRepository.save(tooling);
        log.info("Tooling updated — toolCode: {}", saved.getToolCode());
        return toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ToolingResponseDTO> listTooling(String status, String toolingType) {
        List<Tooling> tools = toolingRepository.findAll();
        if (status != null) {
            ToolingStatus s = ToolingStatus.valueOf(status);
            tools = tools.stream().filter(t -> t.getStatus() == s).toList();
        }
        if (toolingType != null) {
            ToolingType t = ToolingType.valueOf(toolingType);
            tools = tools.stream().filter(x -> x.getToolingType() == t).toList();
        }
        return tools.stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ToolingResponseDTO getToolingById(Long id) {
        return toDTO(findOrThrow(id));
    }

    @Override
    @Transactional
    public void deleteTooling(Long id) {
        Tooling tooling = findOrThrow(id);
        if (tooling.getOccupancy() == ToolingOccupancy.IN_OPERATION) {
            throw new IllegalStateException(
                    "Cannot delete " + tooling.getToolCode() + " — it is currently in use on a production stage");
        }
        toolingRepository.delete(tooling);
        log.info("Tooling deleted — toolCode: {}", tooling.getToolCode());
    }

    @Override
    @Transactional(noRollbackFor = IllegalStateException.class)
    public ToolingResponseDTO occupyTooling(Long id, Long stageLogId) {
        Tooling tooling = findForUpdateOrThrow(id);
        if (tooling.getStatus() != ToolingStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Tool " + tooling.getToolCode() + " is not ACTIVE (current: " + tooling.getStatus() + ")");
        }
        int curShots = tooling.getCurrentShotCount() != null ? tooling.getCurrentShotCount() : 0;
        if (tooling.getMaxShotLimit() != null && curShots >= tooling.getMaxShotLimit()) {
            tooling.setStatus(ToolingStatus.WORN);
            toolingRepository.save(tooling);
            throw new IllegalStateException(
                    "Tool " + tooling.getToolCode() + " has reached its shot limit (" + tooling.getMaxShotLimit()
                            + ") and is now WORN — send for regrind before use");
        }
        if (tooling.getOccupancy() == ToolingOccupancy.IN_OPERATION) {
            throw new IllegalStateException(
                    "Tool " + tooling.getToolCode() + " is currently in use on another operation");
        }

        tooling.setOccupancy(ToolingOccupancy.IN_OPERATION);
        tooling.setCurrentStageLogId(stageLogId);
        Tooling saved = toolingRepository.save(tooling);
        log.info("Tooling occupied — toolCode: {}, stageLogId: {}", saved.getToolCode(), stageLogId);
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ToolingResponseDTO releaseTooling(Long id, Integer shotsUsed) {
        Tooling tooling = findForUpdateOrThrow(id);
        if (tooling.getOccupancy() == ToolingOccupancy.FREE) {
            return toDTO(tooling);
        }
        int delta = (shotsUsed != null && shotsUsed > 0) ? shotsUsed : 0;
        int newShots = (tooling.getCurrentShotCount() != null ? tooling.getCurrentShotCount() : 0) + delta;
        int newCumulative = (tooling.getTotalCumulativeShots() != null ? tooling.getTotalCumulativeShots() : 0) + delta;

        tooling.setOccupancy(ToolingOccupancy.FREE);
        tooling.setCurrentStageLogId(null);
        tooling.setCurrentShotCount(newShots);
        tooling.setTotalCumulativeShots(newCumulative);
        tooling.setWearPercent(computeWearPercent(newShots, tooling.getMaxShotLimit()));
        if (tooling.getMaxShotLimit() != null && newShots >= tooling.getMaxShotLimit()
                && tooling.getStatus() == ToolingStatus.ACTIVE) {
            tooling.setStatus(ToolingStatus.WORN);
            log.warn("[TOOLING] Shot limit reached ({}/{}) — {} automatically marked WORN",
                    newShots, tooling.getMaxShotLimit(), tooling.getToolCode());
        }

        Tooling saved = toolingRepository.save(tooling);
        lifeLogRepository.save(ToolingLifeLog.builder()
                .tooling(saved)
                .eventType("USAGE")
                .shotsAdded(delta)
                .shotsAfter(saved.getCurrentShotCount())
                .regrindCountAfter(saved.getRegrindCount() != null ? saved.getRegrindCount() : 0)
                .remarks("Released from production stage")
                .build());
        log.info("Tooling released — toolCode: {}, shotsAdded: {}, currentShots: {}",
                saved.getToolCode(), delta, saved.getCurrentShotCount());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ToolingResponseDTO forceReleaseTooling(Long id, String performedBy) {
        Tooling tooling = findForUpdateOrThrow(id);
        if (tooling.getOccupancy() == ToolingOccupancy.FREE) {
            return toDTO(tooling);
        }
        tooling.setOccupancy(ToolingOccupancy.FREE);
        tooling.setCurrentStageLogId(null);
        Tooling saved = toolingRepository.save(tooling);
        int shotsAfter = saved.getCurrentShotCount() != null ? saved.getCurrentShotCount() : 0;
        lifeLogRepository.save(ToolingLifeLog.builder()
                .tooling(saved)
                .eventType("FORCE_RELEASE")
                .shotsAdded(0)
                .shotsAfter(shotsAfter)
                .regrindCountAfter(saved.getRegrindCount() != null ? saved.getRegrindCount() : 0)
                .performedBy(performedBy)
                .remarks("Supervisor force-release (no shots recorded)")
                .build());
        log.info("Tooling force-released — toolCode: {}, actor: {}", saved.getToolCode(), performedBy);
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ToolingResponseDTO regrindTooling(Long id, ToolingRegrindRequestDTO dto) {
        Tooling tooling = findForUpdateOrThrow(id);
        if (tooling.getStatus() == ToolingStatus.RETIRED) {
            throw new IllegalStateException("Tool " + tooling.getToolCode() + " is RETIRED and cannot be reground");
        }
        if (tooling.getOccupancy() == ToolingOccupancy.IN_OPERATION) {
            throw new IllegalStateException("Cannot regrind " + tooling.getToolCode() + " while it is IN_OPERATION");
        }

        int currentRegrinds = tooling.getRegrindCount() != null ? tooling.getRegrindCount() : 0;
        String actor = dto != null ? dto.getPerformedBy() : null;
        String note = dto != null ? dto.getRemarks() : null;

        if (tooling.getMaxRegrindLimit() != null && currentRegrinds >= tooling.getMaxRegrindLimit()) {
            tooling.setStatus(ToolingStatus.RETIRED);
            Tooling retired = toolingRepository.save(tooling);
            lifeLogRepository.save(ToolingLifeLog.builder()
                    .tooling(retired)
                    .eventType("RETIRED")
                    .shotsAdded(0)
                    .shotsAfter(retired.getCurrentShotCount() != null ? retired.getCurrentShotCount() : 0)
                    .regrindCountAfter(currentRegrinds)
                    .performedBy(actor)
                    .remarks(note != null && !note.isBlank()
                            ? note
                            : "Max regrind limit (" + tooling.getMaxRegrindLimit() + ") reached — tool retired")
                    .build());
            log.warn("[TOOLING] Max regrind limit reached — {} permanently RETIRED", retired.getToolCode());
            return toDTO(retired);
        }

        tooling.setRegrindCount(currentRegrinds + 1);
        tooling.setCurrentShotCount(0);
        tooling.setWearPercent(0);
        tooling.setStatus(ToolingStatus.ACTIVE);
        Tooling saved = toolingRepository.save(tooling);

        lifeLogRepository.save(ToolingLifeLog.builder()
                .tooling(saved)
                .eventType("REGRIND")
                .shotsAdded(0)
                .shotsAfter(0)
                .regrindCountAfter(saved.getRegrindCount())
                .performedBy(actor)
                .remarks(note != null && !note.isBlank() ? note : "Resharpened / Regrind #" + saved.getRegrindCount())
                .build());
        log.info("[TOOLING] Regrind recorded — toolCode: {}, regrindCount: {}", saved.getToolCode(), saved.getRegrindCount());
        return toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ToolingLifeLogResponseDTO> getLifeLogs(Long id) {
        findOrThrow(id);
        return lifeLogRepository.findByToolingIdOrderByCreatedAtDesc(id).stream()
                .map(l -> ToolingLifeLogResponseDTO.builder()
                        .id(l.getId())
                        .toolingId(l.getTooling().getId())
                        .toolCode(l.getTooling().getToolCode())
                        .eventType(l.getEventType())
                        .shotsAdded(l.getShotsAdded())
                        .shotsAfter(l.getShotsAfter())
                        .regrindCountAfter(l.getRegrindCountAfter())
                        .performedBy(l.getPerformedBy())
                        .remarks(l.getRemarks())
                        .createdAt(l.getCreatedAt())
                        .build())
                .toList();
    }

    private int computeWearPercent(int currentShots, Integer maxShotLimit) {
        if (maxShotLimit == null || maxShotLimit <= 0) return 0;
        return Math.min(100, (int) Math.round((currentShots * 100.0) / maxShotLimit));
    }

    private Tooling findOrThrow(Long id) {
        return toolingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tooling not found with ID: " + id));
    }

    private Tooling findForUpdateOrThrow(Long id) {
        return toolingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tooling not found with ID: " + id));
    }

    private ToolingResponseDTO toDTO(Tooling t) {
        BigDecimal amortPerUnit = null;
        Integer divisor = (t.getAmortizationUnits() != null && t.getAmortizationUnits() > 0)
                ? t.getAmortizationUnits()
                : t.getMaxShotLimit();
        if (t.getPurchaseCost() != null && divisor != null && divisor > 0) {
            amortPerUnit = t.getPurchaseCost().divide(BigDecimal.valueOf(divisor), 4, RoundingMode.HALF_UP);
        }
        return ToolingResponseDTO.builder()
                .id(t.getId())
                .toolCode(t.getToolCode())
                .name(t.getName())
                .toolingType(t.getToolingType().name())
                .location(t.getLocation())
                .status(t.getStatus().name())
                .occupancy(t.getOccupancy().name())
                .currentStageLogId(t.getCurrentStageLogId())
                .maxShotLimit(t.getMaxShotLimit())
                .currentShotCount(t.getCurrentShotCount())
                .totalCumulativeShots(t.getTotalCumulativeShots())
                .regrindCount(t.getRegrindCount())
                .maxRegrindLimit(t.getMaxRegrindLimit())
                .wearPercent(t.getWearPercent())
                .purchaseCost(t.getPurchaseCost())
                .amortizationUnits(t.getAmortizationUnits())
                .amortizationPerUnit(amortPerUnit)
                .version(t.getVersion())
                .createdAt(t.getCreatedAt())
                .updatedAt(t.getUpdatedAt())
                .build();
    }
}
