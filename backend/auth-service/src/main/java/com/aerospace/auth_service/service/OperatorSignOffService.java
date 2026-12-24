package com.aerospace.auth_service.service;

import com.aerospace.auth_service.dto.OperatorCosignRequest;
import com.aerospace.auth_service.dto.OperatorCosignResponse;
import com.aerospace.auth_service.dto.UserResponse;
import com.aerospace.auth_service.entity.Role;
import com.aerospace.auth_service.entity.User;
import com.aerospace.auth_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * AS9100 dual sign-off, operator half. The QA inspector is already proven by their own
 * login session; this proves the OPERATOR really is a different, real, shop-floor person
 * by checking the operator's own password (entered via username or a scanned badge) and
 * role, then issues a short-lived co-sign token that qa-service verifies with the shared
 * JWT secret.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OperatorSignOffService {

    static final long SIGNOFF_TOKEN_TTL_MS = 5 * 60 * 1000L; // 5 minutes

    // Roles that physically do / handle the work being released, so may sign as "operator":
    //  - STORE_KEEPER          receives material and raises the GRN batches QA inspects
    //  - WAREHOUSE_OPERATOR    inwards stock from GRNs, handles / dispatches material
    //  - PRODUCTION_ENGINEER   runs work orders and issues material to production
    //  - PRODUCTION_SUPERVISOR shop-floor lead (shifts, machines, tooling)
    // Deliberately NOT included: QA_INSPECTOR / MANAGER / ADMIN (they make the QA decision —
    // allowing them as operator weakens the two-person rule), MAINTENANCE_ENGINEER (works
    // on machines, not on the parts being released) and all office roles.
    // Override with app.signoff.operator-roles in application.yml if the business changes.
    static final List<String> DEFAULT_OPERATOR_ROLES =
            List.of("PRODUCTION_ENGINEER", "WAREHOUSE_OPERATOR", "STORE_KEEPER", "PRODUCTION_SUPERVISOR");

    @Value("${app.signoff.operator-roles:PRODUCTION_ENGINEER,WAREHOUSE_OPERATOR,STORE_KEEPER,PRODUCTION_SUPERVISOR}")
    private List<String> operatorRoles = DEFAULT_OPERATOR_ROLES;

    @Value("${app.signoff.rii-roles:QA_INSPECTOR,PRODUCTION_SUPERVISOR,PRODUCTION_ENGINEER,MANAGER,ADMIN}")
    private List<String> riiRoles = List.of(
            "QA_INSPECTOR", "PRODUCTION_SUPERVISOR", "PRODUCTION_ENGINEER", "MANAGER", "ADMIN");

    // One message for "no such user/badge" and "wrong password" so the endpoint can't be
    // used to discover which usernames or badge numbers exist. Deliberately NOT a
    // BadCredentialsException: that maps to HTTP 401, which the frontend could treat as
    // "the QA user's own session expired".
    private static final String INVALID = "Operator verification failed: invalid username/badge or password.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final AuthService authService;

    @Transactional
    public OperatorCosignResponse cosign(OperatorCosignRequest request, String qaUsername) {
        boolean byBadge = notBlank(request.getBadgeNumber());
        if (!byBadge && !notBlank(request.getUsername())) {
            throw new IllegalArgumentException("Enter the operator's username or scan their badge.");
        }

        Optional<User> found = byBadge
                ? userRepository.findByBadgeNumber(normalizeBadge(request.getBadgeNumber()))
                : userRepository.findByUsername(request.getUsername().trim());
        User operator = found.orElseThrow(() -> new IllegalArgumentException(INVALID));

        if (operator.getLockedUntil() != null && operator.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Operator account is temporarily locked after repeated failed attempts. Try again after "
                    + operator.getLockedUntil() + ".");
        }
        if (!passwordEncoder.matches(request.getPassword(), operator.getPassword())) {
            authService.registerFailedLogin(operator); // same lockout as normal login
            throw new IllegalArgumentException(INVALID);
        }
        // Everything below is only revealed AFTER the operator proved their password
        if (!operator.isEnabled()) {
            throw new IllegalStateException("Operator account is disabled.");
        }
        if (operator.getSupplierId() != null) {
            throw new IllegalArgumentException("Supplier portal accounts cannot sign off shop-floor work.");
        }
        if (operator.getUsername().equalsIgnoreCase(qaUsername)) {
            throw new IllegalArgumentException(
                    "AS9100 Separation of Duties: the operator cannot be the same person as the logged-in QA inspector.");
        }
        boolean hasOperatorRole = operator.getRoles().stream()
                .map(Role::getName)
                .anyMatch(r -> operatorRoles.stream().anyMatch(allowed -> allowed.trim().equalsIgnoreCase(r)));
        if (!hasOperatorRole) {
            throw new IllegalArgumentException("User " + operator.getUsername()
                    + " is not allowed to sign off shop-floor work. Allowed roles: "
                    + String.join(", ", operatorRoles) + ".");
        }
        if (operator.getFailedLoginAttempts() != null && operator.getFailedLoginAttempts() != 0) {
            operator.setFailedLoginAttempts(0);
            userRepository.save(operator);
        }

        String token = jwtTokenService.generateOperatorSignOffToken(
                operator.getUsername(), operator.getFullName(), operator.getBadgeNumber(), qaUsername,
                request.getPartId(), request.getBatchNumber(), SIGNOFF_TOKEN_TTL_MS);
        log.info("Operator co-sign issued: operator={} (via {}), qaInspector={}, part={}, batch={}",
                operator.getUsername(), byBadge ? "badge" : "login", qaUsername,
                request.getPartId(), request.getBatchNumber());

        return OperatorCosignResponse.builder()
                .signOffToken(token)
                .username(operator.getUsername())
                .fullName(operator.getFullName())
                .badgeNumber(operator.getBadgeNumber())
                .expiresAt(Instant.now().plusMillis(SIGNOFF_TOKEN_TTL_MS))
                .build();
    }

    @Transactional
    public OperatorCosignResponse riiCosign(com.aerospace.auth_service.dto.RiiCosignRequest request, String requestedBy) {
        boolean byBadge = notBlank(request.getBadgeNumber());
        if (!byBadge && !notBlank(request.getUsername())) {
            throw new IllegalArgumentException("Enter the RII inspector's username or scan their badge.");
        }

        Optional<User> found = byBadge
                ? userRepository.findByBadgeNumber(normalizeBadge(request.getBadgeNumber()))
                : userRepository.findByUsername(request.getUsername().trim());
        User inspector = found.orElseThrow(() -> new IllegalArgumentException(INVALID));

        if (inspector.getLockedUntil() != null && inspector.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Inspector account is temporarily locked after repeated failed attempts. Try again after "
                    + inspector.getLockedUntil() + ".");
        }
        if (!passwordEncoder.matches(request.getPassword(), inspector.getPassword())) {
            authService.registerFailedLogin(inspector);
            throw new IllegalArgumentException(INVALID);
        }
        if (!inspector.isEnabled()) {
            throw new IllegalStateException("RII inspector account is disabled.");
        }
        if (inspector.getSupplierId() != null) {
            throw new IllegalArgumentException("Supplier portal accounts cannot issue RII stamps.");
        }
        if (inspector.getUsername().equalsIgnoreCase(requestedBy)) {
            throw new IllegalArgumentException(
                    "RII Separation of Duties: the independent second stamp must be performed by a DIFFERENT person than the one completing the stage.");
        }
        boolean hasRiiRole = inspector.getRoles().stream()
                .map(Role::getName)
                .anyMatch(r -> riiRoles.stream().anyMatch(allowed -> allowed.trim().equalsIgnoreCase(r)));
        if (!hasRiiRole) {
            throw new IllegalArgumentException("User " + inspector.getUsername()
                    + " is not authorized for RII buy-off. Allowed roles: "
                    + String.join(", ", riiRoles) + ".");
        }
        if (inspector.getFailedLoginAttempts() != null && inspector.getFailedLoginAttempts() != 0) {
            inspector.setFailedLoginAttempts(0);
            userRepository.save(inspector);
        }

        String token = jwtTokenService.generateRiiSignOffToken(
                inspector.getUsername(), inspector.getFullName(), inspector.getBadgeNumber(),
                requestedBy, request.getOrderId(), request.getStageLogId(), SIGNOFF_TOKEN_TTL_MS);
        log.info("RII second-stamp token issued: inspector={} (via {}), requestedBy={}, order={}, stage={}",
                inspector.getUsername(), byBadge ? "badge" : "login", requestedBy,
                request.getOrderId(), request.getStageLogId());

        return OperatorCosignResponse.builder()
                .signOffToken(token)
                .username(inspector.getUsername())
                .fullName(inspector.getFullName())
                .badgeNumber(inspector.getBadgeNumber())
                .expiresAt(Instant.now().plusMillis(SIGNOFF_TOKEN_TTL_MS))
                .build();
    }

    /** Admin: set / change / clear a user's full name, badge number, and Step 5A trade clearance. */
    @Transactional
    public UserResponse updateProfile(Long userId, String rawFullName, String rawBadge) {
        return updateProfile(userId, rawFullName, rawBadge, null, null, null);
    }

    @Transactional
    public UserResponse updateProfile(Long userId, String rawFullName, String rawBadge,
                                      String rawCitizenship, String rawClearance, Boolean itarAuthorized) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        String badge = notBlank(rawBadge) ? normalizeBadge(rawBadge) : null;
        if (badge != null && userRepository.existsByBadgeNumberAndIdNot(badge, userId)) {
            throw new IllegalArgumentException("Badge " + badge + " is already assigned to another user.");
        }
        user.setBadgeNumber(badge);
        user.setFullName(notBlank(rawFullName) ? rawFullName.trim() : null);
        if (rawCitizenship != null) {
            user.setCitizenshipCountry(notBlank(rawCitizenship) ? rawCitizenship.trim().toUpperCase() : null);
        }
        if (rawClearance != null) {
            user.setSecurityClearance(AuthService.normalizeClearance(rawClearance));
        }
        if (itarAuthorized != null) {
            user.setItarAuthorized(itarAuthorized);
        }
        User saved = userRepository.save(user);
        return AuthService.toUserResponse(saved);
    }

    static String normalizeBadge(String badge) {
        return badge.trim().toUpperCase();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
