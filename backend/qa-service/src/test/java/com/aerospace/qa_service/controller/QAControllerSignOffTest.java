package com.aerospace.qa_service.controller;

import com.aerospace.qa_service.dto.InspectionRequestDTO;
import com.aerospace.qa_service.dto.InspectionResponseDTO;
import com.aerospace.qa_service.service.InspectionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class QAControllerSignOffTest {

    @Mock
    private InspectionService inspectionService;

    @InjectMocks
    private QAController controller;

    @Test
    void submitDecision_recordsLoggedInUserAsQaInspector_ignoringTypedName() {
        InspectionRequestDTO dto = new InspectionRequestDTO();
        dto.setInspectorName("Someone Else Typed In");
        when(inspectionService.submitDecision(any())).thenReturn(InspectionResponseDTO.builder().build());

        var auth = new UsernamePasswordAuthenticationToken("sneha.qa", null, List.of());
        controller.submitDecision(dto, auth);

        ArgumentCaptor<InspectionRequestDTO> captor = ArgumentCaptor.forClass(InspectionRequestDTO.class);
        verify(inspectionService).submitDecision(captor.capture());
        assertEquals("sneha.qa", captor.getValue().getInspectorName()); // no full name → username
        assertEquals("sneha.qa", captor.getValue().getInspectorUsername());
    }

    @Test
    void submitDecision_usesFullNameFromToken_andIgnoresClientSentUsernames() {
        InspectionRequestDTO dto = new InspectionRequestDTO();
        dto.setInspectorUsername("spoofed.qa");
        dto.setOperatorUsername("spoofed.op");
        when(inspectionService.submitDecision(any())).thenReturn(InspectionResponseDTO.builder().build());

        var auth = new UsernamePasswordAuthenticationToken("sneha.qa", null, List.of());
        auth.setDetails("Sneha Kulkarni"); // what JwtAuthenticationFilter puts there
        controller.submitDecision(dto, auth);

        ArgumentCaptor<InspectionRequestDTO> captor = ArgumentCaptor.forClass(InspectionRequestDTO.class);
        verify(inspectionService).submitDecision(captor.capture());
        assertEquals("Sneha Kulkarni", captor.getValue().getInspectorName());
        assertEquals("sneha.qa", captor.getValue().getInspectorUsername());
        assertEquals(null, captor.getValue().getOperatorUsername());
    }
}
