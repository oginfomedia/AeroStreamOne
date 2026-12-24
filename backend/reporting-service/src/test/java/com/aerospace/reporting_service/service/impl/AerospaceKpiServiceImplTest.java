package com.aerospace.reporting_service.service.impl;

import com.aerospace.reporting_service.client.AerospaceKpiClient;
import com.aerospace.reporting_service.client.SalesResourceClient;
import com.aerospace.reporting_service.client.dto.SalesReportSummaryDTO;
import com.aerospace.reporting_service.dto.AerospaceKpiDTOs.AerospaceKpiDashboardDTO;
import com.aerospace.reporting_service.entity.WorkOrderFact;
import com.aerospace.reporting_service.repository.ProductionFactRepository;
import com.aerospace.reporting_service.repository.WorkOrderFactRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AerospaceKpiServiceImplTest {

    @Mock AerospaceKpiClient kpiClient;
    @Mock SalesResourceClient salesResourceClient;
    @Mock ProductionFactRepository productionFactRepository;
    @Mock WorkOrderFactRepository workOrderFactRepository;

    AerospaceKpiServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AerospaceKpiServiceImpl(kpiClient, salesResourceClient, productionFactRepository, workOrderFactRepository);
        when(kpiClient.getSalesOrders()).thenReturn(List.of());
        when(kpiClient.getCostingSummary()).thenReturn(Map.of());
        when(kpiClient.getGanttSchedule()).thenReturn(Map.of());
        when(kpiClient.getMachines()).thenReturn(List.of());
        when(kpiClient.getEmployees()).thenReturn(List.of());
        when(kpiClient.getSuppliers()).thenReturn(List.of());
        when(kpiClient.getNcrs()).thenReturn(List.of());
        when(kpiClient.getPlants()).thenReturn(List.of());
        when(productionFactRepository.findAll()).thenReturn(List.of());
        when(salesResourceClient.getSummary(90)).thenReturn(new SalesReportSummaryDTO());
    }

    @Test
    void getDashboard_filtersCustomerInvoicesByProgramAndWorkOrdersByDateAndPlant() {
        when(kpiClient.getProgramContracts()).thenReturn(List.of(
                Map.of("contractNumber", "CTR-A", "programCode", "FALCON", "totalContractValue", new BigDecimal("10000"),
                        "startDate", LocalDate.now().toString(),
                        "evm", Map.of("remainingBacklog", new BigDecimal("8000"), "billedAmount", new BigDecimal("2000"))),
                Map.of("contractNumber", "CTR-B", "programCode", "ORION", "totalContractValue", new BigDecimal("20000"),
                        "startDate", LocalDate.now().toString(),
                        "evm", Map.of("remainingBacklog", new BigDecimal("15000"), "billedAmount", new BigDecimal("5000")))
        ));
        when(kpiClient.getCustomerInvoices()).thenReturn(List.of(
                Map.of("invoiceNumber", "INV-1", "contractNumber", "CTR-A", "invoiceDate", LocalDate.now().toString(),
                        "totalAmount", new BigDecimal("1500"), "status", "POSTED"),
                Map.of("invoiceNumber", "INV-2", "contractNumber", "CTR-B", "invoiceDate", LocalDate.now().toString(),
                        "totalAmount", new BigDecimal("4000"), "status", "POSTED")
        ));
        when(kpiClient.getProductionOrders()).thenReturn(List.of(
                Map.of("id", 1L, "programCode", "FALCON", "productionLine", "Plant-1", "producedQuantity", 9, "rejectedQuantity", 1)
        ));

        WorkOrderFact inRange = new WorkOrderFact();
        inRange.setWorkOrderId(1L); inRange.setLocation("Plant-1"); inRange.setStatus("COMPLETED");
        inRange.setDaysToComplete(4); inRange.setCompletedAt(LocalDateTime.now());
        WorkOrderFact otherPlant = new WorkOrderFact();
        otherPlant.setWorkOrderId(2L); otherPlant.setLocation("Plant-2"); otherPlant.setStatus("COMPLETED");
        otherPlant.setDaysToComplete(20); otherPlant.setCompletedAt(LocalDateTime.now());
        WorkOrderFact oldOrder = new WorkOrderFact();
        oldOrder.setWorkOrderId(3L); oldOrder.setLocation("Plant-1"); oldOrder.setStatus("COMPLETED");
        oldOrder.setDaysToComplete(30); oldOrder.setCompletedAt(LocalDateTime.now().minusYears(1));
        when(workOrderFactRepository.findAll()).thenReturn(List.of(inRange, otherPlant, oldOrder));

        AerospaceKpiDashboardDTO dto = service.getDashboard(LocalDate.now().minusDays(30), LocalDate.now(), "FALCON", "Plant-1");

        // Program FALCON billings = CTR-A invoice (1500) + CTR-A milestone billed (2000) = 3500 (excludes CTR-B 4000)
        assertEquals(0, new BigDecimal("3500.00").compareTo(dto.getBillingsValue()));
        assertEquals(90.0, dto.getFirstPassYieldPercent());
        // MRO turnaround filtered to Plant-1 and last 30 days -> only WorkOrderFact #1 (4 days)
        assertEquals(4.0, dto.getMroTurnaroundDays());
        assertEquals(1L, dto.getCompletedWorkOrdersCount());
    }

    /** Regression E2E K-04: two contracts on one program must both be reflected in the breakdown. */
    @Test
    void programBreakdown_aggregatesAllContractsOfAProgram() {
        when(kpiClient.getProgramContracts()).thenReturn(List.of(
                Map.of("contractNumber", "CTR-1", "programCode", "RAPTOR", "totalContractValue", new BigDecimal("10000"),
                        "startDate", LocalDate.now().toString(),
                        "evm", Map.of("remainingBacklog", new BigDecimal("7000"), "billedAmount", new BigDecimal("3000"),
                                "bcwp", new BigDecimal("5000"), "bcws", new BigDecimal("10000"), "acwp", new BigDecimal("1000"))),
                Map.of("contractNumber", "CTR-2", "programCode", "RAPTOR", "totalContractValue", new BigDecimal("10000"),
                        "startDate", LocalDate.now().toString(),
                        "evm", Map.of("remainingBacklog", new BigDecimal("6800"), "billedAmount", new BigDecimal("3200"),
                                "bcwp", new BigDecimal("1000"), "bcws", new BigDecimal("2000"), "acwp", new BigDecimal("1000")))));
        when(kpiClient.getCustomerInvoices()).thenReturn(List.of(
                Map.of("invoiceNumber", "CINV-1", "contractNumber", "CTR-1", "invoiceDate", LocalDate.now().toString(),
                        "totalAmount", new BigDecimal("3000"), "status", "POSTED")));
        when(kpiClient.getProductionOrders()).thenReturn(List.of());
        when(workOrderFactRepository.findAll()).thenReturn(List.of());

        AerospaceKpiDashboardDTO dto = service.getDashboard(LocalDate.now().minusDays(30), LocalDate.now(), null, null);

        // billings = billed milestones (3000 + 3200); the CINV-1 AR invoice is the same money, not added again
        assertEquals(0, new BigDecimal("6200.00").compareTo(dto.getBillingsValue()));

        assertEquals(1, dto.getProgramBreakdown().size());
        var row = dto.getProgramBreakdown().get(0);
        assertEquals("CTR-1, CTR-2", row.getContractNumber());
        assertEquals(0, new BigDecimal("20000.00").compareTo(row.getContractValue()));
        assertEquals(0, new BigDecimal("13800.00").compareTo(row.getBacklogValue()));
        assertEquals(0, new BigDecimal("3.000").compareTo(row.getCpi()));   // 6000 / 2000
        assertEquals(0, new BigDecimal("0.500").compareTo(row.getSpi()));   // 6000 / 12000
    }

    /** Regression E2E K-03c: money KPIs are converted to the organisation base currency, never summed across currencies. */
    @Test
    void billingsAndBookings_convertedToBaseCurrency_missingRateExcludedWithWarning() {
        when(kpiClient.getOrganizations()).thenReturn(List.of(Map.of("baseCurrency", "INR", "activeStatus", true)));
        when(kpiClient.getExchangeRates()).thenReturn(List.of(
                Map.of("fromCurrency", "USD", "toCurrency", "INR", "rate", new BigDecimal("80"), "effectiveDate", LocalDate.now().minusDays(60).toString()),
                Map.of("fromCurrency", "USD", "toCurrency", "INR", "rate", new BigDecimal("83"), "effectiveDate", LocalDate.now().minusDays(5).toString())));
        when(kpiClient.getProgramContracts()).thenReturn(List.of(
                Map.of("contractNumber", "CTR-U", "programCode", "EAGLE", "currency", "USD", "totalContractValue", new BigDecimal("100"),
                        "startDate", LocalDate.now().toString(),
                        "evm", Map.of("remainingBacklog", new BigDecimal("100"), "billedAmount", BigDecimal.ZERO))));
        when(kpiClient.getCustomerInvoices()).thenReturn(List.of(
                Map.of("invoiceNumber", "INV-1", "currency", "INR", "invoiceDate", LocalDate.now().toString(),
                        "totalAmount", new BigDecimal("1000"), "status", "POSTED"),
                Map.of("invoiceNumber", "INV-2", "currency", "USD", "invoiceDate", LocalDate.now().minusDays(30).toString(),
                        "totalAmount", new BigDecimal("10"), "status", "POSTED"),
                Map.of("invoiceNumber", "INV-3", "currency", "EUR", "invoiceDate", LocalDate.now().toString(),
                        "totalAmount", new BigDecimal("999"), "status", "POSTED")));
        when(kpiClient.getProductionOrders()).thenReturn(List.of());
        when(workOrderFactRepository.findAll()).thenReturn(List.of());

        AerospaceKpiDashboardDTO dto = service.getDashboard(LocalDate.now().minusDays(45), LocalDate.now(), null, null);

        assertEquals("INR", dto.getReportingCurrency());
        // 1000 INR + 10 USD at the rate effective 30 days ago (80) = 1800; EUR has no rate -> excluded
        assertEquals(0, new BigDecimal("1800.00").compareTo(dto.getBillingsValue()));
        // contract 100 USD booked today at the latest rate 83
        assertEquals(0, new BigDecimal("8300.00").compareTo(dto.getBookingsValue()));
        assertEquals(1, dto.getCurrencyWarnings().size());
        org.junit.jupiter.api.Assertions.assertTrue(dto.getCurrencyWarnings().get(0).contains("EUR->INR"));
    }
}
