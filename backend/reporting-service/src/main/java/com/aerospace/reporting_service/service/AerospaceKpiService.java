package com.aerospace.reporting_service.service;

import com.aerospace.reporting_service.dto.AerospaceKpiDTOs.AerospaceKpiDashboardDTO;

import java.time.LocalDate;

public interface AerospaceKpiService {

    AerospaceKpiDashboardDTO getDashboard(LocalDate fromDate, LocalDate toDate,
                                          String programCode, String plant);
}
