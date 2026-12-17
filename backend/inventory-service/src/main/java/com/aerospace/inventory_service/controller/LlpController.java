package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.ComponentHistoryCardDTO;
import com.aerospace.inventory_service.dto.LlpOverhaulRequestDTO;
import com.aerospace.inventory_service.dto.LlpUsageRequestDTO;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.LlpUsageLogRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.repository.StockSerialRepository;
import com.aerospace.inventory_service.service.LlpPolicyHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/serials")
@RequiredArgsConstructor
public class LlpController {

    private final StockSerialRepository serialRepository;
    private final PartRepository partRepository;
    private final LlpUsageLogRepository logRepository;

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{serialId}/history-card")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<ComponentHistoryCardDTO>> getHistoryCard(@PathVariable Long serialId) {
        StockSerial serial = serialRepository.findById(serialId)
                .orElseThrow(() -> new ResourceNotFoundException("Serial not found: " + serialId));
        Part part = partRepository.findById(serial.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + serial.getPartId()));
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", buildCard(part, serial)));
    }

    @Audited(action = "LLP_USAGE", entityType = "StockSerial")
    @PreAuthorize("hasAnyRole('STORE_KEEPER','PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{serialId}/record-usage")
    @Transactional
    public ResponseEntity<ApiResponse<ComponentHistoryCardDTO>> recordUsage(
            @PathVariable Long serialId, @RequestBody LlpUsageRequestDTO req) {
        StockSerial serial = serialRepository.findById(serialId)
                .orElseThrow(() -> new ResourceNotFoundException("Serial not found: " + serialId));
        Part part = partRepository.findById(serial.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + serial.getPartId()));

        BigDecimal hDelta = req.getHoursDelta() != null ? req.getHoursDelta() : BigDecimal.ZERO;
        int cDelta = req.getCyclesDelta() != null ? req.getCyclesDelta() : 0;
        if (hDelta.compareTo(BigDecimal.ZERO) < 0 || cDelta < 0) {
            throw new IllegalArgumentException("Hours and cycles deltas cannot be negative.");
        }
        if (hDelta.compareTo(BigDecimal.ZERO) == 0 && cDelta == 0) {
            throw new IllegalArgumentException("Enter hours and/or cycles to record.");
        }

        BigDecimal curTsn = serial.getTsnHours() != null ? serial.getTsnHours() : BigDecimal.ZERO;
        int curCsn = serial.getCsnCycles() != null ? serial.getCsnCycles() : 0;
        BigDecimal curTso = serial.getTsoHours() != null ? serial.getTsoHours() : BigDecimal.ZERO;
        int curCso = serial.getCsoCycles() != null ? serial.getCsoCycles() : 0;

        serial.setTsnHours(curTsn.add(hDelta));
        serial.setCsnCycles(curCsn + cDelta);
        serial.setTsoHours(curTso.add(hDelta));
        serial.setCsoCycles(curCso + cDelta);
        if (req.getInstalledOnRef() != null && !req.getInstalledOnRef().isBlank()) {
            serial.setInstalledOnRef(req.getInstalledOnRef().trim());
        }
        serialRepository.save(serial);

        logRepository.save(LlpUsageLog.builder()
                .stockSerialId(serial.getId())
                .partId(part.getId())
                .serialNumber(serial.getSerialNumber())
                .eventType(LlpEventType.USAGE)
                .hoursDelta(hDelta)
                .cyclesDelta(cDelta)
                .tsnAfter(serial.getTsnHours())
                .csnAfter(serial.getCsnCycles())
                .tsoAfter(serial.getTsoHours())
                .csoAfter(serial.getCsoCycles())
                .referenceDoc(req.getReferenceDoc())
                .remarks(req.getRemarks())
                .recordedBy(currentActor())
                .build());

        return ResponseEntity.ok(new ApiResponse<>("USAGE_RECORDED", buildCard(part, serial)));
    }

    @Audited(action = "LLP_OVERHAUL", entityType = "StockSerial")
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{serialId}/overhaul")
    @Transactional
    public ResponseEntity<ApiResponse<ComponentHistoryCardDTO>> recordOverhaul(
            @PathVariable Long serialId, @RequestBody(required = false) LlpOverhaulRequestDTO req) {
        StockSerial serial = serialRepository.findById(serialId)
                .orElseThrow(() -> new ResourceNotFoundException("Serial not found: " + serialId));
        Part part = partRepository.findById(serial.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + serial.getPartId()));

        // Overhaul resets TSO & CSO to zero, while TSN & CSN remain cumulative from birth.
        serial.setTsoHours(BigDecimal.ZERO);
        serial.setCsoCycles(0);
        serial.setLastOverhauledAt(LocalDateTime.now());
        if (req != null && req.getBackToBirthRef() != null && !req.getBackToBirthRef().isBlank()) {
            serial.setBackToBirthRef(req.getBackToBirthRef().trim());
        }
        serialRepository.save(serial);

        logRepository.save(LlpUsageLog.builder()
                .stockSerialId(serial.getId())
                .partId(part.getId())
                .serialNumber(serial.getSerialNumber())
                .eventType(LlpEventType.OVERHAUL)
                .hoursDelta(BigDecimal.ZERO)
                .cyclesDelta(0)
                .tsnAfter(serial.getTsnHours() != null ? serial.getTsnHours() : BigDecimal.ZERO)
                .csnAfter(serial.getCsnCycles() != null ? serial.getCsnCycles() : 0)
                .tsoAfter(BigDecimal.ZERO)
                .csoAfter(0)
                .referenceDoc(req != null ? req.getReferenceDoc() : null)
                .remarks(req != null ? req.getRemarks() : "Overhaul completed — TSO/CSO reset")
                .recordedBy(currentActor())
                .build());

        return ResponseEntity.ok(new ApiResponse<>("OVERHAUL_RECORDED", buildCard(part, serial)));
    }

    private ComponentHistoryCardDTO buildCard(Part part, StockSerial s) {
        List<ComponentHistoryCardDTO.LlpUsageLogDTO> logs = logRepository
                .findByStockSerialIdOrderByRecordedAtDescIdDesc(s.getId())
                .stream()
                .map(l -> ComponentHistoryCardDTO.LlpUsageLogDTO.builder()
                        .id(l.getId())
                        .eventType(l.getEventType().name())
                        .hoursDelta(l.getHoursDelta())
                        .cyclesDelta(l.getCyclesDelta())
                        .tsnAfter(l.getTsnAfter())
                        .csnAfter(l.getCsnAfter())
                        .tsoAfter(l.getTsoAfter())
                        .csoAfter(l.getCsoAfter())
                        .referenceDoc(l.getReferenceDoc())
                        .remarks(l.getRemarks())
                        .recordedBy(l.getRecordedBy())
                        .recordedAt(l.getRecordedAt())
                        .build())
                .toList();

        return ComponentHistoryCardDTO.builder()
                .serialId(s.getId())
                .partId(part.getId())
                .skuCode(part.getSkuCode())
                .partName(part.getName())
                .partRevision(part.getRevision())
                .serialNumber(s.getSerialNumber())
                .batchNumber(s.getBatchNumber())
                .heatLotNumber(s.getHeatLotNumber())
                .poNumber(s.getPoNumber())
                .grnNumber(s.getGrnNumber())
                .sourceProductionOrderRef(s.getSourceProductionOrderRef())
                .status(s.getStatus().name())
                .location(s.getLocation())
                .lifeLimited(part.isLifeLimited())
                .lifeLimitHours(part.getLifeLimitHours())
                .lifeLimitCycles(part.getLifeLimitCycles())
                .lifeLimitDays(part.getLifeLimitDays())
                .tsnHours(s.getTsnHours())
                .csnCycles(s.getCsnCycles())
                .tsoHours(s.getTsoHours())
                .csoCycles(s.getCsoCycles())
                .remainingHours(LlpPolicyHelper.remainingHours(part, s))
                .remainingCycles(LlpPolicyHelper.remainingCycles(part, s))
                .remainingDays(LlpPolicyHelper.remainingDays(part, s))
                .lifeExpired(LlpPolicyHelper.isLifeExpired(part, s))
                .manufacturedAt(s.getManufacturedAt())
                .lastOverhauledAt(s.getLastOverhauledAt())
                .backToBirthRef(s.getBackToBirthRef())
                .installedOnRef(s.getInstalledOnRef())
                .issuedToOrderRef(s.getIssuedToOrderRef())
                .issuedAt(s.getIssuedAt())
                .logs(logs)
                .build();
    }

    private String currentActor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() ? auth.getName() : "system";
    }
}