package com.aerospace.procurement_service.service;

import com.aerospace.procurement_service.dto.ExportLicenceRequest;
import com.aerospace.procurement_service.dto.ExportLicenceResponse;
import com.aerospace.procurement_service.entity.ExportLicence;

import java.math.BigDecimal;
import java.util.List;

public interface ExportLicenceService {
    List<ExportLicenceResponse> listAll();
    ExportLicenceResponse create(ExportLicenceRequest request);
    ExportLicenceResponse update(Long id, ExportLicenceRequest request);
    ExportLicenceResponse updateScreening(Long id, String screeningStatus, String screeningNotes);
    ExportLicence reserveQuotaForPo(Long licenceId, int qty, BigDecimal value, String destinationCountry);
    void releaseQuotaForPo(Long licenceId, int reservedQty, BigDecimal reservedValue);
    void assertValidForDispatch(Long licenceId);
}
