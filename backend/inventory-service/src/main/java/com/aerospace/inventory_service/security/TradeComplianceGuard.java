package com.aerospace.inventory_service.security;

import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.exception.ExportControlAccessDeniedException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Enforces Step 5A Export Control / ITAR / EAR technical data access checks
 * using the verified JWT clearance claims of the caller.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TradeComplianceGuard {

    private final JwtUtil jwtUtil;

    public boolean canAccessPart(Part part) {
        try {
            assertCanAccessTechnicalData(part);
            return true;
        } catch (ExportControlAccessDeniedException ex) {
            return false;
        }
    }

    public void assertCanAccessTechnicalData(Part part) {
        if (part == null) return;
        String regime = part.getExportControlRegime() != null
                ? part.getExportControlRegime().trim().toUpperCase() : "NONE";
        String requiredClearance = part.getMinimumClearanceLevel() != null
                ? part.getMinimumClearanceLevel().trim().toUpperCase() : "STANDARD";

        boolean isRestricted = part.isExportControlled()
                || "ITAR".equals(regime)
                || "EAR".equals(regime)
                || "ITAR_RESTRICTED".equals(requiredClearance)
                || "EXPORT_CONTROLLED".equals(requiredClearance);
        if (!isRestricted) {
            return;
        }

        CallerClearance caller = resolveCallerClearance();
        boolean isItar = "ITAR".equals(regime) || "ITAR_RESTRICTED".equals(requiredClearance);

        if (isItar) {
            boolean allowed = caller.itarAuthorized() || "ITAR_RESTRICTED".equalsIgnoreCase(caller.clearance());
            if (!allowed) {
                String code = part.getEccnOrUsmlCode() != null && !part.getEccnOrUsmlCode().isBlank()
                        ? " [" + part.getEccnOrUsmlCode() + "]" : "";
                log.warn("ITAR access blocked: part={} ({}), regime={}, callerClearance={}, itarAuthorized={}",
                        part.getSkuCode(), part.getId(), regime, caller.clearance(), caller.itarAuthorized());
                throw new ExportControlAccessDeniedException(
                        "ITAR Export Control Denied: Part " + part.getSkuCode() + " (" + part.getName() + ")" + code
                                + " requires ITAR_RESTRICTED clearance or ITAR authorization. Your current clearance is "
                                + caller.clearance() + ".");
            }
            return;
        }

        boolean allowed = caller.itarAuthorized()
                || "ITAR_RESTRICTED".equalsIgnoreCase(caller.clearance())
                || "EXPORT_CONTROLLED".equalsIgnoreCase(caller.clearance());
        if (!allowed) {
            String code = part.getEccnOrUsmlCode() != null && !part.getEccnOrUsmlCode().isBlank()
                    ? " [" + part.getEccnOrUsmlCode() + "]" : "";
            log.warn("EAR export-control access blocked: part={} ({}), regime={}, callerClearance={}",
                    part.getSkuCode(), part.getId(), regime, caller.clearance());
            throw new ExportControlAccessDeniedException(
                    "Export Control Denied (" + (regime.equals("NONE") ? "EAR" : regime) + "): Part "
                            + part.getSkuCode() + " (" + part.getName() + ")" + code
                            + " requires EXPORT_CONTROLLED or higher clearance. Your current clearance is "
                            + caller.clearance() + ".");
        }
    }

    private CallerClearance resolveCallerClearance() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes sra)) {
            return new CallerClearance("STANDARD", false);
        }
        HttpServletRequest request = sra.getRequest();
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return new CallerClearance("STANDARD", false);
        }
        String token = authHeader.substring(7);
        try {
            return new CallerClearance(
                    jwtUtil.extractSecurityClearance(token),
                    jwtUtil.extractItarAuthorized(token));
        } catch (Exception ex) {
            return new CallerClearance("STANDARD", false);
        }
    }

    private record CallerClearance(String clearance, boolean itarAuthorized) {}
}
