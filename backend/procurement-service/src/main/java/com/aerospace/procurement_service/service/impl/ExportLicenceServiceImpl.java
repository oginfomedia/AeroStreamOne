package com.aerospace.procurement_service.service.impl;

import com.aerospace.procurement_service.dto.ExportLicenceRequest;
import com.aerospace.procurement_service.dto.ExportLicenceResponse;
import com.aerospace.procurement_service.entity.ExportLicence;
import com.aerospace.procurement_service.exception.DuplicateResourceException;
import com.aerospace.procurement_service.exception.ResourceNotFoundException;
import com.aerospace.procurement_service.repository.ExportLicenceRepository;
import com.aerospace.procurement_service.service.ExportLicenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ExportLicenceServiceImpl implements ExportLicenceService {

    private static final Set<String> ALLOWED_TYPES = Set.of("DSP_5", "DSP_73", "TAA", "BIS_EAR", "EXEMPTION");
    private static final Set<String> ALLOWED_REGIMES = Set.of("ITAR", "EAR");
    private static final Set<String> ALLOWED_SCREENING = Set.of("PENDING", "CLEAR", "HOLD", "DENIED");
    private static final Set<String> ALLOWED_STATUS = Set.of("ACTIVE", "EXPIRED", "SUSPENDED", "CLOSED");

    private final ExportLicenceRepository licenceRepository;

    @Override
    @Transactional(readOnly = true)
    public List<ExportLicenceResponse> listAll() {
        return licenceRepository.findAllByOrderByExpiryDateAsc().stream()
                .map(this::toDTO)
                .toList();
    }

    @Override
    @Transactional
    public ExportLicenceResponse create(ExportLicenceRequest request) {
        String num = request.getLicenceNumber().trim().toUpperCase();
        if (licenceRepository.existsByLicenceNumberIgnoreCase(num)) {
            throw new DuplicateResourceException("Export licence " + num + " already exists.");
        }
        ExportLicence licence = new ExportLicence();
        if (request.getAuthorizedQty() != null && request.getAuthorizedQty() < licence.getUsedQty()) {
            throw new IllegalStateException("Authorized quantity (" + request.getAuthorizedQty()
                    + ") cannot be reduced below already reserved quantity (" + licence.getUsedQty() + ").");
        }
        if (request.getAuthorizedValue() != null && request.getAuthorizedValue().compareTo(licence.getUsedValue()) < 0) {
            throw new IllegalStateException("Authorized value (" + request.getAuthorizedValue()
                    + ") cannot be reduced below already reserved value (" + licence.getUsedValue() + ").");
        }
        applyRequest(licence, request, num);
        return toDTO(licenceRepository.save(licence));
    }

    @Override
    @Transactional
    public ExportLicenceResponse update(Long id, ExportLicenceRequest request) {
        ExportLicence licence = licenceRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Export licence not found: " + id));
        String num = request.getLicenceNumber().trim().toUpperCase();
        if (!licence.getLicenceNumber().equalsIgnoreCase(num)
                && licenceRepository.existsByLicenceNumberIgnoreCase(num)) {
            throw new DuplicateResourceException("Export licence " + num + " already exists.");
        }
        if (request.getAuthorizedQty() != null && request.getAuthorizedQty() < licence.getUsedQty()) {
            throw new IllegalStateException("Authorized quantity (" + request.getAuthorizedQty()
                    + ") cannot be reduced below already reserved quantity (" + licence.getUsedQty() + ").");
        }
        if (request.getAuthorizedValue() != null && request.getAuthorizedValue().compareTo(licence.getUsedValue()) < 0) {
            throw new IllegalStateException("Authorized value (" + request.getAuthorizedValue()
                    + ") cannot be reduced below already reserved value (" + licence.getUsedValue() + ").");
        }
        applyRequest(licence, request, num);
        return toDTO(licenceRepository.save(licence));
    }

    @Override
    @Transactional
    public ExportLicenceResponse updateScreening(Long id, String screeningStatus, String screeningNotes) {
        ExportLicence licence = licenceRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Export licence not found: " + id));
        String status = screeningStatus == null ? "" : screeningStatus.trim().toUpperCase();
        if (!ALLOWED_SCREENING.contains(status)) {
            throw new IllegalArgumentException("Invalid screening status '" + screeningStatus + "'. Allowed: PENDING, CLEAR, HOLD, DENIED.");
        }
        licence.setScreeningStatus(status);
        licence.setEndUserScreened(!"PENDING".equals(status));
        licence.setScreeningNotes(blankToNull(screeningNotes));
        return toDTO(licenceRepository.save(licence));
    }

    @Override
    @Transactional
    public ExportLicence reserveQuotaForPo(Long licenceId, int qty, BigDecimal value, String destinationCountry) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Reserved quantity must be positive.");
        }
        if (value != null && value.signum() < 0) {
            throw new IllegalArgumentException("Reserved value cannot be negative.");
        }
        ExportLicence licence = licenceRepository.lockById(licenceId)
                .orElseThrow(() -> new ResourceNotFoundException("Export licence not found: " + licenceId));

        validateLicenceActiveAndUnexpired(licence);

        if ("DENIED".equalsIgnoreCase(licence.getScreeningStatus()) || "HOLD".equalsIgnoreCase(licence.getScreeningStatus())) {
            throw new IllegalStateException("Export Control Block: End-user screening for licence "
                    + licence.getLicenceNumber() + " is " + licence.getScreeningStatus()
                    + (licence.getScreeningNotes() != null ? " (" + licence.getScreeningNotes() + ")" : "") + ".");
        }

        if (licence.getDestinationCountry() != null && !licence.getDestinationCountry().isBlank()
                && destinationCountry != null && !destinationCountry.isBlank()
                && !licence.getDestinationCountry().trim().equalsIgnoreCase(destinationCountry.trim())) {
            throw new IllegalStateException("Export Licence Block: Licence " + licence.getLicenceNumber()
                    + " authorizes destination '" + licence.getDestinationCountry()
                    + "', not '" + destinationCountry.trim().toUpperCase() + "'.");
        }

        if (licence.getAuthorizedQty() != null && (licence.getUsedQty() + qty) > licence.getAuthorizedQty()) {
            int remaining = Math.max(0, licence.getAuthorizedQty() - licence.getUsedQty());
            throw new IllegalStateException("Export Licence Block: Quantity quota exceeded on "
                    + licence.getLicenceNumber() + " (requested " + qty + ", remaining " + remaining + ").");
        }

        BigDecimal safeVal = value != null ? value : BigDecimal.ZERO;
        if (licence.getAuthorizedValue() != null
                && licence.getUsedValue().add(safeVal).compareTo(licence.getAuthorizedValue()) > 0) {
            BigDecimal remainingVal = licence.getAuthorizedValue().subtract(licence.getUsedValue()).max(BigDecimal.ZERO);
            throw new IllegalStateException("Export Licence Block: Value quota exceeded on "
                    + licence.getLicenceNumber() + " (requested " + safeVal + " " + licence.getCurrency()
                    + ", remaining " + remainingVal + " " + licence.getCurrency() + ").");
        }

        licence.setUsedQty(licence.getUsedQty() + qty);
        licence.setUsedValue(licence.getUsedValue().add(safeVal));
        return licenceRepository.save(licence);
    }

    @Override
    @Transactional
    public void releaseQuotaForPo(Long licenceId, int reservedQty, BigDecimal reservedValue) {
        if (licenceId == null) return;
        licenceRepository.lockById(licenceId).ifPresent(licence -> {
            licence.setUsedQty(Math.max(0, licence.getUsedQty() - Math.max(0, reservedQty)));
            BigDecimal relVal = reservedValue != null ? reservedValue : BigDecimal.ZERO;
            licence.setUsedValue(licence.getUsedValue().subtract(relVal).max(BigDecimal.ZERO));
            licenceRepository.save(licence);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public void assertValidForDispatch(Long licenceId) {
        if (licenceId == null) return;
        ExportLicence licence = licenceRepository.findById(licenceId)
                .orElseThrow(() -> new ResourceNotFoundException("Export licence not found: " + licenceId));
        validateLicenceActiveAndUnexpired(licence);
        if (!"CLEAR".equalsIgnoreCase(licence.getScreeningStatus())) {
            throw new IllegalStateException("Export Control Block: End-user screening on licence "
                    + licence.getLicenceNumber() + " must be CLEAR before sending PO to vendor (current: "
                    + licence.getScreeningStatus() + ").");
        }
    }

    private static void validateLicenceActiveAndUnexpired(ExportLicence licence) {
        if (!"ACTIVE".equalsIgnoreCase(licence.getStatus())) {
            throw new IllegalStateException("Export Licence Block: Licence " + licence.getLicenceNumber()
                    + " is " + licence.getStatus() + ".");
        }
        if (licence.getExpiryDate() != null && licence.getExpiryDate().isBefore(LocalDate.now())) {
            throw new IllegalStateException("Export Licence Block: Licence " + licence.getLicenceNumber()
                    + " expired on " + licence.getExpiryDate() + ".");
        }
    }

    private static void applyRequest(ExportLicence licence, ExportLicenceRequest req, String normalizedNumber) {
        String type = req.getLicenceType().trim().toUpperCase();
        if (!ALLOWED_TYPES.contains(type)) {
            throw new IllegalArgumentException("Invalid licenceType: " + req.getLicenceType());
        }
        String regime = req.getRegime().trim().toUpperCase();
        if (!ALLOWED_REGIMES.contains(regime)) {
            throw new IllegalArgumentException("Invalid regime: " + req.getRegime() + " (must be ITAR or EAR)");
        }
        String screening = req.getScreeningStatus() != null && !req.getScreeningStatus().isBlank()
                ? req.getScreeningStatus().trim().toUpperCase() : "PENDING";
        if (!ALLOWED_SCREENING.contains(screening)) {
            throw new IllegalArgumentException("Invalid screeningStatus: " + screening);
        }
        String status = req.getStatus() != null && !req.getStatus().isBlank()
                ? req.getStatus().trim().toUpperCase() : "ACTIVE";
        if (!ALLOWED_STATUS.contains(status)) {
            throw new IllegalArgumentException("Invalid status: " + status);
        }

        if (req.getIssueDate() != null && req.getExpiryDate().isBefore(req.getIssueDate())) {
            throw new IllegalArgumentException("Expiry date cannot be before issue date.");
        }
        licence.setLicenceNumber(normalizedNumber);
        licence.setLicenceType(type);
        licence.setRegime(regime);
        licence.setAuthority(blankToNull(req.getAuthority()));
        licence.setEccnOrUsmlCategory(blankToNull(req.getEccnOrUsmlCategory()));
        licence.setDestinationCountry(req.getDestinationCountry() != null && !req.getDestinationCountry().isBlank()
                ? req.getDestinationCountry().trim().toUpperCase() : null);
        licence.setEndUserName(blankToNull(req.getEndUserName()));
        licence.setScreeningStatus(screening);
        licence.setEndUserScreened(req.getEndUserScreened() != null ? req.getEndUserScreened() : !"PENDING".equals(screening));
        licence.setScreeningNotes(blankToNull(req.getScreeningNotes()));
        licence.setAuthorizedQty(req.getAuthorizedQty());
        licence.setAuthorizedValue(req.getAuthorizedValue());
        licence.setCurrency(req.getCurrency() != null && !req.getCurrency().isBlank()
                ? req.getCurrency().trim().toUpperCase() : "USD");
        licence.setIssueDate(req.getIssueDate());
        licence.setExpiryDate(req.getExpiryDate());
        licence.setStatus(status);
        licence.setNotes(blankToNull(req.getNotes()));
    }

    private ExportLicenceResponse toDTO(ExportLicence e) {
        Integer remainingQty = e.getAuthorizedQty() != null
                ? Math.max(0, e.getAuthorizedQty() - e.getUsedQty()) : null;
        BigDecimal remainingVal = e.getAuthorizedValue() != null
                ? e.getAuthorizedValue().subtract(e.getUsedValue()).max(BigDecimal.ZERO) : null;
        boolean expired = e.getExpiryDate() != null && e.getExpiryDate().isBefore(LocalDate.now());
        return ExportLicenceResponse.builder()
                .id(e.getId())
                .licenceNumber(e.getLicenceNumber())
                .licenceType(e.getLicenceType())
                .regime(e.getRegime())
                .authority(e.getAuthority())
                .eccnOrUsmlCategory(e.getEccnOrUsmlCategory())
                .destinationCountry(e.getDestinationCountry())
                .endUserName(e.getEndUserName())
                .endUserScreened(e.isEndUserScreened())
                .screeningStatus(e.getScreeningStatus())
                .screeningNotes(e.getScreeningNotes())
                .authorizedQty(e.getAuthorizedQty())
                .usedQty(e.getUsedQty())
                .remainingQty(remainingQty)
                .authorizedValue(e.getAuthorizedValue())
                .usedValue(e.getUsedValue())
                .remainingValue(remainingVal)
                .currency(e.getCurrency())
                .issueDate(e.getIssueDate())
                .expiryDate(e.getExpiryDate())
                .status(e.getStatus())
                .expired(expired)
                .notes(e.getNotes())
                .createdBy(e.getCreatedBy())
                .createdAt(e.getCreatedAt())
                .build();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
