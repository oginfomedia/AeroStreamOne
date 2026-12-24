package com.aerospace.reporting_service.client;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * Best-effort HTTP fan-out client used by AerospaceKpiServiceImpl to aggregate
 * live KPIs across microservices without crashing if a sibling service is offline.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AerospaceKpiClient {

    private final RestTemplate restTemplate;
    private final HttpServletRequest request;

    @Value("${services.sales.base-url}")
    private String salesBaseUrl;

    @Value("${services.production.base-url}")
    private String productionBaseUrl;

    @Value("${services.production-resource.base-url}")
    private String resourceBaseUrl;

    @Value("${services.procurement.base-url}")
    private String procurementBaseUrl;

    @Value("${services.inventory.base-url}")
    private String inventoryBaseUrl;

    @Value("${services.finance.base-url}")
    private String financeBaseUrl;

    public List<Map<String, Object>> getSalesOrders() {
        return getWrappedList(salesBaseUrl + "/sales/orders");
    }

    public List<Map<String, Object>> getProgramContracts() {
        return getWrappedList(salesBaseUrl + "/sales/contracts");
    }

    public List<Map<String, Object>> getProductionOrders() {
        return getWrappedList(productionBaseUrl + "/production");
    }

    public Map<String, Object> getCostingSummary() {
        return getWrappedMap(productionBaseUrl + "/production/costing/summary");
    }

    public Map<String, Object> getGanttSchedule() {
        return getWrappedMap(productionBaseUrl + "/production/schedule/gantt");
    }

    public List<Map<String, Object>> getMachines() {
        return getWrappedList(resourceBaseUrl + "/resources/machines");
    }

    public List<Map<String, Object>> getEmployees() {
        return getWrappedList(resourceBaseUrl + "/resources/employees");
    }

    public List<Map<String, Object>> getSuppliers() {
        return getRawList(procurementBaseUrl + "/suppliers");
    }

    public Map<String, Object> getSupplierScorecard(Long supplierId) {
        return getRawMap(procurementBaseUrl + "/suppliers/" + supplierId + "/scorecard");
    }

    public List<Map<String, Object>> getNcrs() {
        return getWrappedList(inventoryBaseUrl + "/inventory/ncr");
    }

    public List<Map<String, Object>> getPlants() {
        return getWrappedList(financeBaseUrl + "/finance/plants");
    }

    public List<Map<String, Object>> getExchangeRates() {
        return getWrappedList(financeBaseUrl + "/finance/currency/exchange-rates");
    }

    public List<Map<String, Object>> getOrganizations() {
        return getWrappedList(financeBaseUrl + "/finance/organizations");
    }

    public List<Map<String, Object>> getCustomerInvoices() {
        return getWrappedList(financeBaseUrl + "/finance/ar/invoices/documents");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> getWrappedList(String url) {
        try {
            Map<String, Object> body = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
            if (body != null && body.get("data") instanceof List<?> list) {
                return (List<Map<String, Object>>) list;
            }
        } catch (Exception ex) {
            log.debug("[KPI] Optional call failed ({}): {}", url, ex.getMessage());
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getWrappedMap(String url) {
        try {
            Map<String, Object> body = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
            if (body != null && body.get("data") instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
        } catch (Exception ex) {
            log.debug("[KPI] Optional call failed ({}): {}", url, ex.getMessage());
        }
        return Map.of();
    }

    private List<Map<String, Object>> getRawList(String url) {
        try {
            List<Map<String, Object>> body = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<List<Map<String, Object>>>() {}).getBody();
            return body != null ? body : List.of();
        } catch (Exception ex) {
            log.debug("[KPI] Optional raw list failed ({}): {}", url, ex.getMessage());
            return List.of();
        }
    }

    private Map<String, Object> getRawMap(String url) {
        try {
            Map<String, Object> body = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(authHeaders()),
                    new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
            return body != null ? body : Map.of();
        } catch (Exception ex) {
            log.debug("[KPI] Optional raw map failed ({}): {}", url, ex.getMessage());
            return Map.of();
        }
    }

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (auth != null) headers.set(HttpHeaders.AUTHORIZATION, auth);
        return headers;
    }
}
