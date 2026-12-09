package com.aerospace.production_service.client;

import com.aerospace.production_service.client.dto.CalibrationUsabilityInfo;
import com.aerospace.production_service.client.dto.ExternalApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

// Synchronous call into qa-service's calibration register — same pattern as
// ProductionResourceClient: forwards the caller's own JWT so qa-service's
// @PreAuthorize applies exactly as if the user had called it directly.
@Component
@RequiredArgsConstructor
public class QaServiceClient {

    private final RestTemplate restTemplate;
    private final HttpServletRequest request;

    @Value("${services.qa.base-url}")
    private String baseUrl;

    // GET — safe to retry on a connect/read timeout.
    @Retry(name = "qaService")
    @CircuitBreaker(name = "qaService", fallbackMethod = "checkCalibrationFallback")
    public CalibrationUsabilityInfo checkCalibration(String assetTag) {
        // A URI (not a String) so RestTemplate doesn't re-encode an already-encoded tag.
        java.net.URI url = UriComponentsBuilder.fromUriString(baseUrl + "/qa/calibration/equipment/usability")
                .queryParam("assetTag", assetTag)
                .encode().build().toUri();
        HttpHeaders headers = new HttpHeaders();
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null) {
            headers.set(HttpHeaders.AUTHORIZATION, authHeader);
        }
        ExternalApiResponse<CalibrationUsabilityInfo> body = restTemplate.exchange(url, HttpMethod.GET,
                new HttpEntity<>(headers),
                new ParameterizedTypeReference<ExternalApiResponse<CalibrationUsabilityInfo>>() {}).getBody();
        return body != null ? body.getData() : null;
    }

    // Fail CLOSED: a calibration claim that can't be verified must not be written into
    // the eDHR as if it had been. The operator can retry, or leave the tag blank.
    private CalibrationUsabilityInfo checkCalibrationFallback(String assetTag, Throwable ex) {
        throw new IllegalStateException("Could not verify calibration of tool " + assetTag
                + " — qa-service is unavailable (" + ex.getMessage() + "). Try again, or leave the tag blank.");
    }
}
