package com.aerospace.qa_service.service.impl;

import com.aerospace.qa_service.dto.CalibrationRequestDTO;
import com.aerospace.qa_service.dto.GageRrRequestDTO;
import com.aerospace.qa_service.dto.GageRrResponseDTO;
import com.aerospace.qa_service.entity.*;
import com.aerospace.qa_service.event.producer.CalibrationProducer;
import com.aerospace.qa_service.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Module 3 / Step 3C — ISO 17025 As-Found / As-Left readings and AIAG MSA Gage R&R.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CalibrationIso17025GageRrTest {

    @Mock EquipmentRepository equipmentRepository;
    @Mock CalibrationRecordRepository calibrationRecordRepository;
    @Mock GageRrStudyRepository gageRrStudyRepository;
    @Mock InspectionRepository inspectionRepository;
    @Mock FaiRecordRepository faiRecordRepository;
    @Mock CalibrationProducer calibrationProducer;
    @InjectMocks CalibrationServiceImpl service;

    Equipment eq;

    @BeforeEach
    void setUp() {
        eq = Equipment.builder().id(1L).assetTag("MIC-01").name("Micrometer").equipmentType(EquipmentType.values()[0])
                .calibrationFrequencyDays(365).status(EquipmentStatus.ACTIVE).build();
        when(equipmentRepository.findById(1L)).thenReturn(Optional.of(eq));
        when(equipmentRepository.save(any(Equipment.class))).thenAnswer(i -> i.getArgument(0));
        when(calibrationRecordRepository.save(any(CalibrationRecord.class))).thenAnswer(i -> {
            CalibrationRecord r = i.getArgument(0);
            r.setId(100L);
            return r;
        });
        when(gageRrStudyRepository.save(any(GageRrStudy.class))).thenAnswer(i -> i.getArgument(0));
    }

    private CalibrationRequestDTO cal(String result, String nominal, String tol, String found, String left) {
        CalibrationRequestDTO d = new CalibrationRequestDTO();
        d.setResult(result);
        d.setPerformedBy("Lab");
        d.setCertificateNumber("C-1");
        d.setRemarks("ok");
        d.setNominalReference(nominal == null ? null : new BigDecimal(nominal));
        d.setToleranceLimit(tol == null ? null : new BigDecimal(tol));
        d.setAsFoundReading(found == null ? null : new BigDecimal(found));
        d.setAsLeftReading(left == null ? null : new BigDecimal(left));
        return d;
    }

    // ── As-Found / As-Left ───────────────────────────────────────────────────

    @Test
    void asFoundInTolerance_pass_ok() {
        var r = service.recordCalibration(1L, cal("PASS", "10.000", "0.010", "10.005", "10.005"));
        assertEquals(Boolean.TRUE, r.getAsFoundInTolerance());
    }

    @Test
    void asFoundExactlyAtLimit_isInTolerance() {
        var r = service.recordCalibration(1L, cal("PASS", "10.000", "0.010", "9.990", null));
        assertEquals(Boolean.TRUE, r.getAsFoundInTolerance());
    }

    @Test
    void asFoundOutOfTolerance_withPass_rejected() {
        var ex = assertThrows(IllegalArgumentException.class,
                () -> service.recordCalibration(1L, cal("PASS", "10.000", "0.010", "10.020", null)));
        assertTrue(ex.getMessage().contains("out of tolerance"));
    }

    @Test
    void asFoundOot_adjusted_withoutAsLeft_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.recordCalibration(1L, cal("ADJUSTED", "10.000", "0.010", "10.020", null)));
    }

    @Test
    void asFoundOot_adjusted_asLeftStillOot_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.recordCalibration(1L, cal("ADJUSTED", "10.000", "0.010", "10.020", "10.015")));
    }

    @Test
    void asFoundOot_adjusted_asLeftOk_accepted_andRecallTriggered() {
        var r = service.recordCalibration(1L, cal("ADJUSTED", "10.000", "0.010", "10.020", "10.001"));
        assertEquals(Boolean.FALSE, r.getAsFoundInTolerance());
        // OOT impact (suspect-product recall) must be raised for an out-of-tolerance As-Found
        verify(calibrationRecordRepository, atLeastOnce()).findByEquipmentIdOrderByCalibratedAtDesc(1L);
    }

    @Test
    void asFoundOot_fail_accepted() {
        var r = service.recordCalibration(1L, cal("FAIL", "10.000", "0.010", "10.200", null));
        assertEquals(Boolean.FALSE, r.getAsFoundInTolerance());
    }

    // BUG-revealing: As-Left is only checked when As-Found was OOT. A gauge whose As-Found
    // was fine but was then ADJUSTED out of tolerance is returned to service as ACTIVE.
    @Test
    void BUG_asFoundOk_adjusted_asLeftOutOfTolerance_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.recordCalibration(1L, cal("ADJUSTED", "10.000", "0.010", "10.005", "10.500")),
                "gauge left OUT of tolerance after adjustment was accepted");
    }

    // BUG-revealing: same for PASS with an out-of-tolerance As-Left.
    @Test
    void BUG_pass_asLeftOutOfTolerance_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.recordCalibration(1L, cal("PASS", "10.000", "0.010", "10.000", "11.000")));
    }

    // BUG-revealing: negative tolerance is accepted (every reading becomes OOT).
    @Test
    void BUG_negativeTolerance_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.recordCalibration(1L, cal("FAIL", "10.000", "-0.010", "10.000", null)));
    }

    // ── Gage R&R ─────────────────────────────────────────────────────────────

    private GageRrRequestDTO grr(String tol, String ev, String av, String pv) {
        GageRrRequestDTO d = new GageRrRequestDTO();
        d.setPartCharacteristic("OD Ø25");
        d.setToleranceWidth(new BigDecimal(tol));
        d.setRepeatabilityEv(new BigDecimal(ev));
        d.setReproducibilityAv(new BigDecimal(av));
        d.setPartVariationPv(pv == null ? null : new BigDecimal(pv));
        return d;
    }

    @Test
    void grr_pythagoreanCombination_andPercentTolerance() {
        // GRR = sqrt(0.003² + 0.004²) = 0.005 ; %Tol = 6*0.005/0.5*100 = 6.00 %
        GageRrResponseDTO r = service.recordGageRrStudy(1L, grr("0.5", "0.003", "0.004", "0.05"), "qa1");
        assertEquals(0, new BigDecimal("0.0050").compareTo(r.getGrrCombined()));
        assertEquals(0, new BigDecimal("6.00").compareTo(r.getGrrPercentTolerance()));
        assertEquals("ACCEPTABLE", r.getStatus());
        // ndc = floor(1.41 * 0.05 / 0.005) = 14
        assertEquals(14, r.getNdc());
        assertEquals("qa1", r.getConductedBy());
    }

    @Test
    void grr_boundary10_isAcceptable_and30_isMarginal() {
        // %Tol exactly 10 : GRR=1/60 → use EV=0.1, AV=0, TOL=6 → 6*0.1/6 = 10%
        assertEquals("ACCEPTABLE", service.recordGageRrStudy(1L, grr("6", "0.1", "0", null), "q").getStatus());
        // exactly 30 %
        assertEquals("MARGINAL", service.recordGageRrStudy(1L, grr("2", "0.1", "0", null), "q").getStatus());
        // 30.6 %
        assertEquals("UNACCEPTABLE", service.recordGageRrStudy(1L, grr("2", "0.102", "0", null), "q").getStatus());
    }

    @Test
    void grr_zeroVariation_noNdc_noDivideByZero() {
        GageRrResponseDTO r = service.recordGageRrStudy(1L, grr("1", "0", "0", "0.5"), "q");
        assertNull(r.getNdc());
        assertEquals("ACCEPTABLE", r.getStatus());
    }

    // BUG-revealing: negative Part Variation is not validated → negative ndc stored.
    @Test
    void BUG_negativePartVariation_rejected() {
        assertThrows(RuntimeException.class,
                () -> service.recordGageRrStudy(1L, grr("1", "0.01", "0.01", "-1"), "q"));
    }

    // BUG-revealing: a huge %GRR overflows NUMERIC(8,2) (max 999999.99) → DB error (HTTP 500)
    // instead of a validation message. Here we just show the value the service would persist.
    @Test
    void BUG_hugePercentGrr_exceedsColumnPrecision() {
        GageRrResponseDTO r = service.recordGageRrStudy(1L, grr("0.0001", "100", "0", null), "q");
        assertTrue(r.getGrrPercentTolerance().compareTo(new BigDecimal("999999.99")) <= 0,
                "%GRR " + r.getGrrPercentTolerance() + " does not fit NUMERIC(8,2) → SQL error at flush");
    }
}
