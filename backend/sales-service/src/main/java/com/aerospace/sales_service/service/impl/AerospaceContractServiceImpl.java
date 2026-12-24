package com.aerospace.sales_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.sales_service.client.SalesResourceClient;
import com.aerospace.sales_service.dto.ContractDTOs.*;
import com.aerospace.sales_service.entity.ContractClin;
import com.aerospace.sales_service.entity.ContractMilestone;
import com.aerospace.sales_service.entity.Customer;
import com.aerospace.sales_service.entity.ProgramContract;
import com.aerospace.sales_service.exception.ResourceNotFoundException;
import com.aerospace.sales_service.repository.ContractClinRepository;
import com.aerospace.sales_service.repository.ContractMilestoneRepository;
import com.aerospace.sales_service.repository.CustomerRepository;
import com.aerospace.sales_service.repository.ProgramContractRepository;
import com.aerospace.sales_service.service.AerospaceContractService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AerospaceContractServiceImpl implements AerospaceContractService {

    private final ProgramContractRepository contractRepository;
    private final ContractClinRepository clinRepository;
    private final ContractMilestoneRepository milestoneRepository;
    private final CustomerRepository customerRepository;
    private final DocumentSequenceService documentSequenceService;
    private final SalesResourceClient salesResourceClient;
    private final com.aerospace.sales_service.event.producer.SalesProducer salesProducer;

    private static final java.util.Set<String> CLIN_STATUSES = java.util.Set.of("OPEN", "IN_PROGRESS", "COMPLETED", "ON_HOLD", "CANCELLED");

    @Override
    @Transactional(readOnly = true)
    public List<ContractResponse> listContracts() {
        return contractRepository.findAllByOrderByIdDesc().stream()
                .map(this::toDTO)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ContractResponse getContract(Long id) {
        return toDTO(findOrThrow(id));
    }

    @Override
    @Transactional
    public ContractResponse createContract(CreateContractRequest request, String username) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new IllegalArgumentException("Contract endDate must not be before startDate.");
        }
        String cType = request.getContractType().trim().toUpperCase();
        if (!java.util.Set.of("FIXED_PRICE", "FFP", "FIRM_FIXED_PRICE", "TIME_AND_MATERIALS", "COST_PLUS", "IDIQ").contains(cType)) {
            throw new IllegalArgumentException("Invalid contractType: " + request.getContractType());
        }
        String cStatus = (request.getStatus() != null && !request.getStatus().isBlank())
                ? request.getStatus().trim().toUpperCase() : "ACTIVE";
        if (!java.util.Set.of("DRAFT", "ACTIVE", "COMPLETED", "CLOSED", "CANCELLED").contains(cStatus)) {
            throw new IllegalArgumentException("Invalid contract status: " + cStatus);
        }
        Customer customer = customerRepository.findById(request.getCustomerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found: " + request.getCustomerId()));

        String number = (request.getContractNumber() != null && !request.getContractNumber().isBlank())
                ? request.getContractNumber().trim().toUpperCase()
                : documentSequenceService.generate("CTR");

        if (contractRepository.existsByContractNumberIgnoreCase(number)) {
            throw new IllegalStateException("Contract number already exists: " + number);
        }

        BigDecimal totalVal = request.getTotalContractValue() != null
                ? request.getTotalContractValue() : BigDecimal.ZERO;
        if (totalVal.signum() < 0) {
            throw new IllegalArgumentException("totalContractValue cannot be negative.");
        }
        if (request.getBudgetAtCompletion() != null && request.getBudgetAtCompletion().signum() < 0) {
            throw new IllegalArgumentException("budgetAtCompletion cannot be negative.");
        }
        BigDecimal bac = (request.getBudgetAtCompletion() != null && request.getBudgetAtCompletion().compareTo(BigDecimal.ZERO) > 0)
                ? request.getBudgetAtCompletion() : totalVal;

        ProgramContract saved = contractRepository.save(ProgramContract.builder()
                .contractNumber(number)
                .programCode(request.getProgramCode().trim().toUpperCase())
                .title(request.getTitle().trim())
                .customerId(customer.getId())
                .customerName(customer.getName())
                .contractType(cType)
                .currency(request.getCurrency() != null && !request.getCurrency().isBlank()
                        ? request.getCurrency().trim().toUpperCase() : "USD")
                .totalContractValue(totalVal)
                .budgetAtCompletion(bac)
                .actualCostIncurred(BigDecimal.ZERO)
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .status(cStatus)
                .notes(request.getNotes())
                .createdBy(username)
                .build());
        log.info("[CONTRACT] Created {} ({}) for customer {}", saved.getContractNumber(), saved.getContractType(), customer.getName());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ContractResponse addClin(Long contractId, AddClinRequest request) {
        // Lock the contract row: the duplicate-CLIN check below is read-then-insert and
        // contract_clins has no unique (contract_id, clin_number) constraint.
        ProgramContract contract = contractRepository.lockById(contractId)
                .orElseThrow(() -> new ResourceNotFoundException("Contract not found: " + contractId));
        String clinNo = request.getClinNumber().trim();
        if (contract.getClins().stream().anyMatch(c -> clinNo.equalsIgnoreCase(c.getClinNumber()))) {
            throw new IllegalStateException("CLIN " + clinNo + " already exists on contract " + contract.getContractNumber());
        }
        int qty = request.getQuantity() != null ? request.getQuantity() : 1;
        if (qty < 1) {
            throw new IllegalArgumentException("CLIN quantity must be at least 1.");
        }
        BigDecimal unitPrice = request.getUnitPrice() != null ? request.getUnitPrice() : BigDecimal.ZERO;
        if (unitPrice.signum() < 0) {
            throw new IllegalArgumentException("CLIN unitPrice cannot be negative.");
        }
        BigDecimal total = unitPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal pct = clampPercent(request.getPercentComplete());

        ContractClin clin = ContractClin.builder()
                .contract(contract)
                .clinNumber(clinNo)
                .description(request.getDescription().trim())
                .partNumber(request.getPartNumber() != null && !request.getPartNumber().isBlank()
                        ? request.getPartNumber().trim() : null)
                .clinType(request.getClinType() != null && !request.getClinType().isBlank()
                        ? request.getClinType().trim().toUpperCase() : "FFP")
                .quantity(qty)
                .unitPrice(unitPrice)
                .totalValue(total)
                .plannedDueDate(request.getPlannedDueDate())
                .percentComplete(pct)
                .status(pct.compareTo(new BigDecimal("100")) >= 0 ? "COMPLETED"
                        : (pct.compareTo(BigDecimal.ZERO) > 0 ? "IN_PROGRESS" : "OPEN"))
                .build();
        clinRepository.save(clin);
        contract.getClins().add(clin);
        recalculateContractTotalsFromClins(contract);
        contractRepository.save(contract);
        return toDTO(findOrThrow(contractId));
    }

    @Override
    @Transactional
    public ContractResponse updateClinProgress(Long contractId, Long clinId, UpdateClinProgressRequest request) {
        ProgramContract contract = findOrThrow(contractId);
        ContractClin clin = clinRepository.findById(clinId)
                .orElseThrow(() -> new ResourceNotFoundException("CLIN not found: " + clinId));
        if (!clin.getContract().getId().equals(contract.getId())) {
            throw new IllegalArgumentException("CLIN does not belong to contract " + contractId);
        }
        BigDecimal pct = request.getPercentComplete();
        if (pct == null || pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("percentComplete must be between 0 and 100.");
        }
        clin.setPercentComplete(pct);
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            String st = request.getStatus().trim().toUpperCase();
            if (!CLIN_STATUSES.contains(st)) {
                throw new IllegalArgumentException("Invalid CLIN status: " + request.getStatus() + ". Allowed: " + CLIN_STATUSES);
            }
            clin.setStatus(st);
        } else {
            clin.setStatus(pct.compareTo(new BigDecimal("100")) >= 0 ? "COMPLETED"
                    : (pct.compareTo(BigDecimal.ZERO) > 0 ? "IN_PROGRESS" : "OPEN"));
        }
        clinRepository.save(clin);
        return toDTO(findOrThrow(contractId));
    }

    @Override
    @Transactional
    public ContractResponse addMilestone(Long contractId, AddMilestoneRequest request) {
        // Locked so two concurrent adds cannot both pass the contract-value limit below.
        ProgramContract contract = contractRepository.lockById(contractId)
                .orElseThrow(() -> new ResourceNotFoundException("Contract not found: " + contractId));
        BigDecimal pct = request.getBillingPercent() != null ? request.getBillingPercent() : BigDecimal.ZERO;
        if (pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Milestone billingPercent must be between 0 and 100.");
        }
        BigDecimal amount = request.getAmount();
        if (amount != null && amount.signum() < 0) {
            throw new IllegalArgumentException("Milestone amount cannot be negative.");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            BigDecimal base = contract.getTotalContractValue() != null ? contract.getTotalContractValue() : BigDecimal.ZERO;
            amount = base.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Milestone amount must be greater than zero.");
        }
        BigDecimal tcv = contract.getTotalContractValue() != null ? contract.getTotalContractValue() : BigDecimal.ZERO;
        if (tcv.signum() > 0) {
            BigDecimal scheduled = contract.getMilestones().stream()
                    .map(m -> m.getAmount() != null ? m.getAmount() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (scheduled.add(amount).compareTo(tcv) > 0) {
                throw new IllegalArgumentException("Milestones would total " + scheduled.add(amount)
                        + ", more than the contract value " + tcv + ".");
            }
        }
        ContractMilestone ms = ContractMilestone.builder()
                .contract(contract)
                .milestoneCode(request.getMilestoneCode().trim())
                .description(request.getDescription().trim())
                .billingPercent(pct)
                .amount(amount.setScale(2, RoundingMode.HALF_UP))
                .dueDate(request.getDueDate())
                .status("PENDING")
                .build();
        milestoneRepository.save(ms);
        contract.getMilestones().add(ms);
        return toDTO(findOrThrow(contractId));
    }

    @Override
    @Transactional
    public ContractResponse markMilestoneReady(Long contractId, Long milestoneId) {
        ContractMilestone ms = findMilestoneForContract(contractId, milestoneId);
        assertContractOpenForBilling(ms.getContract());
        if ("BILLED".equals(ms.getStatus()) || "PAID".equals(ms.getStatus())) {
            throw new IllegalStateException("Milestone is already " + ms.getStatus());
        }
        ms.setStatus("READY_TO_BILL");
        milestoneRepository.save(ms);
        return toDTO(findOrThrow(contractId));
    }

    @Override
    @Transactional
    public ContractResponse billMilestone(Long contractId, Long milestoneId, BillMilestoneRequest request, String username) {
        // Lock the milestone row so concurrent bill requests serialise on the BILLED check.
        ContractMilestone ms = milestoneRepository.lockById(milestoneId)
                .orElseThrow(() -> new ResourceNotFoundException("Milestone not found: " + milestoneId));
        if (!ms.getContract().getId().equals(contractId)) {
            throw new IllegalArgumentException("Milestone does not belong to contract " + contractId);
        }
        assertContractOpenForBilling(ms.getContract());
        if ("BILLED".equals(ms.getStatus()) || "PAID".equals(ms.getStatus())) {
            throw new IllegalStateException("Milestone is already billed: " + ms.getInvoiceRef());
        }
        String invRef = (request != null && request.getInvoiceRef() != null && !request.getInvoiceRef().isBlank())
                ? request.getInvoiceRef().trim()
                : documentSequenceService.generate("CINV");
        ms.setStatus("BILLED");
        ms.setInvoiceRef(invRef);
        ms.setBilledBy(username);
        ms.setBilledAt(LocalDateTime.now());
        milestoneRepository.save(ms);
        log.info("[CONTRACT] Milestone {} billed as {} by {}", ms.getMilestoneCode(), invRef, username);
        ProgramContract c = ms.getContract();
        var event = com.aerospace.sales_service.event.ContractMilestoneBilledEvent.builder()
                .invoiceRef(invRef).contractNumber(c.getContractNumber()).programCode(c.getProgramCode())
                .milestoneCode(ms.getMilestoneCode()).description(ms.getDescription())
                .customerId(c.getCustomerId()).customerName(c.getCustomerName())
                .customerCode(customerRepository.findById(c.getCustomerId()).map(com.aerospace.sales_service.entity.Customer::getCustomerCode).orElse(null))
                .amount(ms.getAmount()).currency(c.getCurrency())
                .billedBy(username).build();
        // Only tell finance once the BILLED state is committed, so a rollback cannot leave an orphan invoice.
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { salesProducer.sendContractMilestoneBilled(event); }
                    });
        } else {
            salesProducer.sendContractMilestoneBilled(event);
        }
        return toDTO(findOrThrow(contractId));
    }

    @Override
    @Transactional
    public ContractResponse recordActualCost(Long contractId, RecordActualCostRequest request) {
        ProgramContract contract = findOrThrow(contractId);
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Actual cost amount must be non-negative.");
        }
        BigDecimal current = contract.getActualCostIncurred() != null ? contract.getActualCostIncurred() : BigDecimal.ZERO;
        contract.setActualCostIncurred(current.add(request.getAmount()).setScale(2, RoundingMode.HALF_UP));
        contractRepository.save(contract);
        return toDTO(findOrThrow(contractId));
    }

    private void recalculateContractTotalsFromClins(ProgramContract contract) {
        BigDecimal sumClins = contract.getClins().stream()
                .map(ContractClin::getTotalValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sumClins.compareTo(BigDecimal.ZERO) > 0 && contract.getTotalContractValue().compareTo(BigDecimal.ZERO) == 0) {
            contract.setTotalContractValue(sumClins);
            if (contract.getBudgetAtCompletion().compareTo(BigDecimal.ZERO) == 0) {
                contract.setBudgetAtCompletion(sumClins);
            }
        }
    }

    private ContractMilestone findMilestoneForContract(Long contractId, Long milestoneId) {
        ContractMilestone ms = milestoneRepository.findById(milestoneId)
                .orElseThrow(() -> new ResourceNotFoundException("Milestone not found: " + milestoneId));
        if (!ms.getContract().getId().equals(contractId)) {
            throw new IllegalArgumentException("Milestone does not belong to contract " + contractId);
        }
        return ms;
    }

    private void assertContractOpenForBilling(ProgramContract contract) {
        if (contract != null && ("CANCELLED".equalsIgnoreCase(contract.getStatus()) || "CLOSED".equalsIgnoreCase(contract.getStatus()))) {
            throw new IllegalStateException("Cannot bill milestone on a " + contract.getStatus() + " contract.");
        }
    }

    private ProgramContract findOrThrow(Long id) {
        return contractRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Contract not found: " + id));
    }

    private BigDecimal clampPercent(BigDecimal value) {
        if (value == null) return BigDecimal.ZERO;
        if (value.compareTo(BigDecimal.ZERO) < 0) return BigDecimal.ZERO;
        if (value.compareTo(new BigDecimal("100")) > 0) return new BigDecimal("100");
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private ContractResponse toDTO(ProgramContract c) {
        List<ClinResponse> clinDtos = c.getClins().stream()
                .map(cl -> ClinResponse.builder()
                        .id(cl.getId())
                        .clinNumber(cl.getClinNumber())
                        .description(cl.getDescription())
                        .partNumber(cl.getPartNumber())
                        .clinType(cl.getClinType())
                        .quantity(cl.getQuantity())
                        .unitPrice(cl.getUnitPrice())
                        .totalValue(cl.getTotalValue())
                        .plannedDueDate(cl.getPlannedDueDate())
                        .percentComplete(cl.getPercentComplete())
                        .status(cl.getStatus())
                        .build())
                .toList();

        List<MilestoneResponse> milestoneDtos = c.getMilestones().stream()
                .map(m -> MilestoneResponse.builder()
                        .id(m.getId())
                        .milestoneCode(m.getMilestoneCode())
                        .description(m.getDescription())
                        .billingPercent(m.getBillingPercent())
                        .amount(m.getAmount())
                        .dueDate(m.getDueDate())
                        .status(m.getStatus())
                        .invoiceRef(m.getInvoiceRef())
                        .billedBy(m.getBilledBy())
                        .billedAt(m.getBilledAt())
                        .build())
                .toList();

        EvmMetrics evm = computeEvm(c);

        return ContractResponse.builder()
                .id(c.getId())
                .contractNumber(c.getContractNumber())
                .programCode(c.getProgramCode())
                .title(c.getTitle())
                .customerId(c.getCustomerId())
                .customerName(c.getCustomerName())
                .contractType(c.getContractType())
                .currency(c.getCurrency())
                .totalContractValue(c.getTotalContractValue())
                .budgetAtCompletion(c.getBudgetAtCompletion())
                .actualCostIncurred(c.getActualCostIncurred())
                .startDate(c.getStartDate())
                .endDate(c.getEndDate())
                .status(c.getStatus())
                .notes(c.getNotes())
                .createdBy(c.getCreatedBy())
                .createdAt(c.getCreatedAt())
                .clins(clinDtos)
                .milestones(milestoneDtos)
                .evm(evm)
                .build();
    }

    private EvmMetrics computeEvm(ProgramContract c) {
        BigDecimal bac = (c.getBudgetAtCompletion() != null && c.getBudgetAtCompletion().compareTo(BigDecimal.ZERO) > 0)
                ? c.getBudgetAtCompletion()
                : (c.getTotalContractValue() != null ? c.getTotalContractValue() : BigDecimal.ZERO);

        LocalDate today = LocalDate.now();

        // 1. BCWS (Planned Value): CLIN due-date schedule if CLINs have plannedDueDate, else linear time elapsed
        BigDecimal bcws = BigDecimal.ZERO;
        List<ContractClin> clins = c.getClins();
        boolean hasDueDatedClins = !clins.isEmpty() && clins.stream().anyMatch(cl -> cl.getPlannedDueDate() != null);
        BigDecimal totalClinVal = clins.stream().map(ContractClin::getTotalValue).reduce(BigDecimal.ZERO, BigDecimal::add);

        if (hasDueDatedClins && totalClinVal.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal dueVal = clins.stream()
                    .filter(cl -> cl.getPlannedDueDate() != null && !cl.getPlannedDueDate().isAfter(today))
                    .map(ContractClin::getTotalValue)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            bcws = dueVal.divide(totalClinVal, 6, RoundingMode.HALF_UP).multiply(bac);
        } else if (!today.isBefore(c.getStartDate())) {
            long totalDays = Math.max(1, ChronoUnit.DAYS.between(c.getStartDate(), c.getEndDate()));
            long elapsed = Math.min(totalDays, Math.max(0, ChronoUnit.DAYS.between(c.getStartDate(), today)));
            BigDecimal fraction = BigDecimal.valueOf(elapsed).divide(BigDecimal.valueOf(totalDays), 6, RoundingMode.HALF_UP);
            bcws = bac.multiply(fraction);
        }

        // 2. BCWP (Earned Value): weighted CLIN completion % * BAC
        BigDecimal pctComplete = BigDecimal.ZERO;
        if (!clins.isEmpty()) {
            if (totalClinVal.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal earnedWeight = clins.stream()
                        .map(cl -> cl.getTotalValue().multiply(cl.getPercentComplete()))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                pctComplete = earnedWeight.divide(totalClinVal, 4, RoundingMode.HALF_UP);
            } else {
                BigDecimal sumPct = clins.stream().map(ContractClin::getPercentComplete).reduce(BigDecimal.ZERO, BigDecimal::add);
                pctComplete = sumPct.divide(BigDecimal.valueOf(clins.size()), 4, RoundingMode.HALF_UP);
            }
        }
        BigDecimal bcwp = bac.multiply(pctComplete).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);

        // 3. ACWP (Actual Cost): direct contract actual cost + linked Production Orders actual cost
        BigDecimal directAc = c.getActualCostIncurred() != null ? c.getActualCostIncurred() : BigDecimal.ZERO;
        BigDecimal prodAc = salesResourceClient.getContractProductionActualCost(c.getContractNumber());
        BigDecimal acwp = directAc.add(prodAc);

        BigDecimal cv = bcwp.subtract(acwp);
        BigDecimal sv = bcwp.subtract(bcws);

        BigDecimal cpi = acwp.compareTo(BigDecimal.ZERO) > 0
                ? bcwp.divide(acwp, 3, RoundingMode.HALF_UP)
                : BigDecimal.ONE;
        BigDecimal spi = bcws.compareTo(BigDecimal.ZERO) > 0
                ? bcwp.divide(bcws, 3, RoundingMode.HALF_UP)
                : BigDecimal.ONE;

        BigDecimal eac = (cpi.compareTo(BigDecimal.ZERO) > 0)
                ? bac.divide(cpi, 2, RoundingMode.HALF_UP)
                : bac;
        BigDecimal etc = eac.subtract(acwp).max(BigDecimal.ZERO);
        BigDecimal vac = bac.subtract(eac);

        BigDecimal billedAmount = c.getMilestones().stream()
                .filter(m -> "BILLED".equals(m.getStatus()) || "PAID".equals(m.getStatus()))
                .map(ContractMilestone::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remainingBacklog = (c.getTotalContractValue() != null ? c.getTotalContractValue() : bac)
                .subtract(billedAmount).max(BigDecimal.ZERO);

        return EvmMetrics.builder()
                .bac(bac.setScale(2, RoundingMode.HALF_UP))
                .bcws(bcws.setScale(2, RoundingMode.HALF_UP))
                .bcwp(bcwp.setScale(2, RoundingMode.HALF_UP))
                .acwp(acwp.setScale(2, RoundingMode.HALF_UP))
                .directActualCost(directAc.setScale(2, RoundingMode.HALF_UP))
                .productionActualCost(prodAc.setScale(2, RoundingMode.HALF_UP))
                .costVariance(cv.setScale(2, RoundingMode.HALF_UP))
                .scheduleVariance(sv.setScale(2, RoundingMode.HALF_UP))
                .cpi(cpi.setScale(2, RoundingMode.HALF_UP))
                .spi(spi.setScale(2, RoundingMode.HALF_UP))
                .eac(eac.setScale(2, RoundingMode.HALF_UP))
                .etc(etc.setScale(2, RoundingMode.HALF_UP))
                .vac(vac.setScale(2, RoundingMode.HALF_UP))
                .percentComplete(pctComplete.setScale(1, RoundingMode.HALF_UP))
                .billedAmount(billedAmount.setScale(2, RoundingMode.HALF_UP))
                .remainingBacklog(remainingBacklog.setScale(2, RoundingMode.HALF_UP))
                .build();
    }
}
