package com.aerospace.inventory_service.client;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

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

    @SuppressWarnings("unchecked")
    public List<String> findActiveProductionOrders(Long partId, List<String> warnings) {
        try {
            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    productionBaseUrl + "/production/needing-part/" + partId,
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {}
            );
            Object data = res.getBody() != null ? res.getBody().get("data") : null;
            if (!(data instanceof List<?> list)) return List.of();
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    String status = String.valueOf(m.get("status"));
                    if (!"COMPLETED".equals(status) && !"CANCELLED".equals(status)) {
                        out.add(m.get("poNumber") + " (" + status + ")");
                    }
                }
            }
            return out;
        } catch (Exception ex) {
            warnings.add("WIP check unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    public List<String> findAffectedRoutings(String skuCode, List<String> warnings) {
        try {
            ResponseEntity<Map<String, Object>> res = restTemplate.exchange(
                    productionBaseUrl + "/production/routing-templates?partNumber=" + skuCode,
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

    @SuppressWarnings("unchecked")
    public List<String> findOpenPurchaseOrders(String skuCode, List<String> warnings) {
        try {
            ResponseEntity<List<Map<String, Object>>> res = restTemplate.exchange(
                    procurementBaseUrl + "/purchase-orders",
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<>() {}
            );
            List<Map<String, Object>> pos = res.getBody();
            if (pos == null) return List.of();
            Set<String> closed = Set.of("RECEIVED", "CANCELLED", "CLOSED", "REJECTED");
            List<String> out = new ArrayList<>();
            for (Map<String, Object> po : pos) {
                String status = String.valueOf(po.get("status"));
                if (closed.contains(status)) continue;
                Object linesObj = po.get("lineItems");
                if (linesObj instanceof List<?> lines) {
                    boolean matches = lines.stream().anyMatch(l ->
                            l instanceof Map<?, ?> lm && skuCode.equalsIgnoreCase(String.valueOf(lm.get("skuCode"))));
                    if (matches) {
                        out.add(po.get("poNumber") + " (" + status + ")");
                    }
                }
            }
            return out;
        } catch (Exception ex) {
            warnings.add("Open PO check unavailable (" + ex.getMessage() + ")");
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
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
        } catch (Exception ex) {
            log.warn("[ECO] Auto Delta FAI trigger skipped/failed for partId={} rev={}: {}", partId, newRevision, ex.getMessage());
            warnings.add("Delta FAI auto-open note: " + ex.getMessage());
            return null;
        }
    }
}