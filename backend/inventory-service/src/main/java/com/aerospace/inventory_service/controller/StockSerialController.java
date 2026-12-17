package com.aerospace.inventory_service.controller;

import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.StockSerialDTO;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.entity.SerialStatus;
import com.aerospace.inventory_service.entity.StockSerial;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.repository.StockSerialRepository;
import com.aerospace.inventory_service.service.LlpPolicyHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class StockSerialController {

    private final StockSerialRepository serialRepository;
    private final PartRepository partRepository;

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{partId}/serials")
    public ResponseEntity<ApiResponse<List<StockSerialDTO>>> getSerialsForPart(
            @PathVariable Long partId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String batchNumber) {
        Part part = partRepository.findById(partId).orElse(null);
        List<StockSerial> list;
        if (batchNumber != null && !batchNumber.isBlank() && status != null && !status.isBlank()) {
            list = serialRepository.findByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                    partId, batchNumber.trim(), SerialStatus.valueOf(status.trim().toUpperCase()));
        } else if (status != null && !status.isBlank()) {
            list = serialRepository.findByPartIdAndStatusOrderByIdAsc(
                    partId, SerialStatus.valueOf(status.trim().toUpperCase()));
        } else {
            list = serialRepository.findByPartIdOrderByIdDesc(partId);
        }
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", list.stream().map(s -> toDTO(s, part)).toList()));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/serials/lookup")
    public ResponseEntity<ApiResponse<List<StockSerialDTO>>> lookupBySerial(
            @RequestParam String serialNumber) {
        List<StockSerial> found = serialRepository
                .findBySerialNumberIgnoreCaseOrderByIdDesc(serialNumber.trim());
        Map<Long, Part> partsById = partRepository.findAllById(
                found.stream().map(StockSerial::getPartId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Part::getId, p -> p));
        List<StockSerialDTO> result = found.stream()
                .map(s -> toDTO(s, partsById.get(s.getPartId())))
                .toList();
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", result));
    }

    private StockSerialDTO toDTO(StockSerial s, Part part) {
        return StockSerialDTO.builder()
                .id(s.getId())
                .partId(s.getPartId())
                .serialNumber(s.getSerialNumber())
                .batchNumber(s.getBatchNumber())
                .heatLotNumber(s.getHeatLotNumber())
                .status(s.getStatus().name())
                .location(s.getLocation())
                .poNumber(s.getPoNumber())
                .grnNumber(s.getGrnNumber())
                .sourceProductionOrderRef(s.getSourceProductionOrderRef())
                .manufacturedAt(s.getManufacturedAt())
                .expiryDate(s.getExpiryDate())
                .issueRecordId(s.getIssueRecordId())
                .issuedToOrderRef(s.getIssuedToOrderRef())
                .issuedAt(s.getIssuedAt())
                .createdAt(s.getCreatedAt())
                .tsnHours(s.getTsnHours())
                .csnCycles(s.getCsnCycles())
                .tsoHours(s.getTsoHours())
                .csoCycles(s.getCsoCycles())
                .lastOverhauledAt(s.getLastOverhauledAt())
                .backToBirthRef(s.getBackToBirthRef())
                .installedOnRef(s.getInstalledOnRef())
                .remainingHours(LlpPolicyHelper.remainingHours(part, s))
                .remainingCycles(LlpPolicyHelper.remainingCycles(part, s))
                .remainingDays(LlpPolicyHelper.remainingDays(part, s))
                .lifeExpired(LlpPolicyHelper.isLifeExpired(part, s))
                .build();
    }
}