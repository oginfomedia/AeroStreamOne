package com.aerospace.auth_service.service;

import com.aerospace.auth_service.dto.OperatorCosignRequest;
import com.aerospace.auth_service.dto.OperatorCosignResponse;
import com.aerospace.auth_service.entity.Role;
import com.aerospace.auth_service.entity.User;
import com.aerospace.auth_service.repository.UserRepository;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OperatorSignOffServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private AuthService authService;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private JwtTokenService jwt;
    private OperatorSignOffService service;
    private User operator;

    @BeforeEach
    void setUp() {
        jwt = new JwtTokenService();
        ReflectionTestUtils.setField(jwt, "secretKey", "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
        ReflectionTestUtils.setField(jwt, "jwtExpiration", 86400000L);
        service = new OperatorSignOffService(userRepository, encoder, jwt, authService);

        operator = User.builder().id(7L).username("rahul.op").email("r@x.com")
                .password(encoder.encode("secret1")).enabled(true)
                .failedLoginAttempts(0).badgeNumber("OP-104").fullName("Rahul Patil")
                .roles(new java.util.HashSet<>(Set.of(role("PRODUCTION_ENGINEER")))).build();
    }

    private static Role role(String name) {
        return Role.builder().name(name).build();
    }

    private OperatorCosignRequest req(String username, String badge, String password) {
        OperatorCosignRequest r = new OperatorCosignRequest();
        r.setUsername(username);
        r.setBadgeNumber(badge);
        r.setPassword(password);
        r.setPartId(5L);
        r.setBatchNumber("BATCH-1");
        return r;
    }

    @Test
    void loginMode_issuesBoundTokenWithNoRoles() {
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));

        OperatorCosignResponse res = service.cosign(req("rahul.op", null, "secret1"), "sneha.qa");

        Claims c = jwt.extractAllClaims(res.getSignOffToken());
        assertEquals("rahul.op", c.getSubject());
        assertEquals("OPERATOR_SIGNOFF", c.get("purpose"));
        assertEquals("sneha.qa", c.get("cosignFor"));
        assertEquals("BATCH-1", c.get("batchNumber"));
        assertEquals(5, ((Number) c.get("partId")).intValue());
        assertEquals(List.of(), c.get("roles"));
        assertEquals("OP-104", res.getBadgeNumber());
        assertEquals("Rahul Patil", c.get("fullName"));
        assertEquals("Rahul Patil", res.getFullName());
    }

    @Test
    void eachAllowedShopFloorRole_canSign() {
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));
        for (String allowed : List.of("PRODUCTION_ENGINEER", "WAREHOUSE_OPERATOR", "STORE_KEEPER", "PRODUCTION_SUPERVISOR")) {
            operator.setRoles(new java.util.HashSet<>(Set.of(role(allowed))));
            assertEquals("rahul.op", service.cosign(req("rahul.op", null, "secret1"), "sneha.qa").getUsername(), allowed);
        }
    }

    @Test
    void nonShopFloorRoles_cannotSign() {
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));
        for (String notAllowed : List.of("ACCOUNTANT", "QA_INSPECTOR", "MANAGER", "ADMIN", "MAINTENANCE_ENGINEER", "SALES_EXECUTIVE")) {
            operator.setRoles(new java.util.HashSet<>(Set.of(role(notAllowed))));
            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                    () -> service.cosign(req("rahul.op", null, "secret1"), "sneha.qa"), notAllowed);
            assertTrue(ex.getMessage().contains("not allowed to sign off shop-floor work"));
        }
    }

    @Test
    void userWithAnAllowedRoleAmongOthers_canSign() {
        operator.setRoles(new java.util.HashSet<>(Set.of(role("ACCOUNTANT"), role("STORE_KEEPER"))));
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));
        assertEquals("rahul.op", service.cosign(req("rahul.op", null, "secret1"), "sneha.qa").getUsername());
    }

    @Test
    void badgeMode_looksUpNormalizedBadge() {
        when(userRepository.findByBadgeNumber("OP-104")).thenReturn(Optional.of(operator));

        OperatorCosignResponse res = service.cosign(req(null, "  op-104 ", "secret1"), "sneha.qa");
        assertEquals("rahul.op", res.getUsername());
    }

    @Test
    void wrongPassword_countsTowardLockout_andIsNot401() {
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.cosign(req("rahul.op", null, "wrong"), "sneha.qa"));
        assertTrue(ex.getMessage().contains("Operator verification failed"));
        verify(authService).registerFailedLogin(operator);
    }

    @Test
    void unknownBadge_sameGenericMessage() {
        when(userRepository.findByBadgeNumber("NOPE")).thenReturn(Optional.empty());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.cosign(req(null, "nope", "x"), "sneha.qa"));
        assertTrue(ex.getMessage().contains("Operator verification failed"));
    }

    @Test
    void operatorSameAsLoggedInQa_isRejected() {
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.cosign(req("rahul.op", null, "secret1"), "RAHUL.OP"));
        assertTrue(ex.getMessage().contains("Separation of Duties"));
    }

    @Test
    void supplierAccount_cannotSignOff() {
        operator.setSupplierId(99L);
        when(userRepository.findByUsername("rahul.op")).thenReturn(Optional.of(operator));
        assertThrows(IllegalArgumentException.class,
                () -> service.cosign(req("rahul.op", null, "secret1"), "sneha.qa"));
    }

    @Test
    void updateProfile_rejectsBadgeOwnedBySomeoneElse() {
        when(userRepository.findById(7L)).thenReturn(Optional.of(operator));
        when(userRepository.existsByBadgeNumberAndIdNot("QA-1", 7L)).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> service.updateProfile(7L, "Rahul Patil", "qa-1"));
    }

    @Test
    void updateProfile_setsTrimmedNameAndClearsBlankBadge() {
        when(userRepository.findById(7L)).thenReturn(Optional.of(operator));
        when(userRepository.save(operator)).thenReturn(operator);
        var res = service.updateProfile(7L, "  Rahul S. Patil  ", "  ");
        assertEquals("Rahul S. Patil", res.getFullName());
        assertNull(res.getBadgeNumber());
    }
}
