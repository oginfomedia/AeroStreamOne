package com.aerospace.order_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.order_service.dto.MroCommercialDTOs.*;
import com.aerospace.order_service.dto.MroDTOs.*;
import com.aerospace.order_service.entity.*;
import com.aerospace.order_service.repository.*;
import com.aerospace.order_service.service.MroResourceClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MroAirworthinessAndCommercialTest {

    @Mock MroAircraftRepository aircraftRepository;
    @Mock MroAircraftComponentRepository componentRepository;
    @Mock MroAdSbDirectiveRepository adSbRepository;
    @Mock MroMelDeferralRepository melRepository;
    @Mock MroTaskCardRepository taskCardRepository;
    @Mock MroLabourLogRepository labourLogRepository;
    @Mock MroReleaseCertificateRepository releaseCertificateRepository;
    @Mock MroQuoteRepository quoteRepository;
    @Mock MroServiceOrderRepository serviceOrderRepository;
    @Mock MroResourceClient mroResourceClient;
    @Mock DocumentSequenceService documentSequenceService;

    MroAirworthinessServiceImpl airworthiness;
    MroCommercialServiceImpl commercial;

    MroAircraft aircraft1;
    MroAircraft aircraft2;

    @BeforeEach
    void setUp() {
        airworthiness = new MroAirworthinessServiceImpl(
                aircraftRepository, componentRepository, adSbRepository, melRepository,
                taskCardRepository, mroResourceClient, documentSequenceService);
        commercial = new MroCommercialServiceImpl(
                labourLogRepository, releaseCertificateRepository, quoteRepository, serviceOrderRepository,
                taskCardRepository, aircraftRepository, mroResourceClient, documentSequenceService);

        aircraft1 = MroAircraft.builder().id(1L).tailNumber("VT-ASQ").aircraftType("B737-800")
                .airframeHours(new BigDecimal("1000.00")).airframeCycles(500)
                .aCheckIntervalHrs(500).aCheckLastHrs(new BigDecimal("600.00"))
                .bCheckIntervalHrs(1500).bCheckLastHrs(BigDecimal.ZERO)
                .cCheckIntervalDays(540).cCheckLastDate(LocalDate.now())
                .dCheckIntervalDays(2190).dCheckLastDate(LocalDate.now())
                .status("ACTIVE").build();
        aircraft2 = MroAircraft.builder().id(2L).tailNumber("VT-BSQ").aircraftType("A320NEO")
                .airframeHours(BigDecimal.ZERO).airframeCycles(0).status("ACTIVE").build();

        when(aircraftRepository.findById(1L)).thenReturn(Optional.of(aircraft1));
        when(aircraftRepository.findById(2L)).thenReturn(Optional.of(aircraft2));
        when(aircraftRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(componentRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(taskCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(labourLogRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(releaseCertificateRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(quoteRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(serviceOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(documentSequenceService.generate(anyString())).thenAnswer(i -> i.getArgument(0) + "-0001");
    }

    @Test
    void registerAircraft_negativeHoursOrInvalidIntervalOrStatus_rejected() {
        var req = new RegisterAircraftRequest();
        req.setTailNumber("VT-NEW"); req.setAircraftType("B737-800");
        req.setAirframeHours(new BigDecimal("-5"));
        assertThrows(IllegalArgumentException.class, () -> airworthiness.registerAircraft(req));

        req.setAirframeHours(BigDecimal.TEN);
        req.setACheckIntervalHrs(0);
        assertThrows(IllegalArgumentException.class, () -> airworthiness.registerAircraft(req));

        req.setACheckIntervalHrs(500);
        req.setStatus("FLYING");
        assertThrows(IllegalArgumentException.class, () -> airworthiness.registerAircraft(req));
    }

    @Test
    void flightLog_cascadesHoursToInstalledComponentsAndComputesDueList() {
        MroAircraftComponent comp = MroAircraftComponent.builder()
                .id(11L).aircraft(aircraft1).partNumber("ENG-CFM").partName("CFM56")
                .serialNumber("SN-E1").tsnHours(new BigDecimal("100.00")).csnCycles(50)
                .tsoHours(new BigDecimal("10.00")).csoCycles(5).status("INSTALLED").build();
        when(componentRepository.findByAircraft_IdAndStatus(1L, "INSTALLED")).thenReturn(List.of(comp));

        AircraftResponse res = airworthiness.logFlightUtilization(1L, new FlightLogRequest(new BigDecimal("105.00"), 40, null, null));
        assertEquals(0, new BigDecimal("1105.00").compareTo(res.getAirframeHours()));
        assertEquals(540, res.getAirframeCycles());
        // A-Check was last 600 + 500 = due 1100; at 1105 remaining is -5 => OVERDUE
        CheckDueItem aCheck = res.getDueList().stream().filter(c -> "A_CHECK".equals(c.getCheckType())).findFirst().orElseThrow();
        assertEquals("OVERDUE", aCheck.getStatus());
        assertEquals(0, new BigDecimal("205.00").compareTo(comp.getTsnHours()));
        assertEquals(90, comp.getCsnCycles());
    }

    @Test
    void component_crossAircraftParent_removedParent_andRemoveParentWithChildren_rejected() {
        MroAircraftComponent foreignParent = MroAircraftComponent.builder()
                .id(50L).aircraft(aircraft2).partNumber("P").partName("Wing").serialNumber("S1").status("INSTALLED").build();
        when(componentRepository.findById(50L)).thenReturn(Optional.of(foreignParent));

        var install = new InstallComponentRequest(50L, "B1", "Bracket", "SN-1", null, null, null, null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> airworthiness.installComponent(1L, install));

        MroAircraftComponent parent = MroAircraftComponent.builder()
                .id(60L).aircraft(aircraft1).partNumber("P1").partName("Engine").serialNumber("SN-P").status("INSTALLED").build();
        MroAircraftComponent child = MroAircraftComponent.builder()
                .id(61L).aircraft(aircraft1).parentComponentId(60L).partNumber("C1").partName("Fuel Pump").serialNumber("SN-C").status("INSTALLED").build();
        when(componentRepository.findById(60L)).thenReturn(Optional.of(parent));
        when(componentRepository.findByAircraft_IdAndStatus(1L, "INSTALLED")).thenReturn(List.of(parent, child));
        assertThrows(IllegalStateException.class, () -> airworthiness.removeComponent(60L));
    }

    @Test
    void taskCard_nonRoutineRequiresCustomerApproval_andValidLicence_regression() {
        MroTaskCard nrc = MroTaskCard.builder()
                .id(70L).aircraft(aircraft1).cardNumber("NRC-TC-0001").cardType("NON_ROUTINE")
                .title("Crack on rib").customerApprovalStatus("PENDING_CUSTOMER")
                .estimatedHours(new BigDecimal("2.00")).actualHours(BigDecimal.ZERO).status("PENDING_APPROVAL").build();
        when(taskCardRepository.findByIdForUpdate(70L)).thenReturn(Optional.of(nrc));
        when(taskCardRepository.findById(70L)).thenReturn(Optional.of(nrc));

        var signReq = new SignOffTaskCardRequest("EASA-66-1001", new BigDecimal("2.5"), "Done");
        assertThrows(IllegalStateException.class, () -> airworthiness.signOffTaskCard(70L, signReq, "mech1"));

        airworthiness.customerApproveTaskCard(70L, new CustomerApprovalRequest(true, "Airline Rep"), "admin");
        assertEquals("OPEN", nrc.getStatus());

        var badLic = new MroResourceClient.LicenceVerificationResult();
        badLic.setValid(false); badLic.setReason("Licence EXPIRED");
        when(mroResourceClient.verifyMechanicLicence("EASA-66-1001", "B737-800")).thenReturn(badLic);
        assertThrows(IllegalStateException.class, () -> airworthiness.signOffTaskCard(70L, signReq, "mech1"));

        badLic.setValid(true); badLic.setLicenceNumber("EASA-66-1001"); badLic.setHolderName("Arjun");
        TaskCardResponse signed = airworthiness.signOffTaskCard(70L, signReq, "mech1");
        assertEquals("SIGNED_OFF", signed.getStatus());

        // Regression: customer approval must not be mutated after SIGNED_OFF
        assertThrows(IllegalStateException.class,
                () -> airworthiness.customerApproveTaskCard(70L, new CustomerApprovalRequest(false, "Late"), "admin"));
    }

    @Test
    void releaseCertificate_blocksCrossAircraftTaskCard_unsignedCard_andDoubleRevoke() {
        MroTaskCard cardOnAc2 = MroTaskCard.builder()
                .id(80L).aircraft(aircraft2).cardNumber("TC-2").status("SIGNED_OFF").build();
        when(taskCardRepository.findById(80L)).thenReturn(Optional.of(cardOnAc2));

        IssueReleaseCertRequest req = new IssueReleaseCertRequest(
                "FAA_8130_3", 1L, null, 80L, "Actuator", "ACT-10", "SN-1", 1, "OVERHAULED", null, "FAA-1");
        assertThrows(IllegalArgumentException.class, () -> commercial.issueReleaseCertificate(req, "qa1"));

        MroTaskCard openOnAc1 = MroTaskCard.builder()
                .id(81L).aircraft(aircraft1).cardNumber("TC-1").status("OPEN").build();
        when(taskCardRepository.findById(81L)).thenReturn(Optional.of(openOnAc1));
        req.setTaskCardId(81L);
        assertThrows(IllegalStateException.class, () -> commercial.issueReleaseCertificate(req, "qa1"));

        MroReleaseCertificate revoked = MroReleaseCertificate.builder()
                .id(90L).certificateNumber("8130-1").aircraft(aircraft1).status("REVOKED").build();
        when(releaseCertificateRepository.findById(90L)).thenReturn(Optional.of(revoked));
        assertThrows(IllegalStateException.class, () -> commercial.revokeReleaseCertificate(90L, "Again"));
    }

    @Test
    void quote_nteAndFlatRateCalculations_andStateMachine() {
        CreateQuoteRequest nteReq = new CreateQuoteRequest(
                1L, "Skyline", "NOT_TO_EXCEED", new BigDecimal("10"), new BigDecimal("100"),
                new BigDecimal("500"), null, new BigDecimal("1200"), null);
        QuoteResponse q = commercial.createQuote(nteReq, "mgr");
        // T&M = 10*100 + 500 = 1500, capped at 1200
        assertEquals(0, new BigDecimal("1200.00").compareTo(q.getQuotedTotal()));

        CreateQuoteRequest badFlat = new CreateQuoteRequest(1L, "Skyline", "FLAT_RATE", null, null, null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> commercial.createQuote(badFlat, "mgr"));

        MroQuote rejected = MroQuote.builder().id(5L).aircraft(aircraft1).quoteNumber("MROQ-1").status("REJECTED").build();
        when(quoteRepository.findById(5L)).thenReturn(Optional.of(rejected));
        assertThrows(IllegalStateException.class, () -> commercial.updateQuoteStatus(5L, "APPROVED", "mgr"));
    }

    @Test
    void clockInOut_computesCostAndRejectsNegativeRate() {
        MroTaskCard openCard = MroTaskCard.builder().id(95L).aircraft(aircraft1).cardNumber("TC-95")
                .cardType("ROUTINE").actualHours(BigDecimal.ZERO).status("OPEN").build();
        when(taskCardRepository.findByIdForUpdate(95L)).thenReturn(Optional.of(openCard));

        ClockInRequest badRate = new ClockInRequest("L-1", new BigDecimal("-50"), null);
        assertThrows(IllegalArgumentException.class, () -> commercial.clockIn(95L, badRate, "mech1"));

        ClockInRequest goodRate = new ClockInRequest("L-1", new BigDecimal("120.00"), "Start");
        LabourLogResponse started = commercial.clockIn(95L, goodRate, "mech1");
        assertEquals("ACTIVE", started.getStatus());
        assertEquals("IN_PROGRESS", openCard.getStatus());

        MroLabourLog activeRow = MroLabourLog.builder()
                .id(300L).taskCard(openCard).mechanicUsername("mech1")
                .clockInAt(LocalDateTime.now().minusMinutes(30))
                .hourlyRate(new BigDecimal("120.00")).status("ACTIVE").build();
        when(labourLogRepository.findByIdForUpdate(300L)).thenReturn(Optional.of(activeRow));
        LabourLogResponse ended = commercial.clockOut(300L, new ClockOutRequest("Finished"));
        assertEquals("COMPLETED", ended.getStatus());
        assertTrue(ended.getMinutesLogged() >= 30);
        assertTrue(ended.getLabourCost().compareTo(new BigDecimal("59.00")) >= 0);
    }

    @Test
    void installComponent_crossAircraftDuplicateSerial_rejected_andCheckFieldJacksonContract() throws Exception {
        MroAircraftComponent existingOnAc1 = MroAircraftComponent.builder()
                .id(77L).aircraft(aircraft1).partNumber("FP-10").partName("Pump").serialNumber("SN-99").status("INSTALLED").build();
        when(componentRepository.findByPartNumberIgnoreCaseAndSerialNumberIgnoreCaseAndStatus("FP-10", "SN-99", "INSTALLED"))
                .thenReturn(List.of(existingOnAc1));

        var installOnAc2 = new InstallComponentRequest(null, "FP-10", "Pump", "SN-99", null, null, null, null, null, null, null);
        assertThrows(IllegalStateException.class, () -> airworthiness.installComponent(2L, installOnAc2));

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        String json = "{\"tailNumber\":\"VT-JCK\",\"aircraftType\":\"B737\",\"aCheckIntervalHrs\":750,\"cCheckIntervalDays\":400}";
        RegisterAircraftRequest parsed = mapper.readValue(json, RegisterAircraftRequest.class);
        assertEquals(750, parsed.getACheckIntervalHrs());
        assertEquals(400, parsed.getCCheckIntervalDays());

        AircraftResponse dto = AircraftResponse.builder()
                .id(1L).tailNumber("VT-JCK").aircraftType("B737")
                .aCheckIntervalHrs(750).aCheckLastHrs(new BigDecimal("120.5"))
                .cCheckIntervalDays(400).build();
        String serialized = mapper.writeValueAsString(dto);
        assertTrue(serialized.contains("\"aCheckIntervalHrs\":750"), serialized);
        assertTrue(serialized.contains("\"aCheckLastHrs\":120.5"), serialized);
        assertTrue(serialized.contains("\"cCheckIntervalDays\":400"), serialized);
    }
}
