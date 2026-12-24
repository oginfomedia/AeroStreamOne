package com.aerospace.production_resource_service.controller;

import com.aerospace.production_resource_service.entity.Employee;
import com.aerospace.production_resource_service.entity.MechanicLicence;
import com.aerospace.production_resource_service.repository.EmployeeRepository;
import com.aerospace.production_resource_service.repository.MechanicLicenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MechanicLicenceControllerTest {

    @Mock EmployeeRepository employeeRepository;
    @Mock MechanicLicenceRepository licenceRepository;
    @InjectMocks MechanicLicenceController controller;

    Employee emp;

    @BeforeEach
    void setUp() {
        emp = Employee.builder().id(1L).employeeCode("EMP-1").name("Arjun Mechanic").build();
    }

    private MechanicLicence licence(String ratings, String status, LocalDate expiry) {
        return MechanicLicence.builder()
                .id(10L)
                .employee(emp)
                .licenceNumber("EASA-66-1001")
                .authority("EASA_PART66")
                .licenceCategory("B1.1")
                .typeRatings(ratings)
                .issueDate(LocalDate.now().minusYears(1))
                .expiryDate(expiry)
                .status(status)
                .build();
    }

    @Test
    void verify_exactTypeRating_valid() {
        when(licenceRepository.findByLicenceNumberIgnoreCase("EASA-66-1001"))
                .thenReturn(Optional.of(licence("B737-800, A320NEO", "ACTIVE", LocalDate.now().plusYears(1))));
        var res = controller.verify("EASA-66-1001", "b737-800").getBody().getData();
        assertTrue(res.isValid());
    }

    @Test
    void verify_challengerMustNotMatchAllToken_regression() {
        when(licenceRepository.findByLicenceNumberIgnoreCase("EASA-66-1001"))
                .thenReturn(Optional.of(licence("CHALLENGER-300", "ACTIVE", LocalDate.now().plusYears(1))));
        var res = controller.verify("EASA-66-1001", "B737-800").getBody().getData();
        assertFalse(res.isValid());
        assertTrue(res.getReason().contains("does not carry type rating"));
    }

    @Test
    void verify_partialPrefixDoesNotMatch_regression() {
        when(licenceRepository.findByLicenceNumberIgnoreCase("EASA-66-1001"))
                .thenReturn(Optional.of(licence("B737-800", "ACTIVE", LocalDate.now().plusYears(1))));
        assertFalse(controller.verify("EASA-66-1001", "B737").getBody().getData().isValid());
    }

    @Test
    void verify_expiredOrSuspendedOrRevoked_rejected() {
        when(licenceRepository.findByLicenceNumberIgnoreCase("EXP"))
                .thenReturn(Optional.of(licence("B737-800", "ACTIVE", LocalDate.now().minusDays(1))));
        assertFalse(controller.verify("EXP", "B737-800").getBody().getData().isValid());

        when(licenceRepository.findByLicenceNumberIgnoreCase("SUSP"))
                .thenReturn(Optional.of(licence("B737-800", "SUSPENDED", LocalDate.now().plusDays(10))));
        assertFalse(controller.verify("SUSP", "B737-800").getBody().getData().isValid());

        when(licenceRepository.findByLicenceNumberIgnoreCase("REV"))
                .thenReturn(Optional.of(licence("B737-800", "REVOKED", LocalDate.now().plusDays(10))));
        assertFalse(controller.verify("REV", "B737-800").getBody().getData().isValid());
    }

    @Test
    void register_invalidAuthorityOrReversedDates_rejected() {
        when(employeeRepository.findById(1L)).thenReturn(Optional.of(emp));
        var badAuth = new MechanicLicenceController.LicenceRequest(
                1L, "L-1", "FAKE_AUTH", "B1.1", "B737-800",
                LocalDate.now(), LocalDate.now().plusYears(1), null);
        assertThrows(IllegalArgumentException.class, () -> controller.register(badAuth));

        var badDates = new MechanicLicenceController.LicenceRequest(
                1L, "L-2", "FAA_AP", "A&P", "B737-800",
                LocalDate.now(), LocalDate.now().minusDays(5), null);
        assertThrows(IllegalArgumentException.class, () -> controller.register(badDates));
    }

    @Test
    void updateStatus_unknownStatusOrReactivateExpired_rejected() {
        MechanicLicence exp = licence("B737-800", "EXPIRED", LocalDate.now().minusDays(2));
        when(licenceRepository.findById(10L)).thenReturn(Optional.of(exp));
        assertThrows(IllegalArgumentException.class, () -> controller.updateStatus(10L, "BANANA"));
        assertThrows(IllegalStateException.class, () -> controller.updateStatus(10L, "ACTIVE"));
    }
}
