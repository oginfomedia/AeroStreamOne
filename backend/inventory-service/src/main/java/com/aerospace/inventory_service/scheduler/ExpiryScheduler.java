package com.aerospace.inventory_service.scheduler;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.entity.NcrStatus;
import com.aerospace.inventory_service.entity.NonConformanceReport;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.entity.StockBalance;
import com.aerospace.inventory_service.entity.StockStatus;
import com.aerospace.inventory_service.repository.NcrRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.repository.StockBalanceRepository;
import com.aerospace.inventory_service.service.TransactionService;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class ExpiryScheduler {
    private final StockBalanceRepository balanceRepository;
    private final TransactionService transactionService;
    private final NcrRepository ncrRepository;
    private final PartRepository partRepository;
    private final DocumentSequenceService documentSequenceService;

    @Scheduled(cron = "0 0 2 * * *") //runs every day at 2AM
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public void autoRejectExpiredStock(){
        List<StockBalance> expired = balanceRepository.findAllByExpiryDateBeforeAndStatus(LocalDateTime.now(), StockStatus.APPROVED);

        for(StockBalance balance: expired) {
            log.warn("Auto-rejecting expired batch: {} for partid: {}", balance.getBatchNumber(), balance.getPartId());

            balance.setStatus(StockStatus.REJECTED);
            balanceRepository.save(balance);

            transactionService.logTransaction(
                balance.getPartId(),
                balance.getBatchNumber(),
                "EXPIRY_REJECTION",
                0,
                null,
                "Auto-rejected by scheduler - batch expired on " + balance.getExpiryDate()
                );

            // AS9100 §8.7: expired material is nonconforming and must go through MRB
            // disposition (scrap / re-test & extend / RTV). Without an NCR the REJECTED lot
            // had no disposition path at all.
            try {
                String partName = partRepository.findById(balance.getPartId())
                        .map(Part::getName).orElse("Part #" + balance.getPartId());
                NonConformanceReport ncr = NonConformanceReport.builder()
                        .ncrNumber(documentSequenceService.generate("NCR"))
                        .partId(balance.getPartId())
                        .partName(partName)
                        .batchNumber(balance.getBatchNumber())
                        .poNumber(balance.getPoNumber())
                        .quantity(balance.getQuantity())
                        .reason("Auto-generated: shelf life expired on " + balance.getExpiryDate()
                                + " (location " + balance.getLocation() + "). Disposition required: "
                                + "scrap, or re-test/re-certify and extend.")
                        .status(NcrStatus.OPEN)
                        .createdAt(LocalDateTime.now())
                        .build();
                ncrRepository.save(ncr);
                log.warn("Auto-created NCR {} for expired batch {}", ncr.getNcrNumber(), balance.getBatchNumber());
            } catch (Exception ex) {
                log.error("Failed to create NCR for expired batch {}: {}", balance.getBatchNumber(), ex.getMessage());
            }
        }
        log.info("Expiry Scheduler completed. {} batches auto-rejected.", expired.size());
    }
}
