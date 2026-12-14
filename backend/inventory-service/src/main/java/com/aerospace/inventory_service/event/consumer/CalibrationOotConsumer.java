package com.aerospace.inventory_service.event.consumer;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.entity.NcrStatus;
import com.aerospace.inventory_service.entity.NonConformanceReport;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.entity.StockBalance;
import com.aerospace.inventory_service.entity.StockStatus;
import com.aerospace.inventory_service.event.CalibrationOotEvent;
import com.aerospace.inventory_service.event.KafkaTopics;
import com.aerospace.inventory_service.repository.NcrRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.repository.StockBalanceRepository;
import com.aerospace.inventory_service.service.TransactionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

// AS9100 §7.1.5.2 — a gauge failed calibration in qa-service. Every lot it measured since its
// last good calibration is suspect. Any of that lot still sitting APPROVED (available) is moved
// to REJECTED and an NCR is opened, so it cannot be issued or shipped until MRB dispositions it
// (REWORK = re-inspect with a good gauge, USE_AS_IS under concession, or SCRAP / RTV).
// Units already RESERVED / issued / shipped are named in the NCR text for containment follow-up.
@Component
@Slf4j
@RequiredArgsConstructor
public class CalibrationOotConsumer {

    private final StockBalanceRepository balanceRepository;
    private final NcrRepository ncrRepository;
    private final PartRepository partRepository;
    private final DocumentSequenceService documentSequenceService;
    private final TransactionService transactionService;

    @KafkaListener(
        topics = KafkaTopics.CALIBRATION_OOT,
        containerFactory = "calibrationOotKafkaListenerContainerFactory"
    )
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public void onOutOfTolerance(@Payload CalibrationOotEvent event) {
        if (event == null || event.getAffectedLots() == null) return;
        String tag = "[OOT " + event.getAssetTag() + " cal#" + event.getFailedCalibrationId() + "]";
        for (CalibrationOotEvent.AffectedLot lot : event.getAffectedLots()) {
            if (lot.getPartId() == null || lot.getBatchNumber() == null) continue;
            // Dedup against Kafka redelivery: one OOT NCR per (failed calibration, lot).
            if (ncrRepository.existsByPartIdAndBatchNumberAndReasonStartingWith(
                    lot.getPartId(), lot.getBatchNumber(), tag)) {
                continue;
            }
            quarantineLot(event, lot, tag);
        }
    }

    private void quarantineLot(CalibrationOotEvent event, CalibrationOotEvent.AffectedLot lot, String tag) {
        List<StockBalance> approved = balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                lot.getPartId(), lot.getBatchNumber(), StockStatus.APPROVED);
        int held = 0;
        for (StockBalance unlocked : approved) {
            StockBalance row = balanceRepository.lockById(unlocked.getId()).orElse(null);
            if (row == null || row.getQuantity() == null || row.getQuantity() <= 0) continue;
            int qty = row.getQuantity();
            row.setQuantity(0);
            balanceRepository.save(row);
            StockBalance rejected = balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                            lot.getPartId(), lot.getBatchNumber(), StockStatus.REJECTED).stream()
                    .filter(b -> Objects.equals(b.getLocation(), row.getLocation()))
                    .findFirst()
                    .orElseGet(() -> StockBalance.builder()
                            .partId(row.getPartId()).batchNumber(row.getBatchNumber())
                            .status(StockStatus.REJECTED).quantity(0)
                            .location(row.getLocation()).expiryDate(row.getExpiryDate())
                            .manufacturedAt(row.getManufacturedAt()).poNumber(row.getPoNumber())
                            .build());
            rejected.setQuantity(rejected.getQuantity() + qty);
            balanceRepository.save(rejected);
            held += qty;
        }
        int reserved = balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                        lot.getPartId(), lot.getBatchNumber(), StockStatus.RESERVED).stream()
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0).sum();

        String partName = lot.getPartName() != null ? lot.getPartName()
                : partRepository.findById(lot.getPartId()).map(Part::getName).orElse("Part #" + lot.getPartId());
        String poNumber = approved.stream().map(StockBalance::getPoNumber)
                .filter(p -> p != null && !p.isBlank()).findFirst().orElse(null);

        String reason = tag + " Gauge " + event.getAssetTag()
                + (event.getEquipmentName() != null ? " (" + event.getEquipmentName() + ")" : "")
                + " failed calibration on " + event.getFailedCalibratedAt()
                + "; lot was measured with it (" + lot.getSourceRef() + ")."
                + " Quarantined " + held + " available unit(s)."
                + (reserved > 0 ? " " + reserved + " unit(s) are RESERVED for work orders — contain them." : "")
                + " Check issued / shipped units of this lot for customer notification.";

        NonConformanceReport ncr = NonConformanceReport.builder()
                .ncrNumber(documentSequenceService.generate("NCR"))
                .partId(lot.getPartId())
                .partName(partName)
                .batchNumber(lot.getBatchNumber())
                .poNumber(poNumber)
                .quantity(held)
                .reason(reason.length() > 1000 ? reason.substring(0, 1000) : reason)
                .status(NcrStatus.OPEN)
                .build();
        ncrRepository.save(ncr);

        if (held > 0) {
            transactionService.logTransaction(lot.getPartId(), lot.getBatchNumber(), "OOT_QUARANTINE", 0,
                    ncr.getNcrNumber(), "Moved " + held + " APPROVED -> REJECTED: gauge "
                            + event.getAssetTag() + " out of tolerance");
        }
        log.warn("[OOT] NCR {} opened for part {} batch {} — {} unit(s) quarantined",
                ncr.getNcrNumber(), lot.getPartId(), lot.getBatchNumber(), held);
    }
}
