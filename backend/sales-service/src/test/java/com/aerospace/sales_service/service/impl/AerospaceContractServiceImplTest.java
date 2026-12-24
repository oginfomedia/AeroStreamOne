package com.aerospace.sales_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.sales_service.client.SalesResourceClient;
import com.aerospace.sales_service.dto.ContractDTOs.*;
import com.aerospace.sales_service.entity.ContractClin;
import com.aerospace.sales_service.entity.ContractMilestone;
import com.aerospace.sales_service.entity.Customer;
import com.aerospace.sales_service.entity.ProgramContract;
import com.aerospace.sales_service.repository.ContractClinRepository;
import com.aerospace.sales_service.repository.ContractMilestoneRepository;
import com.aerospace.sales_service.repository.CustomerRepository;
import com.aerospace.sales_service.repository.ProgramContractRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AerospaceContractServiceImplTest {

    @Mock ProgramContractRepository contractRepository;
    @Mock ContractClinRepository clinRepository;
    @Mock ContractMilestoneRepository milestoneRepository;
    @Mock CustomerRepository customerRepository;
    @Mock DocumentSequenceService sequenceService;
    @Mock SalesResourceClient salesResourceClient;
    @Mock com.aerospace.sales_service.event.producer.SalesProducer salesProducer;

    AerospaceContractServiceImpl service;
    Customer customer;

    @BeforeEach
    void setUp() {
        service = new AerospaceContractServiceImpl(
                contractRepository, clinRepository, milestoneRepository,
                customerRepository, sequenceService, salesResourceClient, salesProducer);
        customer = Customer.builder().id(1L).name("HAL Defense").build();
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(sequenceService.generate(anyString())).thenAnswer(i -> i.getArgument(0) + "-0001");
        when(contractRepository.save(any())).thenAnswer(i -> {
            ProgramContract c = i.getArgument(0);
            if (c.getId() == null) c.setId(10L);
            return c;
        });
        when(salesResourceClient.getContractProductionActualCost(anyString())).thenReturn(new BigDecimal("1000.00"));
    }

    @Test
    void createContract_validatesDatesContractTypeStatusAndNegativeValues() {
        var req = new CreateContractRequest();
        req.setProgramCode("TEJAS"); req.setTitle("Actuator Lot"); req.setCustomerId(1L);
        req.setContractType("BOGUS"); req.setStartDate(LocalDate.now()); req.setEndDate(LocalDate.now().plusMonths(6));
        assertThrows(IllegalArgumentException.class, () -> service.createContract(req, "mgr"));

        req.setContractType("FIXED_PRICE");
        req.setEndDate(LocalDate.now().minusDays(1));
        assertThrows(IllegalArgumentException.class, () -> service.createContract(req, "mgr"));

        req.setEndDate(LocalDate.now().plusMonths(6));
        req.setTotalContractValue(new BigDecimal("-100"));
        assertThrows(IllegalArgumentException.class, () -> service.createContract(req, "mgr"));
    }

    @Test
    void addClin_duplicateClinNumber_andCancelledContractMilestoneBilling_rejected() {
        ProgramContract contract = ProgramContract.builder()
                .id(10L).contractNumber("CTR-10").programCode("FALCON").title("Wing Box")
                .customerId(1L).customerName("HAL Defense").contractType("FIXED_PRICE")
                .currency("USD").totalContractValue(new BigDecimal("10000.00")).budgetAtCompletion(new BigDecimal("10000.00"))
                .actualCostIncurred(BigDecimal.ZERO)
                .startDate(LocalDate.now().minusDays(10)).endDate(LocalDate.now().plusDays(20))
                .status("ACTIVE").clins(new ArrayList<>()).milestones(new ArrayList<>()).build();
        contract.getClins().add(ContractClin.builder().id(1L).contract(contract).clinNumber("0001")
                .description("First").totalValue(new BigDecimal("10000.00")).percentComplete(new BigDecimal("50")).build());
        when(contractRepository.findById(10L)).thenReturn(Optional.of(contract));
        when(contractRepository.lockById(10L)).thenReturn(Optional.of(contract));

        var dupClin = new AddClinRequest("0001", "Dup", null, "FFP", 1, new BigDecimal("100"), null, BigDecimal.ZERO);
        assertThrows(IllegalStateException.class, () -> service.addClin(10L, dupClin));

        var badMs = new AddMilestoneRequest("MS-1", "Bad %", new BigDecimal("120"), null, null);
        assertThrows(IllegalArgumentException.class, () -> service.addMilestone(10L, badMs));

        ContractMilestone ms = ContractMilestone.builder().id(20L).contract(contract).milestoneCode("MS-1").status("PENDING").build();
        when(milestoneRepository.findById(20L)).thenReturn(Optional.of(ms));
        when(milestoneRepository.lockById(20L)).thenReturn(Optional.of(ms));
        contract.setStatus("CANCELLED");
        assertThrows(IllegalStateException.class, () -> service.billMilestone(10L, 20L, null, "mgr"));

        contract.setStatus("ACTIVE");
        ContractResponse res = service.getContract(10L);
        assertEquals(0, new BigDecimal("5000.00").compareTo(res.getEvm().getBcwp()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(res.getEvm().getAcwp()));
    }

    /** Regression E2E C-07 / C-03d: billing and CLIN numbering must read their rows under a write lock. */
    @Test
    void billMilestone_andAddClin_useRowLocks_andSecondBillIsRejected() {
        ProgramContract contract = ProgramContract.builder()
                .id(11L).contractNumber("CTR-11").programCode("RAPTOR").title("Spar")
                .customerId(1L).customerName("HAL Defense").contractType("FIXED_PRICE")
                .currency("USD").totalContractValue(new BigDecimal("1000.00")).budgetAtCompletion(new BigDecimal("1000.00"))
                .actualCostIncurred(BigDecimal.ZERO)
                .startDate(LocalDate.now().minusDays(1)).endDate(LocalDate.now().plusDays(10))
                .status("ACTIVE").clins(new ArrayList<>()).milestones(new ArrayList<>()).build();
        ContractMilestone ms = ContractMilestone.builder().id(30L).contract(contract).milestoneCode("MS-9")
                .amount(new BigDecimal("100.00")).status("PENDING").build();
        contract.getMilestones().add(ms);
        when(contractRepository.findById(11L)).thenReturn(Optional.of(contract));
        when(contractRepository.lockById(11L)).thenReturn(Optional.of(contract));
        when(milestoneRepository.lockById(30L)).thenReturn(Optional.of(ms));

        service.billMilestone(11L, 30L, null, "fm");
        assertEquals("BILLED", ms.getStatus());
        verify(milestoneRepository).lockById(30L);
        verify(milestoneRepository, never()).findById(30L);
        // A request that was waiting on the lock now sees BILLED and must be refused.
        assertThrows(IllegalStateException.class, () -> service.billMilestone(11L, 30L, null, "fm"));
        // Milestone belonging to another contract is refused.
        assertThrows(IllegalArgumentException.class, () -> service.billMilestone(99L, 30L, null, "fm"));

        service.addClin(11L, new AddClinRequest("0001", "Spar", null, "FFP", 1, new BigDecimal("1000"), null, BigDecimal.ZERO));
        verify(contractRepository).lockById(11L);
    }

    /** Regression E2E C-04b/c, C-05b, C-06c. */
    @Test
    void progressAndStatusValidated_milestonesCappedAtContractValue_billingPublishesFinanceEvent() {
        ProgramContract contract = ProgramContract.builder()
                .id(12L).contractNumber("CTR-12").programCode("HAWK").title("Rib")
                .customerId(1L).customerName("HAL Defense").contractType("FIXED_PRICE")
                .currency("USD").totalContractValue(new BigDecimal("10000.00")).budgetAtCompletion(new BigDecimal("10000.00"))
                .actualCostIncurred(BigDecimal.ZERO)
                .startDate(LocalDate.now().minusDays(1)).endDate(LocalDate.now().plusDays(10))
                .status("ACTIVE").clins(new ArrayList<>()).milestones(new ArrayList<>()).build();
        ContractClin clin = ContractClin.builder().id(5L).contract(contract).clinNumber("0001")
                .description("Rib").totalValue(new BigDecimal("10000.00")).percentComplete(BigDecimal.ZERO).build();
        contract.getClins().add(clin);
        when(contractRepository.findById(12L)).thenReturn(Optional.of(contract));
        when(contractRepository.lockById(12L)).thenReturn(Optional.of(contract));
        when(clinRepository.findById(5L)).thenReturn(Optional.of(clin));
        when(milestoneRepository.save(any())).thenAnswer(i -> { ContractMilestone m = i.getArgument(0); contract.getMilestones().add(m); return m; });

        assertThrows(IllegalArgumentException.class, () -> service.updateClinProgress(12L, 5L, new UpdateClinProgressRequest(new BigDecimal("150"), null)));
        assertThrows(IllegalArgumentException.class, () -> service.updateClinProgress(12L, 5L, new UpdateClinProgressRequest(new BigDecimal("50"), "BANANA")));
        service.updateClinProgress(12L, 5L, new UpdateClinProgressRequest(new BigDecimal("50"), "in_progress"));
        assertEquals("IN_PROGRESS", clin.getStatus());

        service.addMilestone(12L, new AddMilestoneRequest("MS-1", "CDR", new BigDecimal("30"), null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.addMilestone(12L, new AddMilestoneRequest("MS-2", "Too much", new BigDecimal("80"), null, null)));

        ContractMilestone ms = contract.getMilestones().get(0);
        ms.setId(40L);
        when(milestoneRepository.lockById(40L)).thenReturn(Optional.of(ms));
        service.billMilestone(12L, 40L, null, "fm");
        var captor = org.mockito.ArgumentCaptor.forClass(com.aerospace.sales_service.event.ContractMilestoneBilledEvent.class);
        verify(salesProducer).sendContractMilestoneBilled(captor.capture());
        assertEquals("CTR-12", captor.getValue().getContractNumber());
        assertEquals(0, new BigDecimal("3000.00").compareTo(captor.getValue().getAmount()));
        assertEquals(ms.getInvoiceRef(), captor.getValue().getInvoiceRef());
    }
}
