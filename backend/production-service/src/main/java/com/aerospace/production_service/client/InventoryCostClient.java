package com.aerospace.production_service.client;

import com.aerospace.production_service.client.dto.ExternalApiResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;

/** Best-effort lookup of item-master standard unit cost from inventory-service for job costing. */
@Component
@RequiredArgsConstructor
@Slf4j
public class InventoryCostClient {

    private final RestTemplate restTemplate;
    private final HttpServletRequest request;

    @Value("${services.inventory.base-url}")
    private String inventoryBaseUrl;

    public BigDecimal getPartUnitPrice(Long partId) {
        if (partId == null) return BigDecimal.ZERO;
        try {
            HttpHeaders headers = new HttpHeaders();
            String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (auth != null) {
                headers.set(HttpHeaders.AUTHORIZATION, auth);
            }
            ExternalApiResponse<PartPriceSnapshot> res = restTemplate.exchange(
                    inventoryBaseUrl + "/inventory/" + partId,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    new ParameterizedTypeReference<ExternalApiResponse<PartPriceSnapshot>>() {}
            ).getBody();
            if (res != null && res.getData() != null && res.getData().getUnitPrice() != null) {
                return res.getData().getUnitPrice();
            }
        } catch (Exception ex) {
            log.debug("[COSTING] Could not fetch unitPrice for partId={}: {}", partId, ex.getMessage());
        }
        return BigDecimal.ZERO;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PartPriceSnapshot {
        private Long id;
        private BigDecimal unitPrice;
    }
}
