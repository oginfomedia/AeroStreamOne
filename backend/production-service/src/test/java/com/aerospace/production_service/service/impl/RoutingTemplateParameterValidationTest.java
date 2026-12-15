package com.aerospace.production_service.service.impl;

import com.aerospace.production_service.dto.RoutingOperationDTO;
import com.aerospace.production_service.dto.RoutingOperationParameterDTO;
import com.aerospace.production_service.dto.RoutingTemplateRequestDTO;
import com.aerospace.production_service.entity.OperationType;
import com.aerospace.production_service.entity.RoutingTemplate;
import com.aerospace.production_service.mapper.RoutingTemplateMapper;
import com.aerospace.production_service.repository.RoutingTemplateRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Inspection parameters on routing operations: bad input must be a clear 400, not a DB error,
// and a negative tolerance must not silently invert the acceptance band.
@ExtendWith(MockitoExtension.class)
class RoutingTemplateParameterValidationTest {

    @Mock private RoutingTemplateRepository repository;
    @Mock private RoutingTemplateMapper mapper;
    @InjectMocks private RoutingTemplateServiceImpl service;

    private static RoutingTemplateRequestDTO templateWith(RoutingOperationParameterDTO... params) {
        RoutingOperationDTO mill = new RoutingOperationDTO();
        mill.setSequenceNumber(10);
        mill.setOperationName("CNC Mill");
        mill.setOperationType(OperationType.PRODUCTION);
        mill.setParameters(List.of(params));
        RoutingOperationDTO qa = new RoutingOperationDTO();
        qa.setSequenceNumber(20);
        qa.setOperationName("Final Inspection");
        qa.setOperationType(OperationType.QA_INSPECTION);
        RoutingTemplateRequestDTO dto = new RoutingTemplateRequestDTO();
        dto.setPartNumber("TST-SUB-01");
        dto.setName("Plate");
        dto.setOperations(List.of(mill, qa));
        return dto;
    }

    private static RoutingOperationParameterDTO param(String name, String nominal, String plus, String minus) {
        return RoutingOperationParameterDTO.builder()
                .paramName(name)
                .nominalValue(nominal == null ? null : new BigDecimal(nominal))
                .tolerancePlus(plus == null ? null : new BigDecimal(plus))
                .toleranceMinus(minus == null ? null : new BigDecimal(minus))
                .unit("mm")
                .build();
    }

    @Test
    void blankParameterName_isRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(templateWith(param("  ", "6.35", "0.05", "0.05"))));
        assertTrue(ex.getMessage().contains("needs a name"));
        verifyNoInteractions(repository);
    }

    @Test
    void missingNominal_isRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(templateWith(param("Hole dia", null, "0.05", "0.05"))));
        assertTrue(ex.getMessage().contains("nominal value"));
    }

    @Test
    void negativeTolerance_isRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(templateWith(param("Width", "10", "0.1", "-0.1"))));
        assertTrue(ex.getMessage().contains("positive"));
    }

    @Test
    void validParameters_areSavedInListOrder_withMissingTolerancesAsZero() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service.create(templateWith(param("Hole dia", "6.35", "0.05", null), param("Thickness", "3", "0.1", "0.1")));

        ArgumentCaptor<RoutingTemplate> saved = ArgumentCaptor.forClass(RoutingTemplate.class);
        verify(repository).save(saved.capture());
        var params = saved.getValue().getOperations().get(0).getParameters();
        assertEquals(2, params.size());
        assertEquals(1, params.get(0).getSequenceNo());
        assertEquals(2, params.get(1).getSequenceNo());
        assertEquals(0, params.get(0).getToleranceMinus().signum());
    }
}
