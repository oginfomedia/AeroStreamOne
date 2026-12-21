package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.dto.MrpDTOs.*;

import java.util.List;

public interface MrpService {
    List<ForecastResponse> listForecasts();
    ForecastResponse createForecast(ForecastRequest request, String actor);
    void cancelForecast(Long id);

    MrpRunResponse runMrp(RunMrpRequest request, String actor);
    List<MrpRunResponse> listRuns();
    MrpRunResponse getRun(Long id);

    MrpPlannedOrderResponse convertPlannedOrder(Long plannedOrderId);
    MrpPlannedOrderResponse dismissPlannedOrder(Long plannedOrderId);
}
