package com.aerospace.order_service.service;

import com.aerospace.order_service.dto.MroCommercialDTOs.*;

import java.util.List;

public interface MroCommercialService {

    // Task Card Labour Clock-In / Out
    List<LabourLogResponse> listLabourLogs(Long taskCardId);
    LabourLogResponse clockIn(Long taskCardId, ClockInRequest req, String username);
    LabourLogResponse clockOut(Long logId, ClockOutRequest req);

    // FAA 8130-3 / EASA Form 1 Release Certificates
    List<ReleaseCertResponse> listReleaseCertificates();
    ReleaseCertResponse issueReleaseCertificate(IssueReleaseCertRequest req, String username);
    ReleaseCertResponse revokeReleaseCertificate(Long id, String reason);

    // MRO Quotes (T&M, Flat Rate, NTE)
    List<QuoteResponse> listQuotes();
    QuoteResponse createQuote(CreateQuoteRequest req, String username);
    QuoteResponse updateQuoteStatus(Long quoteId, String status, String username);

    // Core Exchange, Repair-and-Return, Warranty Claims
    List<ServiceOrderResponse> listServiceOrders(String category);
    ServiceOrderResponse createServiceOrder(CreateServiceOrderRequest req, String username);
    ServiceOrderResponse updateServiceOrderStatus(Long id, UpdateServiceOrderStatusRequest req);
}
