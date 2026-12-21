package com.aerospace.production_resource_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.production_resource_service.common.ApiResponse;
import com.aerospace.production_resource_service.entity.Employee;
import com.aerospace.production_resource_service.entity.MechanicLicence;
import com.aerospace.production_resource_service.exception.ResourceNotFoundException;
import com.aerospace.production_resource_service.repository.EmployeeRepository;
import com.aerospace.production_resource_service.repository.MechanicLicenceRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/v1/resources/licences")
@RequiredArgsConstructor
public class MechanicLicenceController {

    private final MechanicLicenceRepository licenceRepository;
    private final EmployeeRepository employeeRepository;

    @PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','MAINTENANCE_ENGINEER','PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @GetMapping
    public ResponseEntity<ApiResponse<List<LicenceResponse>>> list(
            @RequestParam(required = false) Long employeeId) {
        List<MechanicLicence> items = employeeId != null
                ? licenceRepository.findByEmployee_IdOrderByExpiryDateDesc(employeeId)
                : licenceRepository.findAll();
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", items.stream().map(this::toDTO).toList()));
    }

    private static final java.util.Set<String> ALLOWED_AUTHORITIES =
            java.util.Set.of("FAA_AP", "EASA_PART66", "DGCA_AME");
    private static final java.util.Set<String> ALLOWED_LICENCE_STATUSES =
            java.util.Set.of("ACTIVE", "SUSPENDED", "EXPIRED", "REVOKED");

    @Audited(action = "CREATE", entityType = "MechanicLicence")
    @PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','MAINTENANCE_ENGINEER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<LicenceResponse>> register(@Valid @RequestBody LicenceRequest req) {
        Employee emp = employeeRepository.findById(req.getEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + req.getEmployeeId()));
        String num = req.getLicenceNumber().trim().toUpperCase();
        if (licenceRepository.existsByLicenceNumberIgnoreCase(num)) {
            throw new IllegalStateException("Licence number already registered: " + num);
        }
        String authority = req.getAuthority().trim().toUpperCase();
        if (!ALLOWED_AUTHORITIES.contains(authority)) {
            throw new IllegalArgumentException("Authority must be one of FAA_AP, EASA_PART66, DGCA_AME.");
        }
        if (req.getExpiryDate().isBefore(req.getIssueDate())) {
            throw new IllegalArgumentException("Expiry date cannot be before issue date.");
        }
        MechanicLicence saved = licenceRepository.save(MechanicLicence.builder()
                .employee(emp)
                .licenceNumber(num)
                .authority(authority)
                .licenceCategory(req.getLicenceCategory().trim().toUpperCase())
                .typeRatings(req.getTypeRatings() != null ? req.getTypeRatings().trim().toUpperCase() : null)
                .issueDate(req.getIssueDate())
                .expiryDate(req.getExpiryDate())
                .status(req.getExpiryDate().isBefore(LocalDate.now()) ? "EXPIRED" : "ACTIVE")
                .remarks(req.getRemarks())
                .build());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("LICENCE_REGISTERED", toDTO(saved)));
    }

    @PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','MAINTENANCE_ENGINEER','MANAGER','ADMIN')")
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<LicenceResponse>> updateStatus(
            @PathVariable Long id, @RequestParam String status) {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("Licence status is required.");
        }
        String next = status.trim().toUpperCase();
        if (!ALLOWED_LICENCE_STATUSES.contains(next)) {
            throw new IllegalArgumentException("Invalid licence status '" + status
                    + "'. Allowed: ACTIVE, SUSPENDED, EXPIRED, REVOKED.");
        }
        MechanicLicence lic = licenceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Mechanic licence not found: " + id));
        if ("ACTIVE".equals(next) && lic.getExpiryDate().isBefore(LocalDate.now())) {
            throw new IllegalStateException("Cannot reactivate an expired licence (expired " + lic.getExpiryDate() + ").");
        }
        lic.setStatus(next);
        return ResponseEntity.ok(new ApiResponse<>("LICENCE_UPDATED", toDTO(licenceRepository.save(lic))));
    }

    /** Used by Part 145 MRO sign-off & Release Certificates to enforce type-rating & expiry checks. */
    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/verify")
    public ResponseEntity<ApiResponse<LicenceVerificationResponse>> verify(
            @RequestParam String licenceNumber,
            @RequestParam(required = false) String aircraftType) {
        MechanicLicence lic = licenceRepository.findByLicenceNumberIgnoreCase(licenceNumber.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Unknown mechanic licence: " + licenceNumber));

        boolean expired = lic.getExpiryDate().isBefore(LocalDate.now()) || "EXPIRED".equalsIgnoreCase(lic.getStatus());
        boolean suspended = "SUSPENDED".equalsIgnoreCase(lic.getStatus());
        boolean revoked = "REVOKED".equalsIgnoreCase(lic.getStatus());
        boolean typeMatched = true;
        if (aircraftType != null && !aircraftType.isBlank()) {
            String target = aircraftType.trim().toUpperCase();
            String ratings = lic.getTypeRatings() != null ? lic.getTypeRatings().toUpperCase() : "";
            typeMatched = Arrays.stream(ratings.split("[,;/\\s]+"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .anyMatch(r -> r.equals("*") || r.equals("ALL") || r.equals(target));
        }

        boolean valid = !expired && !suspended && !revoked && "ACTIVE".equalsIgnoreCase(lic.getStatus()) && typeMatched;
        String reason = valid ? "VALID"
                : revoked ? "Licence " + lic.getLicenceNumber() + " is REVOKED."
                : suspended ? "Licence " + lic.getLicenceNumber() + " is SUSPENDED."
                : expired ? "Licence " + lic.getLicenceNumber() + " EXPIRED on " + lic.getExpiryDate() + "."
                : !typeMatched ? "Licence " + lic.getLicenceNumber() + " (" + lic.getTypeRatings()
                        + ") does not carry type rating for " + aircraftType + "."
                : "Licence status is " + lic.getStatus();

        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", LicenceVerificationResponse.builder()
                .valid(valid)
                .reason(reason)
                .licenceNumber(lic.getLicenceNumber())
                .holderName(lic.getEmployee().getName())
                .holderEmployeeCode(lic.getEmployee().getEmployeeCode())
                .authority(lic.getAuthority())
                .licenceCategory(lic.getLicenceCategory())
                .typeRatings(lic.getTypeRatings())
                .expiryDate(lic.getExpiryDate())
                .build()));
    }

    private LicenceResponse toDTO(MechanicLicence l) {
        boolean isExpired = l.getExpiryDate().isBefore(LocalDate.now());
        return LicenceResponse.builder()
                .id(l.getId())
                .employeeId(l.getEmployee().getId())
                .employeeName(l.getEmployee().getName())
                .employeeCode(l.getEmployee().getEmployeeCode())
                .licenceNumber(l.getLicenceNumber())
                .authority(l.getAuthority())
                .licenceCategory(l.getLicenceCategory())
                .typeRatings(l.getTypeRatings())
                .issueDate(l.getIssueDate())
                .expiryDate(l.getExpiryDate())
                .status(isExpired && "ACTIVE".equals(l.getStatus()) ? "EXPIRED" : l.getStatus())
                .expired(isExpired)
                .remarks(l.getRemarks())
                .build();
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class LicenceRequest {
        @NotNull private Long employeeId;
        @NotBlank private String licenceNumber;
        @NotBlank private String authority;
        @NotBlank private String licenceCategory;
        private String typeRatings;
        @NotNull private LocalDate issueDate;
        @NotNull private LocalDate expiryDate;
        private String remarks;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LicenceResponse {
        private Long id;
        private Long employeeId;
        private String employeeName;
        private String employeeCode;
        private String licenceNumber;
        private String authority;
        private String licenceCategory;
        private String typeRatings;
        private LocalDate issueDate;
        private LocalDate expiryDate;
        private String status;
        private boolean expired;
        private String remarks;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LicenceVerificationResponse {
        private boolean valid;
        private String reason;
        private String licenceNumber;
        private String holderName;
        private String holderEmployeeCode;
        private String authority;
        private String licenceCategory;
        private String typeRatings;
        private LocalDate expiryDate;
    }
}
