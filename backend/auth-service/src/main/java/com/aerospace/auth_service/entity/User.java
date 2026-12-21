package com.aerospace.auth_service.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "users")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String username;

    @Column(nullable = false)
    private String password;

    @Column(unique = true, nullable = false)
    private String email;

    @Builder.Default
    @Column(nullable = false)
    private Boolean enabled = true;

    //set on.y for role 'supplier' - the procurement service supplier record this login
    //belongs to. Plain long, no JPA relation: auth-service and procurement service are separate databases,
    //same denormalized ID convention used everywhere else in this repo.
    private Long supplierId;

    // Person's real name, shown on QA sign-offs / certificates as "Full Name (username)"
    @Column(name = "full_name", length = 150)
    private String fullName;

    // Shop-floor ID badge (barcode/RFID value). Lets an operator co-sign a QA release by
    // scanning their badge instead of typing a username. Stored upper-cased; unique.
    @Column(name = "badge_number", unique = true, length = 64)
    private String badgeNumber;

    // Trade Compliance (Step 5A — ITAR / EAR): ISO country & export clearance level
    @Column(name = "citizenship_country", length = 60)
    private String citizenshipCountry;

    @Builder.Default
    @Column(name = "security_clearance", nullable = false, length = 40)
    private String securityClearance = "STANDARD"; // STANDARD | EXPORT_CONTROLLED | ITAR_RESTRICTED

    @Builder.Default
    @Column(name = "itar_authorized", nullable = false)
    private Boolean itarAuthorized = false;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Builder.Default
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "user_roles",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<Role> roles = new HashSet<>();

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
        if (this.enabled == null) {
            this.enabled = true;
        }
        if (this.securityClearance == null || this.securityClearance.isBlank()) {
            this.securityClearance = "STANDARD";
        }
        if (this.itarAuthorized == null) {
            this.itarAuthorized = false;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    //return the actual enabled field, not throw exception
    public boolean isEnabled() {
        return enabled;
    }

    private String resetToken;
    private LocalDateTime resetTokenExpiry;

    @Builder.Default
    @Column(nullable = false)
    private Integer failedLoginAttempts = 0;

    private LocalDateTime lockedUntil;
}