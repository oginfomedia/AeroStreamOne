package com.aerospace.inventory_service.client;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class MrpCrossServiceClient {

    private final RestTemplate restTemplate;
    private final HttpServletRequest httpRequest;

    @Value("${services.sales.base-url}")
    private String salesBaseUrl;

    @Value("${services.procurement.base-url}")
    private String procurementBaseUrl;

    @Value("${services.production.base-url}")
    private String productionBaseUrl;

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String auth = httpRequest.getHeader(HttpHeaders.AUTHORIZATION);
        if (auth != null && !auth.isBlank()) {
            headers.set(HttpHeaders.AUTHORIZATION, auth);
        }
        return headers;
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fetchSalesDemand(boolean includeDrafts, List<String> warnings) {
        try {
            String url = UriComponentsBuilder.fromUriString(salesBaseUrl + "/sales/orders/mrp-demand")
                    .queryParam("includeDrafts", includeDrafts)
                    .toUriString();
            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {});
            Object data = res.getBody() != null ? res.getBody().get("data") : null;
            return data instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
        } catch (Exception ex) {
            warnings.add("Sales demand unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    public List<Map<String, Object>> fetchOpenPoSupply(List<String> warnings) {
        try {
            ResponseEntity<List<Map<String, Object>>> res = restTemplate.exchange(
                    procurementBaseUrl + "/purchase-orders/mrp-supply",
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {});
            return res.getBody() != null ? res.getBody() : List.of();
        } catch (Exception ex) {
            warnings.add("Procurement PO supply unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fetchOpenProductionSupply(List<String> warnings) {
        try {
            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    productionBaseUrl + "/production/mrp-supply",
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {});
            Object data = res.getBody() != null ? res.getBody().get("data") : null;
            return data instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
        } catch (Exception ex) {
            warnings.add("Production WIP supply unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    public String createPurchaseRequisition(Long partId, String partName, String skuCode,
                                            int quantityNeeded, LocalDate requiredBy, String remarks) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("partId", partId);
        body.put("partName", partName);
        body.put("skuCode", skuCode);
        body.put("quantityNeeded", quantityNeeded);
        body.put("requiredByDate", (requiredBy != null ? requiredBy : LocalDate.now()).atTime(17, 0));
        body.put("remarks", remarks);

        ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                procurementBaseUrl + "/purchase-requisitions",
                HttpMethod.POST,
                new HttpEntity<>(body, authHeaders()),
                new ParameterizedTypeReference<>() {});
        Map<String, Object> data = res.getBody();
        if (data != null && data.get("prNumber") != null) {
            return String.valueOf(data.get("prNumber"));
        }
        throw new IllegalStateException("PR was created but prNumber was missing from response.");
    }

    public String createProductionOrder(Long partId, String skuCode, String partName, int qty,
                                        LocalDate startDate, LocalDate endDate, boolean urgent,
                                        String remarks, List<Map<String, Object>> materials) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("productName", partName);
        body.put("productCode", skuCode);
        body.put("outputPartId", partId);
        body.put("outputPartNumber", skuCode);
        body.put("plannedQuantity", qty);
        body.put("priority", urgent ? "HIGH" : "MEDIUM");
        body.put("plannedStartDate", (startDate != null ? startDate : LocalDate.now()).atTime(8, 0));
        body.put("plannedEndDate", (endDate != null ? endDate : LocalDate.now().plusDays(1)).atTime(18, 0));
        body.put("remarks", remarks);
        body.put("materials", materials);

        ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                productionBaseUrl + "/production",
                HttpMethod.POST,
                new HttpEntity<>(body, authHeaders()),
                new ParameterizedTypeReference<>() {});
        Object data = res.getBody() != null ? res.getBody().get("data") : null;
        if (data instanceof Map<?, ?> m && m.get("poNumber") != null) {
            return String.valueOf(m.get("poNumber"));
        }
        throw new IllegalStateException("Production order was created but poNumber was missing from response.");
    }
}
