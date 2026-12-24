package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.MrpDTOs.RunMrpRequest;
import com.aerospace.inventory_service.repository.MrpRunRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Regression E2E M-02b: an out-of-range horizon is rejected instead of silently becoming 90 days. */
@ExtendWith(MockitoExtension.class)
class MrpHorizonValidationTest {

    @Mock MrpRunRepository mrpRunRepository;
    @InjectMocks MrpServiceImpl service;

    @Test
    void negativeOrHugeHorizon_isRejected() {
        RunMrpRequest neg = new RunMrpRequest();
        neg.setHorizonDays(-5);
        assertThrows(IllegalArgumentException.class, () -> service.runMrp(neg, "pe"));
        RunMrpRequest huge = new RunMrpRequest();
        huge.setHorizonDays(5000);
        assertThrows(IllegalArgumentException.class, () -> service.runMrp(huge, "pe"));
        verify(mrpRunRepository, never()).save(any());
    }
}
