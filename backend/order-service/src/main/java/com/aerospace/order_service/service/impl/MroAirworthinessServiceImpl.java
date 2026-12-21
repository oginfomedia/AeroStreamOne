package com.aerospace.order_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.order_service.dto.MroDTOs.*;
import com.aerospace.order_service.entity.*;
import com.aerospace.order_service.exception.ResourceNotFoundException;
import com.aerospace.order_service.repository.*;
import com.aerospace.order_service.service.MroAirworthinessService;
import com.aerospace.order_service.service.MroResourceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class MroAirworthinessServiceImpl implements MroAirworthinessService {

    private final MroAircraftRepository aircraftRepository;
    private final MroAircraftComponentRepository componentRepository;
    private final MroAdSbDirectiveRepository adSbRepository;
    private final MroMelDeferralRepository melRepository;
    private final MroTaskCardRepository taskCardRepository;
    private final MroResourceClient mroResourceClient;
    private final DocumentSequenceService documentSequenceService;

    // ── FLEET REGISTRY & CHECK DUE LISTS ─────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<AircraftResponse> listAircraft() {
        return aircraftRepository.findAllByOrderByTailNumberAsc().stream()
                .map(this::toAircraftDTO)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AircraftResponse getAircraft(Long id) {
        return toAircraftDTO(findAircraftOrThrow(id));
    }

    private static final Set<String> ALLOWED_AIRCRAFT_STATUSES = Set.of("ACTIVE", "IN_MAINTENANCE", "AOG", "STORED");
    private static final Set<String> ALLOWED_DIRECTIVE_TYPES = Set.of("AD", "SB");
    private static final Set<String> ALLOWED_AD_SB_STATUSES = Set.of("OPEN", "COMPLIED", "NOT_APPLICABLE", "RECURRING");

    @Override
    @Transactional
    public AircraftResponse registerAircraft(RegisterAircraftRequest req) {
        String tail = req.getTailNumber().trim().toUpperCase();
        if (aircraftRepository.existsByTailNumberIgnoreCase(tail)) {
            throw new IllegalStateException("Aircraft tail number already registered: " + tail);
        }
        LocalDate today = LocalDate.now();
        BigDecimal airHrs = req.getAirframeHours() != null ? req.getAirframeHours() : BigDecimal.ZERO;
        int airCyc = req.getAirframeCycles() != null ? req.getAirframeCycles() : 0;
        if (airHrs.signum() < 0 || airCyc < 0) {
            throw new IllegalArgumentException("Airframe hours and cycles must be non-negative.");
        }
        int aInt = req.getACheckIntervalHrs() != null ? req.getACheckIntervalHrs() : 500;
        int bInt = req.getBCheckIntervalHrs() != null ? req.getBCheckIntervalHrs() : 1500;
        int cInt = req.getCCheckIntervalDays() != null ? req.getCCheckIntervalDays() : 540;
        int dInt = req.getDCheckIntervalDays() != null ? req.getDCheckIntervalDays() : 2190;
        if (aInt <= 0 || bInt <= 0 || cInt <= 0 || dInt <= 0) {
            throw new IllegalArgumentException("Check intervals (A/B hours, C/D days) must be greater than zero.");
        }
        String status = req.getStatus() != null && !req.getStatus().isBlank()
                ? req.getStatus().trim().toUpperCase() : "ACTIVE";
        if (!ALLOWED_AIRCRAFT_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Invalid aircraft status '" + req.getStatus()
                    + "'. Allowed: ACTIVE, IN_MAINTENANCE, AOG, STORED.");
        }

        MroAircraft saved = aircraftRepository.save(MroAircraft.builder()
                .tailNumber(tail)
                .aircraftType(req.getAircraftType().trim().toUpperCase())
                .msn(req.getMsn())
                .operatorName(req.getOperatorName())
                .airframeHours(airHrs)
                .airframeCycles(airCyc)
                .engine1Hours(req.getEngine1Hours() != null ? req.getEngine1Hours() : airHrs)
                .engine1Cycles(req.getEngine1Cycles() != null ? req.getEngine1Cycles() : airCyc)
                .engine2Hours(req.getEngine2Hours() != null ? req.getEngine2Hours() : airHrs)
                .engine2Cycles(req.getEngine2Cycles() != null ? req.getEngine2Cycles() : airCyc)
                .apuHours(req.getApuHours() != null ? req.getApuHours() : BigDecimal.ZERO)
                .apuCycles(req.getApuCycles() != null ? req.getApuCycles() : 0)
                .aCheckIntervalHrs(aInt)
                .aCheckLastHrs(req.getACheckLastHrs() != null ? req.getACheckLastHrs() : airHrs)
                .bCheckIntervalHrs(bInt)
                .bCheckLastHrs(req.getBCheckLastHrs() != null ? req.getBCheckLastHrs() : airHrs)
                .cCheckIntervalDays(cInt)
                .cCheckLastDate(req.getCCheckLastDate() != null ? req.getCCheckLastDate() : today)
                .dCheckIntervalDays(dInt)
                .dCheckLastDate(req.getDCheckLastDate() != null ? req.getDCheckLastDate() : today)
                .status(status)
                .notes(req.getNotes())
                .build());
        return toAircraftDTO(saved);
    }

    @Override
    @Transactional
    public AircraftResponse logFlightUtilization(Long aircraftId, FlightLogRequest req) {
        MroAircraft a = findAircraftOrThrow(aircraftId);
        BigDecimal hrs = req.getFlightHours() != null ? req.getFlightHours() : BigDecimal.ZERO;
        int cyc = req.getFlightCycles() != null ? req.getFlightCycles() : 0;
        if (hrs.signum() < 0 || cyc < 0) {
            throw new IllegalArgumentException("Flight hours and cycles must be non-negative.");
        }
        BigDecimal apuHrs = req.getApuHours() != null ? req.getApuHours() : hrs.multiply(new BigDecimal("0.25"));
        int apuCyc = req.getApuCycles() != null ? req.getApuCycles() : cyc;

        a.setAirframeHours(a.getAirframeHours().add(hrs));
        a.setAirframeCycles(a.getAirframeCycles() + cyc);
        a.setEngine1Hours(a.getEngine1Hours().add(hrs));
        a.setEngine1Cycles(a.getEngine1Cycles() + cyc);
        a.setEngine2Hours(a.getEngine2Hours().add(hrs));
        a.setEngine2Cycles(a.getEngine2Cycles() + cyc);
        a.setApuHours(a.getApuHours().add(apuHrs));
        a.setApuCycles(a.getApuCycles() + apuCyc);
        aircraftRepository.save(a);

        // Cascade airframe hours/cycles down to all currently INSTALLED components
        List<MroAircraftComponent> installed = componentRepository.findByAircraft_IdAndStatus(aircraftId, "INSTALLED");
        for (MroAircraftComponent c : installed) {
            c.setTsnHours(c.getTsnHours().add(hrs));
            c.setCsnCycles(c.getCsnCycles() + cyc);
            c.setTsoHours(c.getTsoHours().add(hrs));
            c.setCsoCycles(c.getCsoCycles() + cyc);
        }
        componentRepository.saveAll(installed);
        return toAircraftDTO(a);
    }

    @Override
    @Transactional
    public AircraftResponse recordCheckCompleted(Long aircraftId, String checkType) {
        MroAircraft a = findAircraftOrThrow(aircraftId);
        String chk = checkType.trim().toUpperCase();
        switch (chk) {
            case "A", "A_CHECK" -> a.setACheckLastHrs(a.getAirframeHours());
            case "B", "B_CHECK" -> a.setBCheckLastHrs(a.getAirframeHours());
            case "C", "C_CHECK" -> a.setCCheckLastDate(LocalDate.now());
            case "D", "D_CHECK" -> a.setDCheckLastDate(LocalDate.now());
            default -> throw new IllegalArgumentException("Unsupported checkType: " + checkType);
        }
        return toAircraftDTO(aircraftRepository.save(a));
    }

    // ── INSTALLED COMPONENT TREE ─────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ComponentNodeDTO> getComponentTree(Long aircraftId) {
        findAircraftOrThrow(aircraftId);
        List<MroAircraftComponent> all = componentRepository.findByAircraft_IdOrderByIdAsc(aircraftId);
        Map<Long, ComponentNodeDTO> byId = new LinkedHashMap<>();
        for (MroAircraftComponent c : all) {
            byId.put(c.getId(), ComponentNodeDTO.builder()
                    .id(c.getId())
                    .parentComponentId(c.getParentComponentId())
                    .partNumber(c.getPartNumber())
                    .partName(c.getPartName())
                    .serialNumber(c.getSerialNumber())
                    .ataChapter(c.getAtaChapter())
                    .positionCode(c.getPositionCode())
                    .tsnHours(c.getTsnHours())
                    .csnCycles(c.getCsnCycles())
                    .tsoHours(c.getTsoHours())
                    .csoCycles(c.getCsoCycles())
                    .installedAt(c.getInstalledAt())
                    .removedAt(c.getRemovedAt())
                    .status(c.getStatus())
                    .notes(c.getNotes())
                    .children(new ArrayList<>())
                    .build());
        }
        List<ComponentNodeDTO> roots = new ArrayList<>();
        for (ComponentNodeDTO node : byId.values()) {
            if (node.getParentComponentId() != null && byId.containsKey(node.getParentComponentId())) {
                byId.get(node.getParentComponentId()).getChildren().add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    @Override
    @Transactional
    public ComponentNodeDTO installComponent(Long aircraftId, InstallComponentRequest req) {
        MroAircraft a = findAircraftOrThrow(aircraftId);
        if (req.getParentComponentId() != null) {
            MroAircraftComponent parent = componentRepository.findById(req.getParentComponentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent component not found: " + req.getParentComponentId()));
            if (!parent.getAircraft().getId().equals(aircraftId)) {
                throw new IllegalArgumentException("Parent component belongs to a different aircraft.");
            }
            if (!"INSTALLED".equals(parent.getStatus())) {
                throw new IllegalStateException("Cannot install under a " + parent.getStatus() + " parent component.");
            }
        }
        BigDecimal tsn = req.getTsnHours() != null ? req.getTsnHours() : BigDecimal.ZERO;
        BigDecimal tso = req.getTsoHours() != null ? req.getTsoHours() : BigDecimal.ZERO;
        int csn = req.getCsnCycles() != null ? req.getCsnCycles() : 0;
        int cso = req.getCsoCycles() != null ? req.getCsoCycles() : 0;
        if (tsn.signum() < 0 || tso.signum() < 0 || csn < 0 || cso < 0) {
            throw new IllegalArgumentException("Component TSN/TSO hours and CSN/CSO cycles must be non-negative.");
        }
        String partNum = req.getPartNumber().trim().toUpperCase();
        String serialNum = req.getSerialNumber().trim().toUpperCase();
        List<MroAircraftComponent> installedSameSn = componentRepository
                .findByPartNumberIgnoreCaseAndSerialNumberIgnoreCaseAndStatus(partNum, serialNum, "INSTALLED");
        if (!installedSameSn.isEmpty()) {
            String tail = installedSameSn.get(0).getAircraft() != null
                    ? installedSameSn.get(0).getAircraft().getTailNumber()
                    : String.valueOf(aircraftId);
            throw new IllegalStateException("Component " + partNum + " S/N " + serialNum
                    + " is already INSTALLED on aircraft " + tail + ". Remove it before installing elsewhere.");
        }
        MroAircraftComponent saved = componentRepository.save(MroAircraftComponent.builder()
                .aircraft(a)
                .parentComponentId(req.getParentComponentId())
                .partNumber(partNum)
                .partName(req.getPartName().trim())
                .serialNumber(serialNum)
                .ataChapter(req.getAtaChapter())
                .positionCode(req.getPositionCode())
                .tsnHours(tsn)
                .csnCycles(csn)
                .tsoHours(tso)
                .csoCycles(cso)
                .installedAt(LocalDate.now())
                .status("INSTALLED")
                .notes(req.getNotes())
                .build());
        return ComponentNodeDTO.builder()
                .id(saved.getId()).parentComponentId(saved.getParentComponentId())
                .partNumber(saved.getPartNumber()).partName(saved.getPartName())
                .serialNumber(saved.getSerialNumber()).ataChapter(saved.getAtaChapter())
                .positionCode(saved.getPositionCode())
                .tsnHours(saved.getTsnHours()).csnCycles(saved.getCsnCycles())
                .tsoHours(saved.getTsoHours()).csoCycles(saved.getCsoCycles())
                .installedAt(saved.getInstalledAt()).status(saved.getStatus())
                .notes(saved.getNotes()).children(List.of())
                .build();
    }

    @Override
    @Transactional
    public void removeComponent(Long componentId) {
        MroAircraftComponent comp = componentRepository.findById(componentId)
                .orElseThrow(() -> new ResourceNotFoundException("Component not found: " + componentId));
        if (!"INSTALLED".equals(comp.getStatus())) {
            throw new IllegalStateException("Component S/N " + comp.getSerialNumber() + " is already " + comp.getStatus() + ".");
        }
        boolean hasInstalledChildren = componentRepository.findByAircraft_IdAndStatus(comp.getAircraft().getId(), "INSTALLED")
                .stream().anyMatch(c -> componentId.equals(c.getParentComponentId()));
        if (hasInstalledChildren) {
            throw new IllegalStateException("Remove installed sub-components first before removing parent assembly "
                    + comp.getPartName() + ".");
        }
        comp.setStatus("REMOVED");
        comp.setRemovedAt(LocalDate.now());
        componentRepository.save(comp);
    }

    // ── AD / SB DIRECTIVES ───────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<AdSbResponse> listAdSb(Long aircraftId) {
        return adSbRepository.findByAircraft_IdOrderByIdDesc(aircraftId).stream().map(this::toAdSbDTO).toList();
    }

    @Override
    @Transactional
    public AdSbResponse addAdSb(Long aircraftId, AddAdSbRequest req) {
        MroAircraft a = findAircraftOrThrow(aircraftId);
        String dirType = req.getDirectiveType().trim().toUpperCase();
        if (!ALLOWED_DIRECTIVE_TYPES.contains(dirType)) {
            throw new IllegalArgumentException("directiveType must be AD or SB.");
        }
        MroAdSbDirective saved = adSbRepository.save(MroAdSbDirective.builder()
                .aircraft(a)
                .directiveType(dirType)
                .referenceNumber(req.getReferenceNumber().trim().toUpperCase())
                .title(req.getTitle().trim())
                .ataChapter(req.getAtaChapter())
                .effectiveDate(req.getEffectiveDate())
                .complianceLimitHours(req.getComplianceLimitHours())
                .complianceDueDate(req.getComplianceDueDate())
                .status("OPEN")
                .build());
        return toAdSbDTO(saved);
    }

    @Override
    @Transactional
    public AdSbResponse complyAdSb(Long directiveId, ComplyAdSbRequest req, String username) {
        MroAdSbDirective d = adSbRepository.findById(directiveId)
                .orElseThrow(() -> new ResourceNotFoundException("AD/SB directive not found: " + directiveId));
        String target = req.getStatus().trim().toUpperCase();
        if (!ALLOWED_AD_SB_STATUSES.contains(target)) {
            throw new IllegalArgumentException("Invalid AD/SB status '" + req.getStatus()
                    + "'. Allowed: OPEN, COMPLIED, NOT_APPLICABLE, RECURRING.");
        }
        if ("COMPLIED".equals(d.getStatus()) || "NOT_APPLICABLE".equals(d.getStatus())) {
            throw new IllegalStateException("Directive " + d.getReferenceNumber() + " is already " + d.getStatus() + ".");
        }
        d.setStatus(target);
        d.setCompliedBy(username);
        d.setCompliedAt(LocalDateTime.now());
        d.setComplianceNotes(req.getNotes());
        return toAdSbDTO(adSbRepository.save(d));
    }

    // ── MEL / CDL DEFERRALS ──────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<MelResponse> listMel(Long aircraftId) {
        return melRepository.findByAircraft_IdOrderByDeferredAtDesc(aircraftId).stream()
                .map(this::toMelDTO)
                .toList();
    }

    @Override
    @Transactional
    public MelResponse addMel(Long aircraftId, AddMelRequest req) {
        MroAircraft a = findAircraftOrThrow(aircraftId);
        String cat = req.getCategory().trim().toUpperCase();
        LocalDateTime now = LocalDateTime.now();
        int hoursLimit = switch (cat) {
            case "CAT_A" -> req.getCustomHoursLimit() != null && req.getCustomHoursLimit() > 0 ? req.getCustomHoursLimit() : 24;
            case "CAT_B" -> 72;   // 3 days
            case "CAT_C" -> 240;  // 10 days
            case "CAT_D" -> 2880; // 120 days
            default -> throw new IllegalArgumentException("MEL category must be CAT_A, CAT_B, CAT_C, or CAT_D");
        };
        MroMelDeferral saved = melRepository.save(MroMelDeferral.builder()
                .aircraft(a)
                .melReference(req.getMelReference().trim().toUpperCase())
                .ataChapter(req.getAtaChapter())
                .defectDescription(req.getDefectDescription().trim())
                .category(cat)
                .deferredAt(now)
                .expiryAt(now.plusHours(hoursLimit))
                .operationalLimitations(req.getOperationalLimitations())
                .status("DEFERRED")
                .build());
        return toMelDTO(saved);
    }

    @Override
    @Transactional
    public MelResponse clearMel(Long melId, String username) {
        MroMelDeferral m = melRepository.findById(melId)
                .orElseThrow(() -> new ResourceNotFoundException("MEL deferral not found: " + melId));
        if ("CLEARED".equals(m.getStatus())) {
            throw new IllegalStateException("MEL deferral " + m.getMelReference() + " is already CLEARED.");
        }
        m.setStatus("CLEARED");
        m.setClearedBy(username);
        m.setClearedAt(LocalDateTime.now());
        return toMelDTO(melRepository.save(m));
    }

    // ── TASK CARDS & LICENSED MECHANIC SIGN-OFF ──────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<TaskCardResponse> listTaskCards(Long aircraftId, Long workOrderId) {
        List<MroTaskCard> list;
        if (aircraftId != null) {
            list = taskCardRepository.findByAircraft_IdOrderByIdDesc(aircraftId);
        } else if (workOrderId != null) {
            list = taskCardRepository.findByWorkOrderIdOrderByIdDesc(workOrderId);
        } else {
            list = taskCardRepository.findAllByOrderByIdDesc();
        }
        return list.stream().map(this::toTaskCardDTO).toList();
    }

    @Override
    @Transactional
    public TaskCardResponse createTaskCard(CreateTaskCardRequest req, String username) {
        MroAircraft a = findAircraftOrThrow(req.getAircraftId());
        String type = (req.getCardType() != null && !req.getCardType().isBlank())
                ? req.getCardType().trim().toUpperCase() : "ROUTINE";
        if (!"ROUTINE".equals(type) && !"NON_ROUTINE".equals(type)) {
            throw new IllegalArgumentException("cardType must be ROUTINE or NON_ROUTINE.");
        }
        if (req.getEstimatedHours() != null && req.getEstimatedHours().signum() < 0) {
            throw new IllegalArgumentException("Estimated hours cannot be negative.");
        }
        boolean nonRoutine = "NON_ROUTINE".equals(type);

        MroTaskCard saved = taskCardRepository.save(MroTaskCard.builder()
                .aircraft(a)
                .workOrderId(req.getWorkOrderId())
                .cardNumber(documentSequenceService.generate(nonRoutine ? "NRC-TC" : "TC"))
                .cardType(type)
                .title(req.getTitle().trim())
                .ataChapter(req.getAtaChapter())
                .workInstructions(req.getWorkInstructions())
                .customerApprovalStatus(nonRoutine ? "PENDING_CUSTOMER" : "NOT_REQUIRED")
                .estimatedHours(req.getEstimatedHours() != null ? req.getEstimatedHours() : BigDecimal.ONE)
                .actualHours(BigDecimal.ZERO)
                .status(nonRoutine ? "PENDING_APPROVAL" : "OPEN")
                .createdBy(username)
                .build());
        return toTaskCardDTO(saved);
    }

    @Override
    @Transactional
    public TaskCardResponse customerApproveTaskCard(Long cardId, CustomerApprovalRequest req, String username) {
        MroTaskCard tc = findTaskCardForUpdateOrThrow(cardId);
        if (!"NON_ROUTINE".equals(tc.getCardType())) {
            throw new IllegalStateException("Customer approval applies only to NON_ROUTINE task cards.");
        }
        if ("SIGNED_OFF".equals(tc.getStatus())) {
            throw new IllegalStateException("Task card " + tc.getCardNumber() + " is already SIGNED_OFF.");
        }
        boolean approved = Boolean.TRUE.equals(req.getApproved());
        tc.setCustomerApprovalStatus(approved ? "APPROVED" : "REJECTED");
        tc.setCustomerApprovedBy(req.getApproverName() != null && !req.getApproverName().isBlank()
                ? req.getApproverName().trim() : username);
        tc.setCustomerApprovedAt(LocalDateTime.now());
        if (approved && "PENDING_APPROVAL".equals(tc.getStatus())) {
            tc.setStatus("OPEN");
        }
        return toTaskCardDTO(taskCardRepository.save(tc));
    }

    @Override
    @Transactional
    public TaskCardResponse signOffTaskCard(Long cardId, SignOffTaskCardRequest req, String username) {
        MroTaskCard tc = findTaskCardForUpdateOrThrow(cardId);
        if ("SIGNED_OFF".equals(tc.getStatus())) {
            throw new IllegalStateException("Task card " + tc.getCardNumber() + " is already SIGNED_OFF.");
        }
        if ("NON_ROUTINE".equals(tc.getCardType()) && !"APPROVED".equals(tc.getCustomerApprovalStatus())) {
            throw new IllegalStateException(
                    "Non-routine task card requires Customer Approval before licensed mechanic sign-off (current: "
                            + tc.getCustomerApprovalStatus() + ").");
        }
        if (req.getActualHours() != null && req.getActualHours().signum() < 0) {
            throw new IllegalArgumentException("Actual hours cannot be negative.");
        }

        // Enforce Part 66 / A&P licence validity, expiry and aircraft type rating
        MroResourceClient.LicenceVerificationResult check = mroResourceClient.verifyMechanicLicence(
                req.getMechanicLicenceNo().trim(), tc.getAircraft().getAircraftType());
        if (!check.isValid()) {
            throw new IllegalStateException("Airworthiness sign-off blocked: " + check.getReason());
        }

        tc.setMechanicLicenceNo(check.getLicenceNumber());
        tc.setSignedOffBy(check.getHolderName() + " (" + username + ")");
        tc.setSignedOffAt(LocalDateTime.now());
        if (req.getActualHours() != null && req.getActualHours().signum() >= 0) {
            tc.setActualHours(req.getActualHours());
        } else if (tc.getActualHours().signum() == 0) {
            tc.setActualHours(tc.getEstimatedHours());
        }
        tc.setSignOffNotes(req.getSignOffNotes());
        tc.setStatus("SIGNED_OFF");
        return toTaskCardDTO(taskCardRepository.save(tc));
    }

    // ── HELPERS ──────────────────────────────────────────────────────────────

    private MroAircraft findAircraftOrThrow(Long id) {
        return aircraftRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Aircraft not found: " + id));
    }

    private MroTaskCard findTaskCardOrThrow(Long id) {
        return taskCardRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task card not found: " + id));
    }

    private MroTaskCard findTaskCardForUpdateOrThrow(Long id) {
        return taskCardRepository.findByIdForUpdate(id)
                .or(() -> taskCardRepository.findById(id))
                .orElseThrow(() -> new ResourceNotFoundException("Task card not found: " + id));
    }

    private AircraftResponse toAircraftDTO(MroAircraft a) {
        LocalDate today = LocalDate.now();
        List<CheckDueItem> dueList = new ArrayList<>();

        BigDecimal aDueHrs = a.getACheckLastHrs().add(BigDecimal.valueOf(a.getACheckIntervalHrs()));
        BigDecimal aRemHrs = aDueHrs.subtract(a.getAirframeHours());
        dueList.add(CheckDueItem.builder()
                .checkType("A_CHECK").basis("HOURS").remainingValue(aRemHrs)
                .status(aRemHrs.signum() <= 0 ? "OVERDUE" : (aRemHrs.compareTo(BigDecimal.valueOf(50)) <= 0 ? "DUE_SOON" : "OK"))
                .build());

        BigDecimal bDueHrs = a.getBCheckLastHrs().add(BigDecimal.valueOf(a.getBCheckIntervalHrs()));
        BigDecimal bRemHrs = bDueHrs.subtract(a.getAirframeHours());
        dueList.add(CheckDueItem.builder()
                .checkType("B_CHECK").basis("HOURS").remainingValue(bRemHrs)
                .status(bRemHrs.signum() <= 0 ? "OVERDUE" : (bRemHrs.compareTo(BigDecimal.valueOf(100)) <= 0 ? "DUE_SOON" : "OK"))
                .build());

        LocalDate cLast = a.getCCheckLastDate() != null ? a.getCCheckLastDate() : today;
        long cRemDays = ChronoUnit.DAYS.between(today, cLast.plusDays(a.getCCheckIntervalDays()));
        dueList.add(CheckDueItem.builder()
                .checkType("C_CHECK").basis("DAYS").remainingValue(BigDecimal.valueOf(cRemDays))
                .status(cRemDays <= 0 ? "OVERDUE" : (cRemDays <= 30 ? "DUE_SOON" : "OK"))
                .build());

        LocalDate dLast = a.getDCheckLastDate() != null ? a.getDCheckLastDate() : today;
        long dRemDays = ChronoUnit.DAYS.between(today, dLast.plusDays(a.getDCheckIntervalDays()));
        dueList.add(CheckDueItem.builder()
                .checkType("D_CHECK").basis("DAYS").remainingValue(BigDecimal.valueOf(dRemDays))
                .status(dRemDays <= 0 ? "OVERDUE" : (dRemDays <= 60 ? "DUE_SOON" : "OK"))
                .build());

        int openAdSb = (int) adSbRepository.findByAircraft_IdOrderByIdDesc(a.getId()).stream()
                .filter(d -> "OPEN".equals(d.getStatus()) || "RECURRING".equals(d.getStatus())).count();
        int activeMel = (int) melRepository.findByAircraft_IdOrderByDeferredAtDesc(a.getId()).stream()
                .filter(m -> "DEFERRED".equals(m.getStatus())).count();
        int openCards = (int) taskCardRepository.findByAircraft_IdOrderByIdDesc(a.getId()).stream()
                .filter(c -> !"SIGNED_OFF".equals(c.getStatus())).count();

        return AircraftResponse.builder()
                .id(a.getId())
                .tailNumber(a.getTailNumber())
                .aircraftType(a.getAircraftType())
                .msn(a.getMsn())
                .operatorName(a.getOperatorName())
                .airframeHours(a.getAirframeHours())
                .airframeCycles(a.getAirframeCycles())
                .engine1Hours(a.getEngine1Hours())
                .engine1Cycles(a.getEngine1Cycles())
                .engine2Hours(a.getEngine2Hours())
                .engine2Cycles(a.getEngine2Cycles())
                .apuHours(a.getApuHours())
                .apuCycles(a.getApuCycles())
                .aCheckIntervalHrs(a.getACheckIntervalHrs())
                .aCheckLastHrs(a.getACheckLastHrs())
                .bCheckIntervalHrs(a.getBCheckIntervalHrs())
                .bCheckLastHrs(a.getBCheckLastHrs())
                .cCheckIntervalDays(a.getCCheckIntervalDays())
                .cCheckLastDate(a.getCCheckLastDate())
                .dCheckIntervalDays(a.getDCheckIntervalDays())
                .dCheckLastDate(a.getDCheckLastDate())
                .status(a.getStatus())
                .notes(a.getNotes())
                .dueList(dueList)
                .openAdSbCount(openAdSb)
                .activeMelCount(activeMel)
                .openTaskCardsCount(openCards)
                .build();
    }

    private AdSbResponse toAdSbDTO(MroAdSbDirective d) {
        return AdSbResponse.builder()
                .id(d.getId())
                .aircraftId(d.getAircraft().getId())
                .directiveType(d.getDirectiveType())
                .referenceNumber(d.getReferenceNumber())
                .title(d.getTitle())
                .ataChapter(d.getAtaChapter())
                .effectiveDate(d.getEffectiveDate())
                .complianceLimitHours(d.getComplianceLimitHours())
                .complianceDueDate(d.getComplianceDueDate())
                .status(d.getStatus())
                .compliedAt(d.getCompliedAt())
                .compliedBy(d.getCompliedBy())
                .complianceNotes(d.getComplianceNotes())
                .build();
    }

    private MelResponse toMelDTO(MroMelDeferral m) {
        boolean isExpired = "DEFERRED".equals(m.getStatus()) && m.getExpiryAt().isBefore(LocalDateTime.now());
        return MelResponse.builder()
                .id(m.getId())
                .aircraftId(m.getAircraft().getId())
                .melReference(m.getMelReference())
                .ataChapter(m.getAtaChapter())
                .defectDescription(m.getDefectDescription())
                .category(m.getCategory())
                .deferredAt(m.getDeferredAt())
                .expiryAt(m.getExpiryAt())
                .operationalLimitations(m.getOperationalLimitations())
                .status(isExpired ? "EXPIRED" : m.getStatus())
                .expired(isExpired)
                .clearedBy(m.getClearedBy())
                .clearedAt(m.getClearedAt())
                .build();
    }

    private TaskCardResponse toTaskCardDTO(MroTaskCard tc) {
        return TaskCardResponse.builder()
                .id(tc.getId())
                .aircraftId(tc.getAircraft().getId())
                .tailNumber(tc.getAircraft().getTailNumber())
                .aircraftType(tc.getAircraft().getAircraftType())
                .workOrderId(tc.getWorkOrderId())
                .cardNumber(tc.getCardNumber())
                .cardType(tc.getCardType())
                .title(tc.getTitle())
                .ataChapter(tc.getAtaChapter())
                .workInstructions(tc.getWorkInstructions())
                .customerApprovalStatus(tc.getCustomerApprovalStatus())
                .customerApprovedBy(tc.getCustomerApprovedBy())
                .customerApprovedAt(tc.getCustomerApprovedAt())
                .estimatedHours(tc.getEstimatedHours())
                .actualHours(tc.getActualHours())
                .mechanicLicenceNo(tc.getMechanicLicenceNo())
                .signedOffBy(tc.getSignedOffBy())
                .signedOffAt(tc.getSignedOffAt())
                .signOffNotes(tc.getSignOffNotes())
                .status(tc.getStatus())
                .createdBy(tc.getCreatedBy())
                .createdAt(tc.getCreatedAt())
                .build();
    }
}
