package com.aerospace.order_service.service;

import com.aerospace.order_service.dto.ApiResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;

/** Calls production-resource-service to verify Part 66 / A&P mechanic licence rating & expiry. */
@Component
@RequiredArgsConstructor
@Slf4j
public class MroResourceClient {

    private final RestTemplate restTemplate;
    private final HttpServletRequest request;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Value("${services.production-resource.base-url}")
    private String resourceBaseUrl;

    public LicenceVerificationResult verifyMechanicLicence(String licenceNumber, String aircraftType) {
        URI uri = UriComponentsBuilder.fromHttpUrl(resourceBaseUrl + "/resources/licences/verify")
                .queryParam("licenceNumber", licenceNumber)
                .queryParam("aircraftType", aircraftType != null ? aircraftType : "")
                .build()
                .toUri();
        HttpHeaders headers = new HttpHeaders();
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (auth != null) headers.set(HttpHeaders.AUTHORIZATION, auth);

        try {
            ApiResponse<LicenceVerificationResult> res = restTemplate.exchange(
                    uri,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    new ParameterizedTypeReference<ApiResponse<LicenceVerificationResult>>() {}
            ).getBody();
            if (res == null || res.getData() == null) {
                throw new IllegalStateException("Empty verification response from production-resource-service.");
            }
            return res.getData();
        } catch (HttpStatusCodeException ex) {
            String msg = extractErrorMessage(ex);
            if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 404) {
                throw new IllegalArgumentException(msg);
            }
            throw new IllegalStateException(msg);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to verify mechanic licence (production-resource-service unreachable): " + ex.getMessage());
        }
    }

    private String extractErrorMessage(HttpStatusCodeException ex) {
        String raw = ex.getResponseBodyAsString();
        if (raw == null || raw.isBlank()) return ex.getStatusText();
        try {
            JsonNode root = OBJECT_MAPPER.readTree(raw);
            String message = root.hasNonNull("message") ? root.get("message").asText() : null;
            String data = root.hasNonNull("data") && root.get("data").isTextual() ? root.get("data").asText() : null;
            if (data != null && !data.isBlank() && (message == null || "NOT_FOUND".equalsIgnoreCase(message) || "ERROR".equalsIgnoreCase(message) || "CONFLICT".equalsIgnoreCase(message))) {
                return data;
            }
            if (message != null && !message.isBlank() && !"ERROR".equalsIgnoreCase(message)) {
                return message;
            }
            if (data != null && !data.isBlank()) return data;
        } catch (Exception ignored) {
        }
        return raw;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LicenceVerificationResult {
        private boolean valid;
        private String reason;
        private String licenceNumber;
        private String holderName;
        private String holderEmployeeCode;
        private String authority;
        private String licenceCategory;
        private String typeRatings;
        private LocalDate expiryDate;
    }
}
