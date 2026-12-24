package com.aerospace.finance_service.service;

import com.aerospace.finance_service.dto.OrderToCashDTOs.*;

import java.util.List;

public interface OrderToCashService {

    // Customer Invoices
    List<CustomerInvoiceDTO> listCustomerInvoices();
    CustomerInvoiceDTO getCustomerInvoice(Long id);
    CustomerInvoiceDTO createCustomerInvoice(CreateCustomerInvoiceRequest request, String username);
    CustomerInvoiceDTO cancelCustomerInvoice(Long id, String username);
    CustomerInvoiceDTO createInvoiceFromContractMilestone(String invoiceRef, String contractNumber, String milestoneCode,
                                                          String description, Long customerId, java.math.BigDecimal amount, String currency);

    java.util.Map<String, Object> reconcileCancelledDocumentJournals(String username);

    void createAutoInvoiceFromDispatch(String dispatchNumber, String orderNumber, Long customerId,
                                       java.math.BigDecimal amount, String currency);

    // Cash Receipts
    List<CashReceiptDTO> listCashReceipts();
    CashReceiptDTO createCashReceipt(CreateCashReceiptRequest request, String username);
    CashReceiptDTO cancelCashReceipt(Long id, String username);

    // Credit Memos
    List<CustomerCreditMemoDTO> listCreditMemos();
    CustomerCreditMemoDTO createCreditMemo(CreateCreditMemoRequest request, String username);
    CustomerCreditMemoDTO cancelCreditMemo(Long id, String username);
    void recordCreditMemoFromEvent(String creditMemoNumber, String rmaNumber, String orderNumber,
                                   Long customerId, java.math.BigDecimal amount, String currency);

    // Open-Item AR/AP Clearing Engine
    OpenItemClearingSummaryDTO getClearingSummary();
    OpenClearingRecordDTO clearOpenItem(ClearOpenItemRequest request, String username);
}
