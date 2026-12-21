package com.aerospace.procurement_service.service;

import com.aerospace.procurement_service.dto.PurchaseOrderResponse;
import com.aerospace.procurement_service.dto.SupplierPortalDTOs.*;
import com.aerospace.procurement_service.entity.SupplierPoDocument;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface SupplierPortalService {
    PurchaseOrderResponse acknowledgePo(Long poId, Long supplierId, AcknowledgePoRequest request, String actor);
    AsnResponse submitAsn(Long poId, Long supplierId, CreateAsnRequest request, String actor);
    List<AsnResponse> getAsnsForSupplier(Long supplierId);
    List<AsnResponse> getAsnsForPo(Long poId);
    AsnResponse updateAsnStatus(Long asnId, String status);

    PoDocumentResponse uploadPoDocument(Long poId, Long supplierId, Long asnId, String docType,
                                        String title, MultipartFile file, String actor);
    List<PoDocumentResponse> getDocumentsForPo(Long poId, Long supplierIdOrNull);
    List<PoDocumentResponse> getDocumentsForSupplier(Long supplierId);
    SupplierPoDocument getDocumentForDownload(Long docId, Long supplierIdOrNull);
}
