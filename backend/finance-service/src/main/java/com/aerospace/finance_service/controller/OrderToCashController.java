package com.aerospace.finance_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.finance_service.common.ApiResponse;
import com.aerospace.finance_service.dto.OrderToCashDTOs.*;
import com.aerospace.finance_service.service.OrderToCashService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/finance")
@RequiredArgsConstructor
public class OrderToCashController {

    private final OrderToCashService orderToCashService;

    // ── Cash Receipts (AR) ───────────────────────────────────────────────────

    @GetMapping("/ar/receipts")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','SALES_EXECUTIVE','SALES_MANAGER','MANAGER','ADMIN')")
    public ApiResponse<List<CashReceiptDTO>> listReceipts() {
        return new ApiResponse<>("Cash receipts fetched", orderToCashService.listCashReceipts());
    }

    @PostMapping("/ar/receipts")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @Audited(action = "CREATE", entityType = "CashReceipt")
    public ResponseEntity<ApiResponse<CashReceiptDTO>> createReceipt(
            @Valid @RequestBody CreateCashReceiptRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("Cash receipt recorded and posted",
                        orderToCashService.createCashReceipt(req, auth.getName())));
    }

    @PostMapping("/ar/receipts/{id}/cancel")
    @PreAuthorize("hasAnyRole('FINANCE_MANAGER','MANAGER','ADMIN')")
    @Audited(action = "CANCEL", entityType = "CashReceipt")
    public ApiResponse<CashReceiptDTO> cancelReceipt(@PathVariable Long id, Authentication auth) {
        return new ApiResponse<>("Cash receipt cancelled", orderToCashService.cancelCashReceipt(id, auth.getName()));
    }

    // ── Customer Credit Memos ────────────────────────────────────────────────

    @GetMapping("/ar/credit-memos")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','SALES_EXECUTIVE','SALES_MANAGER','MANAGER','ADMIN')")
    public ApiResponse<List<CustomerCreditMemoDTO>> listCreditMemos() {
        return new ApiResponse<>("Credit memos fetched", orderToCashService.listCreditMemos());
    }

    @PostMapping("/ar/credit-memos")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','SALES_MANAGER','MANAGER','ADMIN')")
    @Audited(action = "CREATE", entityType = "CustomerCreditMemo")
    public ResponseEntity<ApiResponse<CustomerCreditMemoDTO>> createCreditMemo(
            @Valid @RequestBody CreateCreditMemoRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("Credit memo issued and posted",
                        orderToCashService.createCreditMemo(req, auth.getName())));
    }

    @PostMapping("/ar/credit-memos/{id}/cancel")
    @PreAuthorize("hasAnyRole('FINANCE_MANAGER','MANAGER','ADMIN')")
    @Audited(action = "CANCEL", entityType = "CustomerCreditMemo")
    public ApiResponse<CustomerCreditMemoDTO> cancelCreditMemo(@PathVariable Long id, Authentication auth) {
        return new ApiResponse<>("Credit memo cancelled", orderToCashService.cancelCreditMemo(id, auth.getName()));
    }

    // ── Open-Item AR/AP Clearing Engine ──────────────────────────────────────

    @GetMapping("/clearing/summary")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    public ApiResponse<OpenItemClearingSummaryDTO> getClearingSummary() {
        return new ApiResponse<>("Open-item clearing summary fetched", orderToCashService.getClearingSummary());
    }

    @PostMapping("/clearing")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @Audited(action = "CLEAR_OPEN_ITEM", entityType = "OpenItemClearing")
    public ResponseEntity<ApiResponse<OpenClearingRecordDTO>> clearOpenItem(
            @Valid @RequestBody ClearOpenItemRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("Open item cleared successfully",
                        orderToCashService.clearOpenItem(req, auth.getName())));
    }

    /** Repairs journals of documents cancelled before cancellation withdrew/reversed them. Idempotent. */
    @PostMapping("/ar/maintenance/reconcile-cancelled-journals")
    @PreAuthorize("hasAnyRole('FINANCE_MANAGER','ADMIN')")
    public ApiResponse<java.util.Map<String, Object>> reconcileCancelledJournals(org.springframework.security.core.Authentication auth) {
        return new ApiResponse<>("RECONCILED", orderToCashService.reconcileCancelledDocumentJournals(auth.getName()));
    }
}
