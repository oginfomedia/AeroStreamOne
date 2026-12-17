package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.BatchOutTimeDTO;
import com.aerospace.inventory_service.dto.OutTimeActionRequestDTO;
import com.aerospace.inventory_service.dto.OutTimeRetestRequestDTO;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.BatchOutTimeRepository;
import com.aerospace.inventory_service.repository.OutTimeLogRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.inventory_service.repository.StockBalanceRepository;
import com.aerospace.inventory_service.service.OutTimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OutTimeServiceImpl implements OutTimeService {

    private final BatchOutTimeRepository outTimeRepository;
    private final OutTimeLogRepository logRepository;
    private final PartRepository partRepository;
    private final StockBalanceRepository balanceRepository;

    @Override
    @Transactional
    public void initializeForBatch(Part part, String batchNumber) {
        if (part == null || !part.isOutTimeTracked()) return;
        if (outTimeRepository.findByPartIdAndBatchNumber(part.getId(), batchNumber).isPresent()) return;

        BatchOutTime created = outTimeRepository.save(BatchOutTime.builder()
                .partId(part.getId())
                .batchNumber(batchNumber)
                .outTimeState(OutTimeState.IN_FREEZER)
                .accumulatedOutMinutes(0)
                .extendedOutMinutes(0)
                .build());

        int maxMins = part.getMaxOutTimeMinutes() != null ? part.getMaxOutTimeMinutes() : 0;
        logRepository.save(OutTimeLog.builder()
                .batchOutTimeId(created.getId())
                .partId(part.getId())
                .batchNumber(batchNumber)
                .actionType(OutTimeActionType.RECEIPT_FROZEN)
                .minutesDelta(0)
                .totalAfterMinutes(0)
                .remainingAfterMinutes(maxMins)
                .remarks("Batch received into controlled cold storage")
                .actorUsername(currentActor())
                .build());
    }

    @Override
    public Map<String, BatchOutTimeDTO> getSnapshotMapForPart(Part part) {
        if (part == null || !part.isOutTimeTracked()) return Map.of();
        return outTimeRepository.findByPartIdOrderByIdDesc(part.getId()).stream()
                .collect(Collectors.toMap(
                        BatchOutTime::getBatchNumber,
                        rec -> toDTO(part, rec, false),
                        (a, b) -> a));
    }

    @Override
    public boolean isOutTimeExpired(Part part, String batchNumber) {
        if (part == null || !part.isOutTimeTracked() || batchNumber == null) return false;
        BatchOutTime rec = outTimeRepository.findByPartIdAndBatchNumber(part.getId(), batchNumber).orElse(null);
        if (rec == null) return false;
        return computeSnapshot(part, rec).outTimeExpired();
    }

    @Override
    public void assertWithinOutTime(Part part, String batchNumber) {
        if (part == null || !part.isOutTimeTracked() || batchNumber == null) return;
        BatchOutTime rec = outTimeRepository.findByPartIdAndBatchNumber(part.getId(), batchNumber).orElse(null);
        if (rec == null) return;
        Snapshot snap = computeSnapshot(part, rec);
        if (snap.outTimeExpired()) {
            throw new IllegalStateException("Out-Time Hard Stop: Batch '" + batchNumber + "' (" + part.getSkuCode()
                    + ") has accumulated " + snap.totalOutMinutes() + " min of room-temperature exposure "
                    + "(limit " + snap.effectiveLimit() + " min). Return/Scrap or log a QA Re-Test Extension.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<BatchOutTimeDTO> listPartOutTimes(Long partId) {
        Part part = partRepository.findById(partId)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + partId));
        return outTimeRepository.findByPartIdOrderByIdDesc(partId).stream()
                .map(rec -> toDTO(part, rec, true))
                .toList();
    }

    @Override
    @Transactional
    public BatchOutTimeDTO checkOut(Long partId, String batchNumber, OutTimeActionRequestDTO req) {
        Part part = requireOutTimePart(partId);
        ensureBatchExists(partId, batchNumber);
        BatchOutTime rec = outTimeRepository.findByPartIdAndBatchNumber(partId, batchNumber)
                .orElseGet(() -> {
                    initializeForBatch(part, batchNumber);
                    return outTimeRepository.findByPartIdAndBatchNumber(partId, batchNumber).orElseThrow();
                });

        if (rec.getOutTimeState() == OutTimeState.THAWED_OUT) {
            throw new IllegalStateException("Batch " + batchNumber + " is already checked out of the freezer.");
        }
        Snapshot snap = computeSnapshot(part, rec);
        if (snap.outTimeExpired()) {
            rec.setOutTimeState(OutTimeState.EXPIRED_OUT_TIME);
            outTimeRepository.save(rec);
            throw new IllegalStateException("Out-Time Hard Stop: Batch " + batchNumber
                    + " has 0 out-time remaining. Log a QA Re-Test Extension before checking out again.");
        }

        rec.setOutTimeState(OutTimeState.THAWED_OUT);
        rec.setLastCheckedOutAt(LocalDateTime.now());
        outTimeRepository.save(rec);

        logRepository.save(OutTimeLog.builder()
                .batchOutTimeId(rec.getId())
                .partId(partId)
                .batchNumber(batchNumber)
                .actionType(OutTimeActionType.CHECK_OUT)
                .minutesDelta(0)
                .totalAfterMinutes(snap.totalOutMinutes())
                .remainingAfterMinutes(snap.remainingMinutes())
                .purposeOrRef(req != null ? req.getPurposeOrRef() : null)
                .remarks(req != null ? req.getRemarks() : "Checked out of freezer")
                .actorUsername(currentActor())
                .build());

        return toDTO(part, rec, true);
    }

    @Override
    @Transactional
    public BatchOutTimeDTO checkIn(Long partId, String batchNumber, OutTimeActionRequestDTO req) {
        Part part = requireOutTimePart(partId);
        BatchOutTime rec = outTimeRepository.findByPartIdAndBatchNumber(partId, batchNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Out-time record not found for batch: " + batchNumber));

        if (rec.getOutTimeState() != OutTimeState.THAWED_OUT || rec.getLastCheckedOutAt() == null) {
            throw new IllegalStateException("Batch " + batchNumber + " is not currently checked out.");
        }

        int sessionMins = (int) Math.max(1, ChronoUnit.MINUTES.between(rec.getLastCheckedOutAt(), LocalDateTime.now()));
        int newTotal = (rec.getAccumulatedOutMinutes() != null ? rec.getAccumulatedOutMinutes() : 0) + sessionMins;
        rec.setAccumulatedOutMinutes(newTotal);
        rec.setLastCheckedOutAt(null);

        int effectiveMax = effectiveLimit(part, rec);
        int remaining = effectiveMax - newTotal;
        rec.setOutTimeState(remaining <= 0 ? OutTimeState.EXPIRED_OUT_TIME : OutTimeState.IN_FREEZER);
        outTimeRepository.save(rec);

        logRepository.save(OutTimeLog.builder()
                .batchOutTimeId(rec.getId())
                .partId(partId)
                .batchNumber(batchNumber)
                .actionType(OutTimeActionType.CHECK_IN)
                .minutesDelta(sessionMins)
                .totalAfterMinutes(newTotal)
                .remainingAfterMinutes(Math.max(0, remaining))
                .purposeOrRef(req != null ? req.getPurposeOrRef() : null)
                .remarks(req != null ? req.getRemarks() : "Returned to freezer")
                .actorUsername(currentActor())
                .build());

        return toDTO(part, rec, true);
    }

    @Override
    @Transactional
    public BatchOutTimeDTO recordRetestExtension(Long partId, String batchNumber, OutTimeRetestRequestDTO req) {
        Part part = requireOutTimePart(partId);
        if (req == null || req.getExtraMinutes() == null || req.getExtraMinutes() <= 0) {
            throw new IllegalArgumentException("Extra out-time minutes must be greater than zero.");
        }
        if (req.getCertRef() == null || req.getCertRef().isBlank()) {
            throw new IllegalArgumentException("Lab Re-Test Certificate Reference is mandatory.");
        }
        BatchOutTime rec = outTimeRepository.findByPartIdAndBatchNumber(partId, batchNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Out-time record not found for batch: " + batchNumber));

        // If the batch is currently thawed out, keep it thawed unless still expired; if expired, restore IN_FREEZER.
        int newExtended = (rec.getExtendedOutMinutes() != null ? rec.getExtendedOutMinutes() : 0) + req.getExtraMinutes();
        rec.setExtendedOutMinutes(newExtended);
        rec.setRetestedBy(currentActor());
        rec.setRetestCertRef(req.getCertRef().trim());
        // Decide on remaining minutes, not snap.outTimeExpired(): that flag is also true whenever the
        // stored state is EXPIRED_OUT_TIME, so checking it here would keep an extended batch expired forever.
        if (rec.getOutTimeState() == OutTimeState.EXPIRED_OUT_TIME && computeSnapshot(part, rec).remainingMinutes() > 0) {
            rec.setOutTimeState(OutTimeState.IN_FREEZER);
        }
        Snapshot snap = computeSnapshot(part, rec);
        outTimeRepository.save(rec);

        logRepository.save(OutTimeLog.builder()
                .batchOutTimeId(rec.getId())
                .partId(partId)
                .batchNumber(batchNumber)
                .actionType(OutTimeActionType.RETEST_EXTENSION)
                .minutesDelta(req.getExtraMinutes())
                .totalAfterMinutes(snap.totalOutMinutes())
                .remainingAfterMinutes(Math.max(0, snap.remainingMinutes()))
                .purposeOrRef(req.getCertRef().trim())
                .remarks(req.getRemarks())
                .actorUsername(currentActor())
                .build());

        return toDTO(part, rec, true);
    }

    private record Snapshot(int sessionMinutes, int totalOutMinutes, int effectiveLimit, int remainingMinutes, boolean outTimeExpired) {}

    private int effectiveLimit(Part part, BatchOutTime rec) {
        int base = part.getMaxOutTimeMinutes() != null ? part.getMaxOutTimeMinutes() : 0;
        int ext = rec.getExtendedOutMinutes() != null ? rec.getExtendedOutMinutes() : 0;
        return base + ext;
    }

    private Snapshot computeSnapshot(Part part, BatchOutTime rec) {
        int acc = rec.getAccumulatedOutMinutes() != null ? rec.getAccumulatedOutMinutes() : 0;
        int session = (rec.getOutTimeState() == OutTimeState.THAWED_OUT && rec.getLastCheckedOutAt() != null)
                ? (int) Math.max(0, ChronoUnit.MINUTES.between(rec.getLastCheckedOutAt(), LocalDateTime.now()))
                : 0;
        int total = acc + session;
        int limit = effectiveLimit(part, rec);
        int rem = limit - total;
        return new Snapshot(session, total, limit, rem, rem <= 0 || rec.getOutTimeState() == OutTimeState.EXPIRED_OUT_TIME);
    }

    private BatchOutTimeDTO toDTO(Part part, BatchOutTime rec, boolean includeLogs) {
        Snapshot snap = computeSnapshot(part, rec);
        String computedState = snap.outTimeExpired() ? OutTimeState.EXPIRED_OUT_TIME.name() : rec.getOutTimeState().name();
        List<BatchOutTimeDTO.OutTimeLogDTO> logs = includeLogs
                ? logRepository.findByBatchOutTimeIdOrderByRecordedAtDescIdDesc(rec.getId()).stream()
                    .map(l -> BatchOutTimeDTO.OutTimeLogDTO.builder()
                            .id(l.getId())
                            .actionType(l.getActionType().name())
                            .minutesDelta(l.getMinutesDelta())
                            .totalAfterMinutes(l.getTotalAfterMinutes())
                            .remainingAfterMinutes(l.getRemainingAfterMinutes())
                            .purposeOrRef(l.getPurposeOrRef())
                            .remarks(l.getRemarks())
                            .actorUsername(l.getActorUsername())
                            .recordedAt(l.getRecordedAt())
                            .build())
                    .toList()
                : List.of();

        return BatchOutTimeDTO.builder()
                .id(rec.getId())
                .partId(part.getId())
                .skuCode(part.getSkuCode())
                .partName(part.getName())
                .batchNumber(rec.getBatchNumber())
                .outTimeState(computedState)
                .lastCheckedOutAt(rec.getLastCheckedOutAt())
                .accumulatedOutMinutes(rec.getAccumulatedOutMinutes())
                .currentSessionMinutes(snap.sessionMinutes())
                .totalOutMinutes(snap.totalOutMinutes())
                .maxOutTimeMinutes(part.getMaxOutTimeMinutes())
                .extendedOutMinutes(rec.getExtendedOutMinutes())
                .effectiveLimitMinutes(snap.effectiveLimit())
                .remainingOutMinutes(snap.remainingMinutes())
                .outTimeExpired(snap.outTimeExpired())
                .storageTempRange(part.getStorageTempRange())
                .retestedBy(rec.getRetestedBy())
                .retestCertRef(rec.getRetestCertRef())
                .logs(logs)
                .build();
    }

    private Part requireOutTimePart(Long partId) {
        Part part = partRepository.findById(partId)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + partId));
        if (!part.isOutTimeTracked()) {
            throw new IllegalArgumentException("Out-time tracking is not enabled on part " + part.getSkuCode());
        }
        return part;
    }

    private void ensureBatchExists(Long partId, String batchNumber) {
        boolean exists = balanceRepository.findAllBalancesByPart(partId).stream()
                .anyMatch(b -> batchNumber.equals(b.getBatchNumber()));
        if (!exists) {
            throw new ResourceNotFoundException("Batch " + batchNumber + " not found for partId=" + partId);
        }
    }

    private String currentActor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() ? auth.getName() : "system";
    }
}
