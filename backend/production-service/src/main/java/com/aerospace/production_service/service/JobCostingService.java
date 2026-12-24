package com.aerospace.production_service.service;

import com.aerospace.production_service.dto.JobCostingDTOs.ContractActualCostDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.CostingSummaryDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.OrderCostBreakdownDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.UpdateOrderCostConfigRequest;

/** Service interface for Job & Program Costing and WIP Valuation. */
public interface JobCostingService {

    CostingSummaryDTO getCostingSummary();

    OrderCostBreakdownDTO getOrderCosting(Long orderId);

    OrderCostBreakdownDTO updateOrderCostConfig(Long orderId, UpdateOrderCostConfigRequest request);

    ContractActualCostDTO getContractActualCost(String contractNumber);
}
