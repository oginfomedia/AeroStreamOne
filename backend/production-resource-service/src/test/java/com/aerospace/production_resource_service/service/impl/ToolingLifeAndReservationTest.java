package com.aerospace.production_resource_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.production_resource_service.dto.ToolingRegrindRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingReservationRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingResponseDTO;
import com.aerospace.production_resource_service.entity.*;
import com.aerospace.production_resource_service.repository.ToolingLifeLogRepository;
import com.aerospace.production_resource_service.repository.ToolingRepository;
import com.aerospace.production_resource_service.repository.ToolingReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Module 3 / Step 3C — tool life (shots, wear, regrind, retirement) and advance reservations.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ToolingLifeAndReservationTest {

    @Mock ToolingRepository toolingRepository;
    @Mock ToolingLifeLogRepository lifeLogRepository;
    @Mock ToolingReservationRepository reservationRepository;
    @Mock DocumentSequenceService documentSequenceService;

    ToolingServiceImpl toolingService;
    ToolingReservationServiceImpl reservationService;

    @BeforeEach
    void setUp() {
        toolingService = new ToolingServiceImpl(toolingRepository, lifeLogRepository, documentSequenceService);
        reservationService = new ToolingReservationServiceImpl(toolingRepository, reservationRepository);
        when(toolingRepository.save(any(Tooling.class))).thenAnswer(i -> i.getArgument(0));
        when(lifeLogRepository.save(any(ToolingLifeLog.class))).thenAnswer(i -> i.getArgument(0));
        when(reservationRepository.save(any(ToolingReservation.class))).thenAnswer(i -> i.getArgument(0));
    }

    private Tooling tool(Integer max, int shots, Integer maxRegrind, int regrinds, ToolingStatus st, ToolingOccupancy occ) {
        Tooling t = Tooling.builder().id(1L).toolCode("TL-1").name("Drill").toolingType(ToolingType.CUTTING_TOOL)
                .status(st).occupancy(occ).maxShotLimit(max).currentShotCount(shots).totalCumulativeShots(shots)
                .maxRegrindLimit(maxRegrind).regrindCount(regrinds).wearPercent(0).build();
        when(toolingRepository.findById(1L)).thenReturn(Optional.of(t));
        when(toolingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(t));
        return t;
    }

    // ── release / shots ──────────────────────────────────────────────────────

    @Test
    void release_addsShotsAndComputesWear() {
        tool(100, 10, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.IN_OPERATION);
        ToolingResponseDTO r = toolingService.releaseTooling(1L, 15);
        assertEquals(25, r.getCurrentShotCount());
        assertEquals(25, r.getTotalCumulativeShots());
        assertEquals(25, r.getWearPercent());
        assertEquals("FREE", r.getOccupancy());
        assertEquals("ACTIVE", r.getStatus());
    }

    @Test
    void release_reachingLimit_marksWorn_andWearCappedAt100() {
        tool(20, 15, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.IN_OPERATION);
        ToolingResponseDTO r = toolingService.releaseTooling(1L, 10);
        assertEquals(25, r.getCurrentShotCount());
        assertEquals(100, r.getWearPercent());
        assertEquals("WORN", r.getStatus());
    }

    @Test
    void release_withoutLimit_neverWorn() {
        tool(null, 1_000_000, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.IN_OPERATION);
        ToolingResponseDTO r = toolingService.releaseTooling(1L, 5);
        assertEquals("ACTIVE", r.getStatus());
        assertEquals(0, r.getWearPercent());
    }

    @Test
    void release_writesUsageLifeLog() {
        tool(100, 0, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.IN_OPERATION);
        toolingService.releaseTooling(1L, 7);
        ArgumentCaptor<ToolingLifeLog> cap = ArgumentCaptor.forClass(ToolingLifeLog.class);
        verify(lifeLogRepository).save(cap.capture());
        assertEquals("USAGE", cap.getValue().getEventType());
        assertEquals(7, cap.getValue().getShotsAdded());
        assertEquals(7, cap.getValue().getShotsAfter());
    }

    // BUG-revealing: supervisor force-release (and any release of an already-FREE tool)
    // goes through releaseTooling(id) → counts a phantom shot and logs it as production USAGE.
    @Test
    void BUG_forceRelease_ofFreeTool_mustNotAddPhantomShot() {
        tool(100, 10, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        ToolingResponseDTO r = toolingService.releaseTooling(1L); // what /force-release calls
        assertEquals(10, r.getCurrentShotCount(), "force-release added a shot that was never produced");
    }

    // ── occupy ───────────────────────────────────────────────────────────────

    @Test
    void occupy_atShotLimit_rejected() {
        Tooling t = tool(10, 10, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        var ex = assertThrows(IllegalStateException.class, () -> toolingService.occupyTooling(1L, 99L));
        assertTrue(ex.getMessage().contains("shot limit"));
        // NOTE: the WORN status set here is rolled back by @Transactional at runtime because
        // the method throws — see integration test IT-TL-04.
        assertEquals(ToolingStatus.WORN, t.getStatus());
    }

    // ── regrind ──────────────────────────────────────────────────────────────

    @Test
    void regrind_resetsShotsAndIncrementsCount_reactivates() {
        tool(10, 10, 3, 1, ToolingStatus.WORN, ToolingOccupancy.FREE);
        ToolingRegrindRequestDTO dto = new ToolingRegrindRequestDTO();
        dto.setPerformedBy("sup1");
        ToolingResponseDTO r = toolingService.regrindTooling(1L, dto);
        assertEquals(0, r.getCurrentShotCount());
        assertEquals(2, r.getRegrindCount());
        assertEquals(0, r.getWearPercent());
        assertEquals("ACTIVE", r.getStatus());
        assertEquals(10, r.getTotalCumulativeShots(), "cumulative shots must survive a regrind");
    }

    @Test
    void regrind_atMaxRegrinds_retiresTool() {
        tool(10, 10, 2, 2, ToolingStatus.WORN, ToolingOccupancy.FREE);
        ToolingResponseDTO r = toolingService.regrindTooling(1L, null);
        assertEquals("RETIRED", r.getStatus());
        assertEquals(2, r.getRegrindCount());
    }

    @Test
    void regrind_retiredTool_rejected() {
        tool(10, 10, 2, 2, ToolingStatus.RETIRED, ToolingOccupancy.FREE);
        assertThrows(IllegalStateException.class, () -> toolingService.regrindTooling(1L, null));
    }

    @Test
    void regrind_inOperation_rejected() {
        tool(10, 5, 2, 0, ToolingStatus.ACTIVE, ToolingOccupancy.IN_OPERATION);
        assertThrows(IllegalStateException.class, () -> toolingService.regrindTooling(1L, null));
    }

    @Test
    void regrind_maxRegrindZero_retiresImmediately() {
        tool(10, 10, 0, 0, ToolingStatus.WORN, ToolingOccupancy.FREE);
        assertEquals("RETIRED", toolingService.regrindTooling(1L, null).getStatus());
    }

    // ── update ───────────────────────────────────────────────────────────────

    private ToolingRequestDTO upd(Integer max, String status) {
        ToolingRequestDTO d = new ToolingRequestDTO();
        d.setName("Drill");
        d.setToolingType("CUTTING_TOOL");
        d.setMaxShotLimit(max);
        d.setStatus(status);
        return d;
    }

    @Test
    void update_reactivateWornToolAtLimit_rejected() {
        tool(10, 10, null, 0, ToolingStatus.WORN, ToolingOccupancy.FREE);
        assertThrows(IllegalStateException.class, () -> toolingService.updateTooling(1L, upd(10, "ACTIVE")));
    }

    // BUG-revealing: raising the limit lets a WORN tool be re-activated without a regrind.
    @Test
    void BUG_update_raisingLimit_shouldNotBypassRegrind() {
        tool(10, 10, null, 0, ToolingStatus.WORN, ToolingOccupancy.FREE);
        assertThrows(IllegalStateException.class, () -> toolingService.updateTooling(1L, upd(1000, "ACTIVE")),
                "WORN tool was reactivated by editing the limit — no regrind recorded");
    }

    // BUG-revealing: limits are not validated (0 or negative accepted).
    @Test
    void BUG_update_negativeShotLimit_rejected() {
        tool(10, 0, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        assertThrows(RuntimeException.class, () -> toolingService.updateTooling(1L, upd(-5, "ACTIVE")));
    }

    // ── reservations ─────────────────────────────────────────────────────────

    private ToolingReservationRequestDTO res(LocalDateTime from, LocalDateTime to) {
        ToolingReservationRequestDTO d = new ToolingReservationRequestDTO();
        d.setToolingId(1L);
        d.setReservedFrom(from);
        d.setReservedTo(to);
        d.setCreatedBy("planner");
        d.setProductionOrderId(5L);
        return d;
    }

    @Test
    void reservation_endBeforeStart_rejected() {
        LocalDateTime now = LocalDateTime.now();
        assertThrows(IllegalArgumentException.class, () -> reservationService.createReservation(res(now, now)));
        assertThrows(IllegalArgumentException.class, () -> reservationService.createReservation(res(now, now.minusHours(1))));
    }

    @Test
    void reservation_onWornTool_rejected() {
        tool(10, 10, null, 0, ToolingStatus.WORN, ToolingOccupancy.FREE);
        LocalDateTime now = LocalDateTime.now();
        assertThrows(IllegalStateException.class, () -> reservationService.createReservation(res(now, now.plusHours(2))));
    }

    @Test
    void reservation_overlap_rejected() {
        Tooling t = tool(null, 0, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        LocalDateTime now = LocalDateTime.now();
        ToolingReservation existing = ToolingReservation.builder().id(9L).tooling(t)
                .reservedFrom(now).reservedTo(now.plusHours(3)).status(ReservationStatus.ACTIVE).createdBy("x").build();
        when(reservationRepository.findOverlapping(eq(1L), any(), any(), eq(0L))).thenReturn(List.of(existing));
        assertThrows(IllegalStateException.class,
                () -> reservationService.createReservation(res(now.plusHours(1), now.plusHours(2))));
    }

    @Test
    void reservation_ok_isActive() {
        tool(null, 0, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        when(reservationRepository.findOverlapping(anyLong(), any(), any(), anyLong())).thenReturn(List.of());
        LocalDateTime now = LocalDateTime.now();
        var r = reservationService.createReservation(res(now.plusHours(1), now.plusHours(2)));
        assertEquals("ACTIVE", r.getStatus());
        assertEquals("TL-1", r.getToolCode());
    }

    // BUG-revealing: a reservation entirely in the past is accepted.
    @Test
    void BUG_reservation_inThePast_rejected() {
        tool(null, 0, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        LocalDateTime now = LocalDateTime.now();
        assertThrows(IllegalArgumentException.class,
                () -> reservationService.createReservation(res(now.minusDays(3), now.minusDays(2))));
    }

    // BUG-revealing: cancelling an already-CANCELLED / non-ACTIVE reservation is silently accepted.
    @Test
    void BUG_cancel_nonActiveReservation_rejected() {
        Tooling t = tool(null, 0, null, 0, ToolingStatus.ACTIVE, ToolingOccupancy.FREE);
        ToolingReservation r = ToolingReservation.builder().id(9L).tooling(t).status(ReservationStatus.CANCELLED)
                .reservedFrom(LocalDateTime.now()).reservedTo(LocalDateTime.now().plusHours(1)).createdBy("x").build();
        when(reservationRepository.findById(9L)).thenReturn(Optional.of(r));
        assertThrows(IllegalStateException.class, () -> reservationService.cancelReservation(9L));
    }
}
