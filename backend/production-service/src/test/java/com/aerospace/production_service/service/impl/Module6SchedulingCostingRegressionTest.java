package com.aerospace.production_service.service.impl;

import com.aerospace.production_service.client.InventoryCostClient;
import com.aerospace.production_service.client.ProductionResourceClient;
import com.aerospace.production_service.dto.SchedulingDTOs.AutoScheduleRequestDTO;
import com.aerospace.production_service.entity.*;
import com.aerospace.production_service.repository.ProductionOrderRepository;
import com.aerospace.production_service.repository.ProductionStageLogRepository;
import com.aerospace.production_service.repository.RoutingOperationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Regressions for E2E S-06 (orphan reservations) and JC-02/JC-03 (standard cost moved with the schedule). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class Module6SchedulingCostingRegressionTest {

    @Mock ProductionOrderRepository orderRepository;
    @Mock ProductionStageLogRepository stageLogRepository;
    @Mock RoutingOperationRepository routingOperationRepository;
    @Mock ProductionResourceClient resourceClient;
    @Mock InventoryCostClient inventoryCostClient;

    @InjectMocks SchedulingServiceImpl scheduling;

    private ProductionOrder orderWithStage(ProductionStageLog stage) {
        ProductionOrder o = new ProductionOrder();
        o.setId(1L);
        o.setPoNumber("PO-1");
        o.setPlannedQuantity(2);
        o.setProducedQuantity(0);
        o.setStatus(ProductionOrderStatus.IN_PRODUCTION);
        o.setStageLogs(new ArrayList<>(List.of(stage)));
        stage.setProductionOrder(o);
        return o;
    }

    @Test
    void reschedule_withReserveMachinesFalse_cancelsPreviousReservation() {
        ProductionStageLog stage = ProductionStageLog.builder().id(10L).sequenceNumber(1)
                .operationType(OperationType.PRODUCTION).status(ProductionStageLog.StageStatus.PENDING)
                .machineReservationId(99L).build();
        ProductionOrder order = orderWithStage(stage);
        when(orderRepository.findAllById(any())).thenReturn(List.of(order));
        when(orderRepository.findAll()).thenReturn(List.of(order));
        when(resourceClient.getAllMachines()).thenReturn(List.of());
        when(resourceClient.getActiveMachineReservations()).thenReturn(List.of());

        AutoScheduleRequestDTO req = new AutoScheduleRequestDTO();
        req.setProductionOrderIds(List.of(1L));
        req.setReserveMachines(false);
        scheduling.autoSchedule(req, "pe");

        verify(resourceClient).cancelMachineReservation(99L);
        assertEquals(null, stage.getMachineReservationId());
    }

    @Test
    void standardMinutes_comeFromRouting_notFromScheduledDuration() {
        JobCostingServiceImpl costing = new JobCostingServiceImpl(orderRepository, stageLogRepository,
                inventoryCostClient, resourceClient, routingOperationRepository);
        RoutingOperation mill = new RoutingOperation();
        mill.setId(5L);
        mill.setExpectedDurationMinutes(20);
        when(routingOperationRepository.findById(5L)).thenReturn(Optional.of(mill));
        ProductionStageLog stage = ProductionStageLog.builder().id(10L).sequenceNumber(1).attemptNumber(1)
                .routingOperationId(5L).operationType(OperationType.PRODUCTION)
                .status(ProductionStageLog.StageStatus.PENDING).build();
        ProductionOrder order = orderWithStage(stage);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
        when(stageLogRepository.findByProductionOrderIdOrderByLoggedAtAsc(1L)).thenReturn(List.of(stage));

        int unscheduled = costing.getOrderCosting(1L).getPlannedMinutes();
        stage.setDurationMinutes(37); // what the finite scheduler would write
        int scheduled = costing.getOrderCosting(1L).getPlannedMinutes();

        assertEquals(40, unscheduled); // 20 min/unit x 2 units
        assertEquals(unscheduled, scheduled);
    }

    /** Regression E2E JC-04: a negative rate is rejected, not silently ignored. */
    @Test
    void negativeStandardRate_isRejected() {
        JobCostingServiceImpl costing = new JobCostingServiceImpl(orderRepository, stageLogRepository,
                inventoryCostClient, resourceClient, routingOperationRepository);
        ProductionOrder o = new ProductionOrder();
        o.setId(3L);
        when(orderRepository.findById(3L)).thenReturn(Optional.of(o));
        var req = new com.aerospace.production_service.dto.JobCostingDTOs.UpdateOrderCostConfigRequest();
        req.setStandardLabourRate(new java.math.BigDecimal("-5"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> costing.updateOrderCostConfig(3L, req));
        verify(orderRepository, never()).save(any());
    }

    /** Regression E2E S-09: a schedule run that rolls back must not leave its new reservations ACTIVE,
     *  and the reservations it replaced are only cancelled once the run commits. */
    @Test
    void reservations_followTransactionOutcome() {
        com.aerospace.production_service.client.dto.MachineInfo m1 = new com.aerospace.production_service.client.dto.MachineInfo();
        m1.setId(1L); m1.setMachineCode("CNC-1"); m1.setStatus("ACTIVE");
        RoutingOperation op = new RoutingOperation();
        op.setId(5L); op.setExpectedDurationMinutes(20); op.setPreferredMachineId(1L);
        when(routingOperationRepository.findById(5L)).thenReturn(Optional.of(op));
        when(resourceClient.getAllMachines()).thenReturn(List.of(m1));
        when(resourceClient.getActiveMachineReservations()).thenReturn(List.of());
        when(resourceClient.createMachineReservation(any(), any(), any(), any(), any())).thenReturn(500L);

        for (int outcome : new int[]{org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK,
                                     org.springframework.transaction.support.TransactionSynchronization.STATUS_COMMITTED}) {
            clearInvocations(resourceClient);
            ProductionStageLog stage = ProductionStageLog.builder().id(10L).sequenceNumber(1).routingOperationId(5L)
                    .operationType(OperationType.PRODUCTION).status(ProductionStageLog.StageStatus.PENDING)
                    .machineReservationId(99L).build();
            ProductionOrder order = orderWithStage(stage);
            when(orderRepository.findAllById(any())).thenReturn(List.of(order));
            when(orderRepository.findAll()).thenReturn(List.of(order));

            org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
            try {
                AutoScheduleRequestDTO req = new AutoScheduleRequestDTO();
                req.setProductionOrderIds(List.of(1L));
                scheduling.autoSchedule(req, "pe");
                verify(resourceClient, never()).cancelMachineReservation(any()); // nothing cancelled before completion
                for (var sync : org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()) {
                    sync.afterCompletion(outcome);
                }
            } finally {
                org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
            }
            if (outcome == org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK) {
                verify(resourceClient).cancelMachineReservation(500L); // compensate the reservation this run made
                verify(resourceClient, never()).cancelMachineReservation(99L); // old one still referenced by the stage
            } else {
                verify(resourceClient).cancelMachineReservation(99L);
                verify(resourceClient, never()).cancelMachineReservation(500L);
            }
        }
    }
}
