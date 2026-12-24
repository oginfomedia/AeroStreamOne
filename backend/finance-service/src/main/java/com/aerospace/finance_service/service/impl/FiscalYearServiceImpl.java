package com.aerospace.finance_service.service.impl;

import com.aerospace.finance_service.dto.FiscalYearDTO;
import com.aerospace.finance_service.entity.FiscalYear;
import com.aerospace.finance_service.repository.FiscalYearRepository;
import com.aerospace.finance_service.service.FiscalYearService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FiscalYearServiceImpl implements FiscalYearService {

    private final FiscalYearRepository fiscalYearRepository;

    @Override
    @Transactional
    public FiscalYearDTO create(FiscalYearDTO dto) {
        if (fiscalYearRepository.existsByFiscalYearCode(dto.getFiscalYearCode())) {
            throw new IllegalArgumentException("Fiscal year code already exists: " + dto.getFiscalYearCode());
        }
        if (dto.getStartDate() == null || dto.getEndDate() == null || !dto.getEndDate().isAfter(dto.getStartDate())) {
            throw new IllegalArgumentException("Fiscal year end date must be after its start date.");
        }
        // Posting finds "the period containing the date": two fiscal years covering the same day make
        // that ambiguous and every journal on that day fails. A year is at most 12 months.
        if (dto.getEndDate().isAfter(dto.getStartDate().plusYears(1).minusDays(1))) {
            throw new IllegalArgumentException("A fiscal year can span at most 12 months ("
                    + dto.getStartDate() + " → " + dto.getStartDate().plusYears(1).minusDays(1) + ").");
        }
        if (fiscalYearRepository.existsByStartDateLessThanEqualAndEndDateGreaterThanEqual(dto.getEndDate(), dto.getStartDate())) {
            throw new IllegalArgumentException("Fiscal year " + dto.getFiscalYearCode() + " (" + dto.getStartDate()
                    + " → " + dto.getEndDate() + ") overlaps an existing fiscal year.");
        }
        FiscalYear entity = FiscalYear.builder()
                .fiscalYearCode(dto.getFiscalYearCode())
                .startDate(dto.getStartDate())
                .endDate(dto.getEndDate())
                .build();
        return toDTO(fiscalYearRepository.save(entity));
    }

    @Override
    public List<FiscalYearDTO> getAll() {
        return fiscalYearRepository.findAll().stream().map(this::toDTO).toList();
    }

    private FiscalYearDTO toDTO(FiscalYear e) {
        return FiscalYearDTO.builder()
                .id(e.getId()).fiscalYearCode(e.getFiscalYearCode())
                .startDate(e.getStartDate()).endDate(e.getEndDate()).status(e.getStatus())
                .build();
    }
}
