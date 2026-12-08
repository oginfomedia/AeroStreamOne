package com.aerospace.qa_service.controller;

import com.aerospace.qa_service.dto.CocGenerateRequest;
import com.aerospace.qa_service.dto.CocResponse;
import com.aerospace.qa_service.service.CocService;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CocControllerSignOffTest {

    @Mock private CocService cocService;
    @InjectMocks private CocController controller;

    private CocGenerateRequest spoofedRequest() {
        CocGenerateRequest r = new CocGenerateRequest();
        r.setInspectionReportId(55L);
        r.setIssuedBy("Fake Person");
        r.setIssuedByUsername("spoofed.user");
        return r;
    }

    @Test
    void generate_overridesClientIssuerWithJwtUser() {
        when(cocService.generate(any())).thenReturn(CocResponse.builder().build());
        var auth = new UsernamePasswordAuthenticationToken("sneha.qa", null, List.of());
        auth.setDetails("Sneha Kulkarni");

        controller.generate(spoofedRequest(), auth);

        ArgumentCaptor<CocGenerateRequest> captor = ArgumentCaptor.forClass(CocGenerateRequest.class);
        verify(cocService).generate(captor.capture());
        assertEquals("sneha.qa", captor.getValue().getIssuedByUsername());
        assertEquals("Sneha Kulkarni", captor.getValue().getIssuedBy());
    }

    @Test
    void generate_noFullName_fallsBackToUsername() {
        when(cocService.generate(any())).thenReturn(CocResponse.builder().build());
        var auth = new UsernamePasswordAuthenticationToken("sneha.qa", null, List.of());

        controller.generate(spoofedRequest(), auth);

        ArgumentCaptor<CocGenerateRequest> captor = ArgumentCaptor.forClass(CocGenerateRequest.class);
        verify(cocService).generate(captor.capture());
        assertEquals("sneha.qa", captor.getValue().getIssuedBy());
    }
}
