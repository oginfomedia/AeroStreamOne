package com.aerospace.order_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.order_service.dto.MroCommercialDTOs.*;
import com.aerospace.order_service.entity.*;
import com.aerospace.order_service.exception.ResourceNotFoundException;
import com.aerospace.order_service.repository.*;
import com.aerospace.order_service.service.MroCommercialService;
import com.aerospace.order_service.service.MroResourceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MroCommercialServiceImpl implements MroCommercialService {

    private final MroLabourLogRepository labourLogRepository;
    private final MroReleaseCertificateRepository releaseCertificateRepository;
    private final MroQuoteRepository quoteRepository;
    private final MroServiceOrderRepository serviceOrderRepository;
    private final MroTaskCardRepository taskCardRepository;
    private final MroAircraftRepository aircraftRepository;
    private final MroResourceClient mroResourceClient;
    private final DocumentSequenceService documentSequenceService;

    // ── LABOUR CLOCK-IN / CLOCK-OUT ──────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<LabourLogResponse> listLabourLogs(Long taskCardId) {
        List<MroLabourLog> logs = taskCardId != null
                ? labourLogRepository.findByTaskCard_IdOrderByClockInAtDesc(taskCardId)
                : labourLogRepository.findAllByOrderByClockInAtDesc();
        return logs.stream().map(this::toLabourDTO).toList();
    }

    private static final java.util.Set<String> ALLOWED_WORK_STATUSES =
            java.util.Set.of("OVERHAULED", "REPAIRED", "INSPECTED", "MODIFIED", "NEW");
    private static final java.util.Set<String> ALLOWED_SERVICE_STATUSES =
            java.util.Set.of("OPEN", "AWAITING_CORE", "IN_REPAIR", "COMPLETED", "SETTLED", "CANCELLED");
    private static final java.util.Set<String> TERMINAL_SERVICE_STATUSES =
            java.util.Set.of("COMPLETED", "SETTLED", "CANCELLED");

    @Override
    @Transactional
    public LabourLogResponse clockIn(Long taskCardId, ClockInRequest req, String username) {
        MroTaskCard card = taskCardRepository.findByIdForUpdate(taskCardId)
                .or(() -> taskCardRepository.findById(taskCardId))
                .orElseThrow(() -> new ResourceNotFoundException("Task card not found: " + taskCardId));
        if ("SIGNED_OFF".equals(card.getStatus())) {
            throw new IllegalStateException("Task card " + card.getCardNumber() + " is already signed off.");
        }
        if ("PENDING_APPROVAL".equals(card.getStatus())) {
            throw new IllegalStateException("Non-routine task card " + card.getCardNumber() + " is awaiting customer approval.");
        }
        labourLogRepository.findFirstByTaskCard_IdAndMechanicUsernameAndStatus(taskCardId, username, "ACTIVE")
                .ifPresent(existing -> {
                    throw new IllegalStateException("You are already clocked in on card " + card.getCardNumber());
                });

        BigDecimal rate = new BigDecimal("85.00");
        if (req != null && req.getHourlyRate() != null) {
            if (req.getHourlyRate().signum() <= 0) {
                throw new IllegalArgumentException("Hourly rate must be greater than zero.");
            }
            rate = req.getHourlyRate();
        }

        if ("OPEN".equals(card.getStatus())) {
            card.setStatus("IN_PROGRESS");
            taskCardRepository.save(card);
        }

        MroLabourLog saved = labourLogRepository.save(MroLabourLog.builder()
                .taskCard(card)
                .mechanicUsername(username)
                .mechanicLicenceNo(req != null ? req.getMechanicLicenceNo() : null)
                .clockInAt(LocalDateTime.now())
                .minutesLogged(0)
                .hourlyRate(rate)
                .labourCost(BigDecimal.ZERO)
                .workNotes(req != null ? req.getWorkNotes() : null)
                .status("ACTIVE")
                .build());
        return toLabourDTO(saved);
    }

    @Override
    @Transactional
    public LabourLogResponse clockOut(Long logId, ClockOutRequest req) {
        MroLabourLog logRow = labourLogRepository.findByIdForUpdate(logId)
                .or(() -> labourLogRepository.findById(logId))
                .orElseThrow(() -> new ResourceNotFoundException("Labour log not found: " + logId));
        if (!"ACTIVE".equals(logRow.getStatus())) {
            throw new IllegalStateException("Labour log is already clocked out.");
        }
        LocalDateTime now = LocalDateTime.now();
        int mins = (int) Math.max(1, ChronoUnit.MINUTES.between(logRow.getClockInAt(), now));
        BigDecimal hours = BigDecimal.valueOf(mins).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
        BigDecimal cost = hours.multiply(logRow.getHourlyRate()).setScale(2, RoundingMode.HALF_UP);

        logRow.setClockOutAt(now);
        logRow.setMinutesLogged(mins);
        logRow.setLabourCost(cost);
        if (req != null && req.getWorkNotes() != null && !req.getWorkNotes().isBlank()) {
            logRow.setWorkNotes(req.getWorkNotes().trim());
        }
        logRow.setStatus("COMPLETED");
        MroLabourLog saved = labourLogRepository.save(logRow);

        MroTaskCard card = taskCardRepository.findByIdForUpdate(logRow.getTaskCard().getId())
                .orElse(logRow.getTaskCard());
        BigDecimal existingHrs = card.getActualHours() != null ? card.getActualHours() : BigDecimal.ZERO;
        card.setActualHours(existingHrs.add(hours).setScale(2, RoundingMode.HALF_UP));
        taskCardRepository.save(card);

        return toLabourDTO(saved);
    }

    // ── RELEASE CERTIFICATES (FAA 8130-3 / EASA FORM 1) ──────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ReleaseCertResponse> listReleaseCertificates() {
        return releaseCertificateRepository.findAllByOrderByIssuedAtDesc().stream()
                .map(this::toReleaseDTO)
                .toList();
    }

    @Override
    @Transactional
    public ReleaseCertResponse issueReleaseCertificate(IssueReleaseCertRequest req, String username) {
        String formType = req.getFormType().trim().toUpperCase();
        if (!"FAA_8130_3".equals(formType) && !"EASA_FORM_1".equals(formType)) {
            throw new IllegalArgumentException("formType must be FAA_8130_3 or EASA_FORM_1");
        }
        if (req.getQuantity() != null && req.getQuantity() <= 0) {
            throw new IllegalArgumentException("Quantity must be at least 1.");
        }
        String workStatus = (req.getWorkStatus() != null && !req.getWorkStatus().isBlank())
                ? req.getWorkStatus().trim().toUpperCase() : "INSPECTED";
        if (!ALLOWED_WORK_STATUSES.contains(workStatus)) {
            throw new IllegalArgumentException("Invalid workStatus '" + req.getWorkStatus()
                    + "'. Allowed: OVERHAULED, REPAIRED, INSPECTED, MODIFIED, NEW.");
        }
        MroAircraft aircraft = aircraftRepository.findById(req.getAircraftId())
                .orElseThrow(() -> new ResourceNotFoundException("Aircraft not found: " + req.getAircraftId()));

        if (req.getTaskCardId() != null) {
            MroTaskCard card = taskCardRepository.findById(req.getTaskCardId())
                    .orElseThrow(() -> new ResourceNotFoundException("Task card not found: " + req.getTaskCardId()));
            if (!card.getAircraft().getId().equals(aircraft.getId())) {
                throw new IllegalArgumentException("Task card " + card.getCardNumber()
                        + " belongs to tail " + card.getAircraft().getTailNumber()
                        + ", not " + aircraft.getTailNumber() + ".");
            }
            if (!"SIGNED_OFF".equals(card.getStatus())) {
                throw new IllegalStateException("Task card " + card.getCardNumber()
                        + " must be SIGNED_OFF before issuing a Release Certificate.");
            }
        }

        // Part 145 verification: certifying staff must hold valid, unexpired licence rated on aircraftType
        MroResourceClient.LicenceVerificationResult ver = mroResourceClient.verifyMechanicLicence(
                req.getCertifyingLicenceNo().trim(), aircraft.getAircraftType());
        if (!ver.isValid()) {
            throw new IllegalStateException("Release-to-Service blocked: " + ver.getReason());
        }

        String certNo = documentSequenceService.generate("FAA_8130_3".equals(formType) ? "8130" : "FORM1");
        LocalDateTime now = LocalDateTime.now();

        String sigPayload = String.join("|", certNo, formType, aircraft.getTailNumber(),
                req.getPartNumber().trim(), String.valueOf(req.getSerialOrBatch()),
                ver.getLicenceNumber(), ver.getHolderName(), now.toString());
        String sigHash = sha256(sigPayload);

        MroReleaseCertificate saved = releaseCertificateRepository.save(MroReleaseCertificate.builder()
                .certificateNumber(certNo)
                .formType(formType)
                .aircraft(aircraft)
                .tailNumber(aircraft.getTailNumber())
                .aircraftType(aircraft.getAircraftType())
                .workOrderId(req.getWorkOrderId())
                .taskCardId(req.getTaskCardId())
                .partDescription(req.getPartDescription().trim())
                .partNumber(req.getPartNumber().trim().toUpperCase())
                .serialOrBatch(req.getSerialOrBatch())
                .quantity(req.getQuantity() != null ? req.getQuantity() : 1)
                .workStatus(workStatus)
                .remarks(req.getRemarks())
                .certifyingLicenceNo(ver.getLicenceNumber())
                .certifyingStaffName(ver.getHolderName())
                .certifyingAuthority(ver.getAuthority())
                .certifyingCategory(ver.getLicenceCategory())
                .signatureHash(sigHash)
                .issuedAt(now)
                .issuedBy(username)
                .status("ISSUED")
                .build());

        log.info("[PART-145] Issued {} ({}) for tail {} signed by {}",
                certNo, formType, aircraft.getTailNumber(), ver.getLicenceNumber());
        return toReleaseDTO(saved);
    }

    @Override
    @Transactional
    public ReleaseCertResponse revokeReleaseCertificate(Long id, String reason) {
        MroReleaseCertificate cert = releaseCertificateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Release certificate not found: " + id));
        if ("REVOKED".equals(cert.getStatus())) {
            throw new IllegalStateException("Release certificate " + cert.getCertificateNumber() + " is already REVOKED.");
        }
        cert.setStatus("REVOKED");
        if (reason != null && !reason.isBlank()) {
            cert.setRemarks((cert.getRemarks() != null ? cert.getRemarks() + " | " : "") + "REVOKED: " + reason);
        }
        return toReleaseDTO(releaseCertificateRepository.save(cert));
    }

    // ── MRO QUOTES (T&M, FLAT RATE, NTE) ─────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<QuoteResponse> listQuotes() {
        return quoteRepository.findAllByOrderByIdDesc().stream().map(this::toQuoteDTO).toList();
    }

    @Override
    @Transactional
    public QuoteResponse createQuote(CreateQuoteRequest req, String username) {
        MroAircraft aircraft = aircraftRepository.findById(req.getAircraftId())
                .orElseThrow(() -> new ResourceNotFoundException("Aircraft not found: " + req.getAircraftId()));
        String qType = req.getQuoteType().trim().toUpperCase();
        BigDecimal estHrs = req.getEstimatedLabourHours() != null ? req.getEstimatedLabourHours() : BigDecimal.ZERO;
        BigDecimal rate = req.getLabourRate() != null ? req.getLabourRate() : new BigDecimal("95.00");
        BigDecimal matCost = req.getEstimatedMaterialCost() != null ? req.getEstimatedMaterialCost() : BigDecimal.ZERO;
        if (estHrs.signum() < 0 || matCost.signum() < 0) {
            throw new IllegalArgumentException("Estimated hours and material cost cannot be negative.");
        }
        if (rate.signum() <= 0) {
            throw new IllegalArgumentException("Labour rate must be greater than zero.");
        }

        BigDecimal tAndM = estHrs.multiply(rate).add(matCost).setScale(2, RoundingMode.HALF_UP);
        BigDecimal quotedTotal;
        switch (qType) {
            case "FLAT_RATE" -> {
                if (req.getFlatRateAmount() == null || req.getFlatRateAmount().signum() <= 0) {
                    throw new IllegalArgumentException("Positive flatRateAmount is required for FLAT_RATE quotes.");
                }
                quotedTotal = req.getFlatRateAmount().setScale(2, RoundingMode.HALF_UP);
            }
            case "NOT_TO_EXCEED" -> {
                if (req.getNteCapAmount() == null || req.getNteCapAmount().signum() <= 0) {
                    throw new IllegalArgumentException("Positive nteCapAmount is required for NOT_TO_EXCEED quotes.");
                }
                quotedTotal = tAndM.min(req.getNteCapAmount()).setScale(2, RoundingMode.HALF_UP);
            }
            case "TIME_AND_MATERIALS" -> quotedTotal = tAndM;
            default -> throw new IllegalArgumentException("quoteType must be TIME_AND_MATERIALS, FLAT_RATE, or NOT_TO_EXCEED");
        }

        MroQuote saved = quoteRepository.save(MroQuote.builder()
                .quoteNumber(documentSequenceService.generate("MROQ"))
                .aircraft(aircraft)
                .customerName(req.getCustomerName().trim())
                .quoteType(qType)
                .estimatedLabourHours(estHrs)
                .labourRate(rate)
                .estimatedMaterialCost(matCost)
                .flatRateAmount(req.getFlatRateAmount())
                .nteCapAmount(req.getNteCapAmount())
                .quotedTotal(quotedTotal)
                .status("DRAFT")
                .notes(req.getNotes())
                .createdBy(username)
                .build());
        return toQuoteDTO(saved);
    }

    @Override
    @Transactional
    public QuoteResponse updateQuoteStatus(Long quoteId, String status, String username) {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("Quote status is required.");
        }
        MroQuote q = quoteRepository.findById(quoteId)
                .orElseThrow(() -> new ResourceNotFoundException("MRO Quote not found: " + quoteId));
        String target = status.trim().toUpperCase();
        String current = q.getStatus() != null ? q.getStatus().toUpperCase() : "DRAFT";
        boolean valid = ("DRAFT".equals(current) && ("APPROVED".equals(target) || "REJECTED".equals(target)))
                || ("APPROVED".equals(current) && ("INVOICED".equals(target) || "CANCELLED".equals(target)));
        if (!valid) {
            throw new IllegalStateException("Cannot transition MRO Quote " + q.getQuoteNumber()
                    + " from " + current + " to " + target + ".");
        }
        q.setStatus(target);
        if ("APPROVED".equals(target)) {
            q.setApprovedBy(username);
            q.setApprovedAt(LocalDateTime.now());
        }
        return toQuoteDTO(quoteRepository.save(q));
    }

    // ── CORE EXCHANGE, REPAIR & RETURN, WARRANTY CLAIMS ──────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ServiceOrderResponse> listServiceOrders(String category) {
        List<MroServiceOrder> list = (category != null && !category.isBlank())
                ? serviceOrderRepository.findByOrderCategoryOrderByIdDesc(category.trim().toUpperCase())
                : serviceOrderRepository.findAllByOrderByIdDesc();
        return list.stream().map(this::toServiceOrderDTO).toList();
    }

    @Override
    @Transactional
    public ServiceOrderResponse createServiceOrder(CreateServiceOrderRequest req, String username) {
        String cat = req.getOrderCategory().trim().toUpperCase();
        if (!List.of("CORE_EXCHANGE", "REPAIR_AND_RETURN", "WARRANTY_CLAIM").contains(cat)) {
            throw new IllegalArgumentException("orderCategory must be CORE_EXCHANGE, REPAIR_AND_RETURN, or WARRANTY_CLAIM");
        }
        MroAircraft aircraft = req.getAircraftId() != null
                ? aircraftRepository.findById(req.getAircraftId())
                        .orElseThrow(() -> new ResourceNotFoundException("Aircraft not found: " + req.getAircraftId()))
                : null;

        BigDecimal coreDeposit = req.getCoreDepositAmount() != null ? req.getCoreDepositAmount() : BigDecimal.ZERO;
        BigDecimal claimAmount = req.getClaimAmount() != null ? req.getClaimAmount() : BigDecimal.ZERO;
        if (coreDeposit.signum() < 0 || claimAmount.signum() < 0) {
            throw new IllegalArgumentException("Core deposit and warranty claim amounts cannot be negative.");
        }

        String initialStatus = "CORE_EXCHANGE".equals(cat) ? "AWAITING_CORE"
                : "REPAIR_AND_RETURN".equals(cat) ? "IN_REPAIR" : "OPEN";

        MroServiceOrder saved = serviceOrderRepository.save(MroServiceOrder.builder()
                .serviceNumber(documentSequenceService.generate("MSVC"))
                .orderCategory(cat)
                .aircraft(aircraft)
                .customerOrVendor(req.getCustomerOrVendor().trim())
                .partNumber(req.getPartNumber().trim().toUpperCase())
                .partName(req.getPartName().trim())
                .removedSerialNumber(req.getRemovedSerialNumber())
                .replacementSerialNumber(req.getReplacementSerialNumber())
                .coreDepositAmount(coreDeposit)
                .coreDueDate(req.getCoreDueDate())
                .claimAmount(claimAmount)
                .defectSummary(req.getDefectSummary())
                .status(initialStatus)
                .createdBy(username)
                .build());
        return toServiceOrderDTO(saved);
    }

    @Override
    @Transactional
    public ServiceOrderResponse updateServiceOrderStatus(Long id, UpdateServiceOrderStatusRequest req) {
        MroServiceOrder so = serviceOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MRO Service Order not found: " + id));
        if (TERMINAL_SERVICE_STATUSES.contains(so.getStatus())) {
            throw new IllegalStateException("Service order " + so.getServiceNumber() + " is already " + so.getStatus() + ".");
        }
        String target = req.getStatus().trim().toUpperCase();
        if (!ALLOWED_SERVICE_STATUSES.contains(target)) {
            throw new IllegalArgumentException("Invalid service order status '" + req.getStatus() + "'.");
        }
        so.setStatus(target);
        if (req.getResolutionNotes() != null) so.setResolutionNotes(req.getResolutionNotes());
        if (req.getCoreReturnedAt() != null) {
            so.setCoreReturnedAt(req.getCoreReturnedAt());
        } else if ("COMPLETED".equals(so.getStatus()) && "CORE_EXCHANGE".equals(so.getOrderCategory()) && so.getCoreReturnedAt() == null) {
            so.setCoreReturnedAt(LocalDate.now());
        }
        return toServiceOrderDTO(serviceOrderRepository.save(so));
    }

    // ── MAPPERS & HELPERS ────────────────────────────────────────────────────

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 failure", e);
        }
    }

    private LabourLogResponse toLabourDTO(MroLabourLog l) {
        return LabourLogResponse.builder()
                .id(l.getId())
                .taskCardId(l.getTaskCard().getId())
                .cardNumber(l.getTaskCard().getCardNumber())
                .tailNumber(l.getTaskCard().getAircraft().getTailNumber())
                .mechanicUsername(l.getMechanicUsername())
                .mechanicLicenceNo(l.getMechanicLicenceNo())
                .clockInAt(l.getClockInAt())
                .clockOutAt(l.getClockOutAt())
                .minutesLogged(l.getMinutesLogged())
                .hourlyRate(l.getHourlyRate())
                .labourCost(l.getLabourCost())
                .workNotes(l.getWorkNotes())
                .status(l.getStatus())
                .build();
    }

    private ReleaseCertResponse toReleaseDTO(MroReleaseCertificate c) {
        return ReleaseCertResponse.builder()
                .id(c.getId())
                .certificateNumber(c.getCertificateNumber())
                .formType(c.getFormType())
                .aircraftId(c.getAircraft().getId())
                .tailNumber(c.getTailNumber())
                .aircraftType(c.getAircraftType())
                .workOrderId(c.getWorkOrderId())
                .taskCardId(c.getTaskCardId())
                .partDescription(c.getPartDescription())
                .partNumber(c.getPartNumber())
                .serialOrBatch(c.getSerialOrBatch())
                .quantity(c.getQuantity())
                .workStatus(c.getWorkStatus())
                .remarks(c.getRemarks())
                .certifyingLicenceNo(c.getCertifyingLicenceNo())
                .certifyingStaffName(c.getCertifyingStaffName())
                .certifyingAuthority(c.getCertifyingAuthority())
                .certifyingCategory(c.getCertifyingCategory())
                .signatureHash(c.getSignatureHash())
                .issuedAt(c.getIssuedAt())
                .issuedBy(c.getIssuedBy())
                .status(c.getStatus())
                .build();
    }

    private QuoteResponse toQuoteDTO(MroQuote q) {
        BigDecimal actualLabour = labourLogRepository.findByTaskCard_Aircraft_Id(q.getAircraft().getId()).stream()
                .map(MroLabourLog::getLabourCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return QuoteResponse.builder()
                .id(q.getId())
                .quoteNumber(q.getQuoteNumber())
                .aircraftId(q.getAircraft().getId())
                .tailNumber(q.getAircraft().getTailNumber())
                .customerName(q.getCustomerName())
                .quoteType(q.getQuoteType())
                .estimatedLabourHours(q.getEstimatedLabourHours())
                .labourRate(q.getLabourRate())
                .estimatedMaterialCost(q.getEstimatedMaterialCost())
                .flatRateAmount(q.getFlatRateAmount())
                .nteCapAmount(q.getNteCapAmount())
                .quotedTotal(q.getQuotedTotal())
                .actualLabourCost(actualLabour.setScale(2, RoundingMode.HALF_UP))
                .status(q.getStatus())
                .approvedBy(q.getApprovedBy())
                .approvedAt(q.getApprovedAt())
                .notes(q.getNotes())
                .createdBy(q.getCreatedBy())
                .createdAt(q.getCreatedAt())
                .build();
    }

    private ServiceOrderResponse toServiceOrderDTO(MroServiceOrder s) {
        return ServiceOrderResponse.builder()
                .id(s.getId())
                .serviceNumber(s.getServiceNumber())
                .orderCategory(s.getOrderCategory())
                .aircraftId(s.getAircraft() != null ? s.getAircraft().getId() : null)
                .tailNumber(s.getAircraft() != null ? s.getAircraft().getTailNumber() : null)
                .customerOrVendor(s.getCustomerOrVendor())
                .partNumber(s.getPartNumber())
                .partName(s.getPartName())
                .removedSerialNumber(s.getRemovedSerialNumber())
                .replacementSerialNumber(s.getReplacementSerialNumber())
                .coreDepositAmount(s.getCoreDepositAmount())
                .coreDueDate(s.getCoreDueDate())
                .coreReturnedAt(s.getCoreReturnedAt())
                .claimAmount(s.getClaimAmount())
                .defectSummary(s.getDefectSummary())
                .status(s.getStatus())
                .resolutionNotes(s.getResolutionNotes())
                .createdBy(s.getCreatedBy())
                .createdAt(s.getCreatedAt())
                .build();
    }
}
