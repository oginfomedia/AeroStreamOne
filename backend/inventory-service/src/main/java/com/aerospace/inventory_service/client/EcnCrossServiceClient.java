package com.aerospace.inventory_service.client;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.*;

@Component
@RequiredArgsConstructor
@Slf4j
public class EcnCrossServiceClient {

    private final RestTemplate restTemplate;
    private final HttpServletRequest httpRequest;

    @Value("${services.production.base-url}")
    private String productionBaseUrl;

    @Value("${services.procurement.base-url}")
    private String procurementBaseUrl;

    @Value("${services.qa.base-url}")
    private String qaBaseUrl;

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String auth = httpRequest.getHeader(HttpHeaders.AUTHORIZATION);
        if (auth != null && !auth.isBlank()) {
            headers.set(HttpHeaders.AUTHORIZATION, auth);
        }
        return headers;
    }

    // Open production orders (any status but COMPLETED / CANCELLED) using this part on any BOM line,
    // Work-Order-linked or not, issued or not. Response: ApiResponse<List<{poNumber, status, woNumber}>>.
    public List<String> findActiveProductionOrders(Long partId, List<String> warnings) {
        try {
            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    productionBaseUrl + "/production/active-using-part/" + partId,
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {}
            );
            Object data = res.getBody() != null ? res.getBody().get("data") : null;
            if (!(data instanceof List<?> list)) return List.of();
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    Object wo = m.get("woNumber");
                    out.add(m.get("poNumber") + " (" + m.get("status") + ")"
                            + (wo != null ? " — WO " + wo : ""));
                }
            }
            return out;
        } catch (Exception ex) {
            warnings.add("WIP check unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    public List<String> findAffectedRoutings(String skuCode, List<String> warnings) {
        try {
            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    UriComponentsBuilder.fromUriString(productionBaseUrl + "/production/routing-templates")
                            .queryParam("partNumber", skuCode).encode().toUriString(),
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {}
            );
            Object data = res.getBody() != null ? res.getBody().get("data") : null;
            if (!(data instanceof List<?> list)) return List.of();
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    out.add(m.get("templateCode") + " Rev " + m.get("revisionNumber"));
                }
            }
            return out;
        } catch (Exception ex) {
            warnings.add("Routing check unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    // Uses procurement's narrow lookup (number + status only), which engineering and QA may call.
    // The full PO list is restricted to procurement roles and its lines are under "items".
    public List<String> findOpenPurchaseOrders(String skuCode, List<String> warnings) {
        try {
            ResponseEntity<List<Map<String, Object>>> res = restTemplate.exchange(
                    UriComponentsBuilder.fromUriString(procurementBaseUrl + "/purchase-orders/open-containing-sku")
                            .queryParam("skuCode", skuCode).encode().toUriString(),
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {}
            );
            List<Map<String, Object>> pos = res.getBody();
            if (pos == null) return List.of();
            List<String> out = new ArrayList<>();
            for (Map<String, Object> po : pos) {
                out.add(po.get("poNumber") + " (" + po.get("status") + ")");
            }
            return out;
        } catch (Exception ex) {
            warnings.add("Open PO check unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    public String triggerDeltaFai(Long partId, String partName, String skuCode,
                                  String newRevision, String drawingNumber, List<String> warnings) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("partId", partId);
            body.put("partName", partName);
            body.put("skuCode", skuCode);
            body.put("partRevision", newRevision);
            body.put("drawingNumber", drawingNumber);
            body.put("faiType", "PARTIAL");
            body.put("faiReason", "DESIGN_CHANGE");

            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    qaBaseUrl + "/qa/fai",
                    HttpMethod.POST,
                    new HttpEntity<>(body, authHeaders()),
                    new ParameterizedTypeReference<>() {}
            );
            Object data = res.getBody() != null ? res.getBody().get("data") : null;
            if (data instanceof Map<?, ?> m && m.get("faiNumber") != null) {
                return String.valueOf(m.get("faiNumber"));
            }
            return null;
        } catch (HttpClientErrorException.Conflict ex) {
            // qa-service allows one FAI per part revision; an existing one is not an error here.
            warnings.add("Delta FAI not opened: an FAI already exists for this part at revision " + newRevision + ".");
            return null;
        } catch (Exception ex) {
            log.warn("[ECO] Auto Delta FAI trigger failed for partId={} rev={}: {}", partId, newRevision, ex.getMessage());
            warnings.add("Delta FAI could not be opened automatically (" + ex.getMessage()
                    + "). Open it manually on the First Article page for revision " + newRevision + ".");
            return null;
        }
    }
}