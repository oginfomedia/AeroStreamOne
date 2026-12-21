package com.aerospace.sales_service.service;

import com.aerospace.sales_service.dto.ContractDTOs.*;

import java.util.List;

public interface AerospaceContractService {

    List<ContractResponse> listContracts();

    ContractResponse getContract(Long id);

    ContractResponse createContract(CreateContractRequest request, String username);

    ContractResponse addClin(Long contractId, AddClinRequest request);

    ContractResponse updateClinProgress(Long contractId, Long clinId, UpdateClinProgressRequest request);

    ContractResponse addMilestone(Long contractId, AddMilestoneRequest request);

    ContractResponse markMilestoneReady(Long contractId, Long milestoneId);

    ContractResponse billMilestone(Long contractId, Long milestoneId, BillMilestoneRequest request, String username);

    ContractResponse recordActualCost(Long contractId, RecordActualCostRequest request);
}
