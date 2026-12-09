package com.aerospace.inventory_service.security;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

// Who is signing, as read from the JWT (see CurrentUser.signer).
//   username    -> login id      e.g. "qa.priya"
//   displayName -> fullName claim e.g. "Priya Sharma" (falls back to username)
//   roles       -> JWT roles without the ROLE_ prefix
//
// MRB (AS9100 §8.7) needs one signer from each side:
//   QA side          : QA_INSPECTOR
//   Engineering side : PRODUCTION_ENGINEER, MANAGER, ADMIN
public record Signer(String username, String displayName, Set<String> roles) {

    public static final Set<String> QA_ROLES = Set.of("QA_INSPECTOR");
    public static final Set<String> ENGINEERING_ROLES = Set.of("PRODUCTION_ENGINEER", "MANAGER", "ADMIN");

    public boolean isQa() {
        return isQa(roles);
    }

    public boolean isEngineering() {
        return isEngineering(roles);
    }

    public static boolean isQa(Set<String> roles) {
        return roles != null && roles.stream().anyMatch(QA_ROLES::contains);
    }

    public static boolean isEngineering(Set<String> roles) {
        return roles != null && roles.stream().anyMatch(ENGINEERING_ROLES::contains);
    }

    // Stored on the NCR as "MANAGER,QA_INSPECTOR" (sorted, so the same roles always give the same text).
    public String rolesCsv() {
        return roles == null ? "" : String.join(",", new TreeSet<>(roles));
    }

    public static Set<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Set.of();
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }
}
