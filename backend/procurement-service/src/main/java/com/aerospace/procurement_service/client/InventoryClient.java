package com.aerospace.procurement_service.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

// procurement-service's only synchronous call into inventory-service: looks up a part's
// procurement type (BUY / MAKE / MAKE_OR_BUY) so a MAKE item can't be put on a PR or PO.
// Forwards the caller's JWT so inventory's own @PreAuthorize rules apply unchanged.
@Component
@RequiredArgsConstructor
@Slf4j
public class InventoryClient {

    private final RestTemplate restTemplate;

    @Value("${services.inventory.base-url}")
    private String inventoryBaseUrl;

    public Map<String, Object> getPartById(Long partId) {
        return get(UriComponentsBuilder.fromHttpUrl(inventoryBaseUrl + "/inventory/{id}")
                .buildAndExpand(partId).toUri(), "part id " + partId);
    }

    public Map<String, Object> getPartBySku(String skuCode) {
        return get(UriComponentsBuilder.fromHttpUrl(inventoryBaseUrl + "/inventory/sku/{sku}")
                .buildAndExpand(skuCode).encode().toUri(), "SKU " + skuCode);
    }

    /** Throws if the part is a MAKE item (built in-house, never purchased). */
    public void assertPurchasable(Map<String, Object> part, String label) {
        Object type = part.get("procurementType");
        if (type != null && "MAKE".equalsIgnoreCase(type.toString())) {
            throw new IllegalStateException("'" + label + "' is a MAKE item (manufactured in-house) and cannot be "
                    + "purchased. Plan a Production Order instead, or change its Procurement Type to BUY or "
                    + "MAKE_OR_BUY in Inventory.");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> get(URI uri, String what) {
        HttpHeaders headers = new HttpHeaders();
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String auth = attrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (auth != null) headers.set(HttpHeaders.AUTHORIZATION, auth);
        }
        try {
            Map<String, Object> body = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers),
                    new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
            Object data = body != null ? body.get("data") : null;
            if (data instanceof Map<?, ?> m) return (Map<String, Object>) m;
            throw new IllegalArgumentException("Inventory returned no data for " + what + ".");
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND || e.getStatusCode() == HttpStatus.BAD_REQUEST) {
                throw new IllegalArgumentException("Part not found in Inventory: " + what + ".");
            }
            log.error("[INVENTORY-CLIENT] {} lookup failed: {} {}", what, e.getStatusCode(), e.getResponseBodyAsString());
            throw new IllegalStateException("Could not verify " + what + " with Inventory (" + e.getStatusCode() + ").");
        } catch (ResourceAccessException e) {
            throw new IllegalStateException("Inventory service is currently unavailable — try again shortly.");
        }
    }
}
