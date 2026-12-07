package com.aerospace.qa_service.controller;

import com.aerospace.qa_service.dto.FaiPerformRequestDTO;
import com.aerospace.qa_service.dto.FaiResponseDTO;
import com.aerospace.qa_service.service.FaiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaiControllerSignOffTest {

    @Mock
    private FaiService faiService;

    @InjectMocks
    private FaiController controller;

    @Test
    void perform_overridesClientInspectorWithJwtUser() {
        FaiPerformRequestDTO dto = new FaiPerformRequestDTO();
        dto.setInspectorName("Fake");
        dto.setInspectorUsername("spoofed.user");
        when(faiService.performFai(eq(7L), any())).thenReturn(FaiResponseDTO.builder().build());

        var auth = new UsernamePasswordAuthenticationToken("sneha.qa", null, List.of());
        auth.setDetails("Sneha K");

        controller.perform(7L, dto, auth);

        ArgumentCaptor<FaiPerformRequestDTO> captor = ArgumentCaptor.forClass(FaiPerformRequestDTO.class);
        verify(faiService).performFai(eq(7L), captor.capture());
        assertEquals("sneha.qa", captor.getValue().getInspectorUsername());
        assertEquals("Sneha K", captor.getValue().getInspectorName());
    }
}
