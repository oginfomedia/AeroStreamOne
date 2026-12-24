package com.aerospace.finance_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.finance_service.dto.JournalEntryCreateDTO;
import com.aerospace.finance_service.dto.JournalEntryDTO;
import com.aerospace.finance_service.dto.JournalLineCreateDTO;
import com.aerospace.finance_service.dto.OrderToCashDTOs.*;
import com.aerospace.finance_service.entity.*;
import com.aerospace.finance_service.entity.SupplierPayment.PaymentStatus;
import com.aerospace.finance_service.exception.ResourceNotFoundException;
import com.aerospace.finance_service.repository.*;
import com.aerospace.finance_service.security.TenantContext;
import com.aerospace.finance_service.service.JournalEntryService;
import com.aerospace.finance_service.service.OrderToCashService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderToCashServiceImpl implements OrderToCashService {

    private static final String AR_CONTROL = "1200";
    private static final String AP_CONTROL = "2000";
    private static final String BANK_ACCOUNT = "1100";
    private static final String REVENUE_ACCOUNT = "4000";

    private final CustomerInvoiceRepository invoiceRepository;
    private final CashReceiptRepository receiptRepository;
    private final CustomerCreditMemoRepository creditMemoRepository;
    private final OpenItemClearingRepository clearingRepository;
    private final CustomerReferenceRepository customerReferenceRepository;
    private final SupplierReferenceRepository supplierReferenceRepository;
    private final SupplierPaymentRepository supplierPaymentRepository;
    private final JournalLineRepository journalLineRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final AccountRepository accountRepository;
    private final JournalEntryService journalEntryService;
    private final DocumentSequenceService documentSequenceService;

    // ── CUSTOMER INVOICES ────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<CustomerInvoiceDTO> listCustomerInvoices() {
        return invoiceRepository.findAllByOrderByIdDesc().stream().map(this::toInvoiceDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerInvoiceDTO getCustomerInvoice(Long id) {
        return toInvoiceDTO(invoiceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer invoice not found: " + id)));
    }

    @Override
    @Transactional
    public CustomerInvoiceDTO createCustomerInvoice(CreateCustomerInvoiceRequest request, String username) {
        return createInvoiceInternal(request, username, null);
    }

    /**
     * AR invoice for a billed sales contract milestone. The invoice number is the milestone's
     * CINV reference, which makes Kafka redelivery idempotent and keeps sales and finance traceable.
     */
    @Override
    @Transactional
    public CustomerInvoiceDTO createInvoiceFromContractMilestone(String invoiceRef, String contractNumber, String milestoneCode,
                                                                 String description, Long customerId, BigDecimal amount, String currency) {
        if (invoiceRef == null || invoiceRef.isBlank() || customerId == null || amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Milestone invoice event is missing invoiceRef, customer or a positive amount.");
        }
        Optional<CustomerInvoice> existing = invoiceRepository.findByInvoiceNumber(invoiceRef.trim());
        if (existing.isPresent()) {
            return toInvoiceDTO(existing.get());
        }
        CreateCustomerInvoiceRequest req = new CreateCustomerInvoiceRequest();
        req.setCustomerId(customerId);
        req.setContractNumber(contractNumber);
        req.setCurrency(currency);
        req.setRemarks("Contract " + contractNumber + " milestone " + milestoneCode + " billed (" + invoiceRef + ")");
        req.setLines(List.of(new CustomerInvoiceLineRequest(
                "Milestone " + milestoneCode + (description != null && !description.isBlank() ? " - " + description : ""),
                null, 1, amount, BigDecimal.ZERO)));
        return createInvoiceInternal(req, "system", invoiceRef.trim());
    }

    private CustomerInvoiceDTO createInvoiceInternal(CreateCustomerInvoiceRequest request, String username, String presetInvoiceNumber) {
        CustomerReference customer = findCustomerOrThrow(request.getCustomerId());
        if (request.getLines() == null || request.getLines().isEmpty()) {
            throw new IllegalArgumentException("At least one invoice line is required.");
        }

        LocalDate invDate = request.getInvoiceDate() != null ? request.getInvoiceDate() : LocalDate.now();
        LocalDate dueDate = request.getDueDate() != null ? request.getDueDate() : invDate.plusDays(30);
        if (dueDate.isBefore(invDate)) {
            throw new IllegalArgumentException("Invoice dueDate cannot be before invoiceDate.");
        }
        String currency = normalizeCurrency(request.getCurrency());
        String invoiceNo = presetInvoiceNumber != null ? presetInvoiceNumber : documentSequenceService.generate("INV");

        CustomerInvoice invoice = CustomerInvoice.builder()
                .tenantId(TenantContext.getTenantId())
                .invoiceNumber(invoiceNo)
                .customer(customer)
                .customerName(customer.getCustomerName())
                .salesOrderNumber(trimOrNull(request.getSalesOrderNumber()))
                .dispatchNumber(trimOrNull(request.getDispatchNumber()))
                .contractNumber(trimOrNull(request.getContractNumber()))
                .invoiceDate(invDate)
                .dueDate(dueDate)
                .currency(currency)
                .status("POSTED")
                .remarks(request.getRemarks())
                .createdBy(username)
                .build();

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;

        for (CustomerInvoiceLineRequest lr : request.getLines()) {
            int qty = lr.getQuantity() != null ? lr.getQuantity() : 1;
            if (qty < 1) {
                throw new IllegalArgumentException("Invoice line quantity must be at least 1.");
            }
            BigDecimal price = lr.getUnitPrice() != null ? lr.getUnitPrice() : BigDecimal.ZERO;
            BigDecimal taxPct = lr.getTaxPercent() != null ? lr.getTaxPercent() : BigDecimal.ZERO;
            if (price.signum() < 0 || taxPct.signum() < 0) {
                throw new IllegalArgumentException("Invoice unitPrice and taxPercent cannot be negative.");
            }
            BigDecimal base = price.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal taxAmt = base.multiply(taxPct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = base.add(taxAmt);

            subtotal = subtotal.add(base);
            totalTax = totalTax.add(taxAmt);

            invoice.getLines().add(CustomerInvoiceLine.builder()
                    .invoice(invoice)
                    .description(lr.getDescription().trim())
                    .partNumber(trimOrNull(lr.getPartNumber()))
                    .quantity(qty)
                    .unitPrice(price)
                    .taxPercent(taxPct)
                    .lineTotal(lineTotal)
                    .build());
        }

        BigDecimal grandTotal = subtotal.add(totalTax).setScale(2, RoundingMode.HALF_UP);
        if (grandTotal.signum() <= 0) {
            throw new IllegalArgumentException("Invoice total amount must be greater than zero.");
        }

        invoice.setSubtotalAmount(subtotal.setScale(2, RoundingMode.HALF_UP));
        invoice.setTaxAmount(totalTax.setScale(2, RoundingMode.HALF_UP));
        invoice.setTotalAmount(grandTotal);
        invoice.setPaidAmount(BigDecimal.ZERO);
        invoice.setOpenBalance(grandTotal);

        // Post balanced AR Journal: Dr AR (1200, customer-tagged) / Cr Revenue (4000)
        String arAcc = resolveAccountCode(AR_CONTROL, Account.AccountType.ASSET);
        String revAcc = resolveAccountCode(REVENUE_ACCOUNT, Account.AccountType.REVENUE);

        JournalEntryDTO je = postJournal(
                invDate,
                "Customer Invoice " + invoiceNo + " to " + customer.getCustomerName(),
                "CUSTOMER_INVOICE",
                invoiceNo,
                request.getCostCenterId(),
                request.getProfitCenterId(),
                List.of(
                        JournalLineCreateDTO.builder()
                                .accountCode(arAcc)
                                .debitAmount(grandTotal).creditAmount(BigDecimal.ZERO)
                                .currency(currency).customerId(customer.getId())
                                .counterpartyRef("CUSTOMER:" + customer.getId())
                                .description("AR Receivable: " + invoiceNo).build(),
                        JournalLineCreateDTO.builder()
                                .accountCode(revAcc)
                                .debitAmount(BigDecimal.ZERO).creditAmount(grandTotal)
                                .currency(currency)
                                .description("Sales Revenue: " + invoiceNo).build()
                ),
                username
        );

        invoice.setJournalEntryRef(je.getJournalNumber());
        CustomerInvoice saved = invoiceRepository.save(invoice);
        log.info("[O2C] Customer invoice {} created for customer {} amount={} {}", invoiceNo, customer.getCustomerName(), grandTotal, currency);
        return toInvoiceDTO(saved);
    }

    @Override
    @Transactional
    public CustomerInvoiceDTO cancelCustomerInvoice(Long id, String username) {
        CustomerInvoice inv = invoiceRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer invoice not found: " + id));
        if ("CANCELLED".equals(inv.getStatus())) {
            throw new IllegalStateException("Invoice is already cancelled.");
        }
        if (inv.getPaidAmount().signum() > 0) {
            throw new IllegalStateException("Cannot cancel an invoice that already has cash receipts or credit memos applied.");
        }
        reverseJournalIfPosted(inv.getJournalEntryRef(), username, "Invoice " + inv.getInvoiceNumber() + " cancelled");
        inv.setStatus("CANCELLED");
        inv.setOpenBalance(BigDecimal.ZERO);
        return toInvoiceDTO(invoiceRepository.save(inv));
    }

    @Override
    @Transactional
    public void createAutoInvoiceFromDispatch(String dispatchNumber, String orderNumber, Long customerId,
                                              BigDecimal amount, String currency) {
        if (dispatchNumber == null || customerId == null || amount == null || amount.signum() <= 0) return;
        if (invoiceRepository.findByDispatchNumber(dispatchNumber).isPresent()) return;

        CustomerReference customer = customerReferenceRepository.findById(customerId).orElse(null);
        if (customer == null) {
            log.warn("[O2C] No AR invoice for dispatch {}: customer id {} is not in finance's customer list "
                    + "(customer-registered event never reached finance). Edit & save the customer in Sales to resync.",
                    dispatchNumber, customerId);
            return;
        }

        String cur = normalizeCurrency(currency);
        String invoiceNo = documentSequenceService.generate("INV");
        LocalDate today = LocalDate.now();
        String jeRef = journalEntryRepository.findBySourceDocTypeAndSourceDocRef("SALES_DISPATCH", dispatchNumber)
                .map(JournalEntry::getJournalNumber).orElse(null);

        CustomerInvoice inv = CustomerInvoice.builder()
                .tenantId(TenantContext.getTenantId())
                .invoiceNumber(invoiceNo)
                .customer(customer)
                .customerName(customer.getCustomerName())
                .salesOrderNumber(orderNumber)
                .dispatchNumber(dispatchNumber)
                .invoiceDate(today)
                .dueDate(today.plusDays(30))
                .currency(cur)
                .subtotalAmount(amount)
                .taxAmount(BigDecimal.ZERO)
                .totalAmount(amount)
                .paidAmount(BigDecimal.ZERO)
                .openBalance(amount)
                .status("POSTED")
                .journalEntryRef(jeRef)
                .remarks("Auto-generated from dispatch " + dispatchNumber)
                .createdBy("system")
                .build();
        inv.getLines().add(CustomerInvoiceLine.builder()
                .invoice(inv)
                .description("Sales Order " + (orderNumber != null ? orderNumber : "") + " / Dispatch " + dispatchNumber)
                .quantity(1)
                .unitPrice(amount)
                .taxPercent(BigDecimal.ZERO)
                .lineTotal(amount)
                .build());
        invoiceRepository.save(inv);
        log.info("[O2C] Auto-created Customer Invoice {} from dispatch {}", invoiceNo, dispatchNumber);
    }

    // ── CASH RECEIPTS ────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<CashReceiptDTO> listCashReceipts() {
        return receiptRepository.findAllByOrderByIdDesc().stream().map(this::toReceiptDTO).toList();
    }

    @Override
    @Transactional
    public CashReceiptDTO createCashReceipt(CreateCashReceiptRequest request, String username) {
        CustomerReference customer = findCustomerOrThrow(request.getCustomerId());
        LocalDate rcptDate = request.getReceiptDate() != null ? request.getReceiptDate() : LocalDate.now();
        String currency = normalizeCurrency(request.getCurrency());
        String rcptNo = documentSequenceService.generate("RCPT");
        BigDecimal amount = request.getAmount().setScale(2, RoundingMode.HALF_UP);

        String bankAcc = resolveAccountCode(BANK_ACCOUNT, Account.AccountType.ASSET);
        String arAcc = resolveAccountCode(AR_CONTROL, Account.AccountType.ASSET);

        JournalEntryDTO je = postJournal(
                rcptDate,
                "Cash receipt " + rcptNo + " from " + customer.getCustomerName()
                        + (request.getInvoiceNumber() != null && !request.getInvoiceNumber().isBlank()
                        ? " for " + request.getInvoiceNumber() : ""),
                "CASH_RECEIPT",
                rcptNo,
                request.getCostCenterId(),
                null,
                List.of(
                        JournalLineCreateDTO.builder()
                                .accountCode(bankAcc)
                                .debitAmount(amount).creditAmount(BigDecimal.ZERO)
                                .currency(currency)
                                .description("Bank inflow (" + request.getPaymentMethod() + "): " + rcptNo).build(),
                        JournalLineCreateDTO.builder()
                                .accountCode(arAcc)
                                .debitAmount(BigDecimal.ZERO).creditAmount(amount)
                                .currency(currency).customerId(customer.getId())
                                .counterpartyRef("CUSTOMER:" + customer.getId())
                                .description("AR settlement: " + rcptNo).build()
                ),
                username
        );

        CashReceipt receipt = receiptRepository.save(CashReceipt.builder()
                .tenantId(TenantContext.getTenantId())
                .receiptNumber(rcptNo)
                .customer(customer)
                .customerName(customer.getCustomerName())
                .invoiceNumber(trimOrNull(request.getInvoiceNumber()))
                .receiptDate(rcptDate)
                .amount(amount)
                .unallocatedAmount(amount)
                .currency(currency)
                .paymentMethod(request.getPaymentMethod())
                .referenceNo(trimOrNull(request.getReferenceNo()))
                .status("POSTED")
                .journalEntryRef(je.getJournalNumber())
                .remarks(request.getRemarks())
                .createdBy(username)
                .build());

        // Auto-clear against target Customer Invoice if specified and open
        if (receipt.getInvoiceNumber() != null) {
            invoiceRepository.lockByInvoiceNumber(receipt.getInvoiceNumber()).ifPresent(inv -> {
                assertAutoClearCurrency(inv, currency, "cash receipt");
                if (!"CANCELLED".equals(inv.getStatus())
                        && inv.getCustomer().getId().equals(customer.getId()) && inv.getOpenBalance().signum() > 0) {
                    BigDecimal toApply = amount.min(inv.getOpenBalance());
                    applyArClearing(inv, receipt.getReceiptNumber(), "CASH_RECEIPT", toApply,
                            "Auto-cleared on cash receipt " + rcptNo, username);
                    receipt.setUnallocatedAmount(receipt.getUnallocatedAmount().subtract(toApply));
                    receiptRepository.save(receipt);
                }
            });
        }

        return toReceiptDTO(receiptRepository.findById(receipt.getId()).orElse(receipt));
    }

    @Override
    @Transactional
    public CashReceiptDTO cancelCashReceipt(Long id, String username) {
        CashReceipt r = receiptRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cash receipt not found: " + id));
        if ("CANCELLED".equals(r.getStatus())) {
            throw new IllegalStateException("Cash receipt is already cancelled.");
        }
        if (r.getUnallocatedAmount().compareTo(r.getAmount()) < 0) {
            throw new IllegalStateException("Cannot cancel a cash receipt that has already been cleared against invoices.");
        }
        reverseJournalIfPosted(r.getJournalEntryRef(), username, "Cash receipt " + r.getReceiptNumber() + " cancelled");
        r.setStatus("CANCELLED");
        r.setUnallocatedAmount(BigDecimal.ZERO);
        return toReceiptDTO(receiptRepository.save(r));
    }

    // ── CUSTOMER CREDIT MEMOS ────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<CustomerCreditMemoDTO> listCreditMemos() {
        return creditMemoRepository.findAllByOrderByIdDesc().stream().map(this::toCreditMemoDTO).toList();
    }

    @Override
    @Transactional
    public CustomerCreditMemoDTO createCreditMemo(CreateCreditMemoRequest request, String username) {
        CustomerReference customer = findCustomerOrThrow(request.getCustomerId());
        LocalDate memoDate = request.getMemoDate() != null ? request.getMemoDate() : LocalDate.now();
        String currency = normalizeCurrency(request.getCurrency());
        String cmNo = documentSequenceService.generate("CM");
        BigDecimal amount = request.getAmount().setScale(2, RoundingMode.HALF_UP);

        String revAcc = resolveAccountCode(REVENUE_ACCOUNT, Account.AccountType.REVENUE);
        String arAcc = resolveAccountCode(AR_CONTROL, Account.AccountType.ASSET);

        JournalEntryDTO je = postJournal(
                memoDate,
                "Customer Credit Memo " + cmNo + " for " + customer.getCustomerName(),
                "CREDIT_MEMO",
                cmNo,
                null, null,
                List.of(
                        JournalLineCreateDTO.builder()
                                .accountCode(revAcc)
                                .debitAmount(amount).creditAmount(BigDecimal.ZERO)
                                .currency(currency)
                                .description("Sales Returns / Credit Memo: " + cmNo).build(),
                        JournalLineCreateDTO.builder()
                                .accountCode(arAcc)
                                .debitAmount(BigDecimal.ZERO).creditAmount(amount)
                                .currency(currency).customerId(customer.getId())
                                .counterpartyRef("CUSTOMER:" + customer.getId())
                                .description("AR Credit Reduction: " + cmNo).build()
                ),
                username
        );

        CustomerCreditMemo cm = creditMemoRepository.save(CustomerCreditMemo.builder()
                .tenantId(TenantContext.getTenantId())
                .creditMemoNumber(cmNo)
                .customer(customer)
                .customerName(customer.getCustomerName())
                .invoiceNumber(trimOrNull(request.getInvoiceNumber()))
                .rmaNumber(trimOrNull(request.getRmaNumber()))
                .orderNumber(trimOrNull(request.getOrderNumber()))
                .memoDate(memoDate)
                .amount(amount)
                .remainingAmount(amount)
                .currency(currency)
                .reason(request.getReason())
                .status("POSTED")
                .journalEntryRef(je.getJournalNumber())
                .createdBy(username)
                .build());

        if (cm.getInvoiceNumber() != null) {
            invoiceRepository.lockByInvoiceNumber(cm.getInvoiceNumber()).ifPresent(inv -> {
                assertAutoClearCurrency(inv, currency, "credit memo");
                if (!"CANCELLED".equals(inv.getStatus())
                        && inv.getCustomer().getId().equals(customer.getId()) && inv.getOpenBalance().signum() > 0) {
                    BigDecimal toApply = amount.min(inv.getOpenBalance());
                    applyArClearing(inv, cm.getCreditMemoNumber(), "CREDIT_MEMO", toApply,
                            "Applied credit memo " + cmNo, username);
                    cm.setRemainingAmount(cm.getRemainingAmount().subtract(toApply));
                    if (cm.getRemainingAmount().signum() == 0) cm.setStatus("APPLIED");
                    creditMemoRepository.save(cm);
                }
            });
        }

        return toCreditMemoDTO(creditMemoRepository.findById(cm.getId()).orElse(cm));
    }

    @Override
    @Transactional
    public CustomerCreditMemoDTO cancelCreditMemo(Long id, String username) {
        CustomerCreditMemo cm = creditMemoRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Credit memo not found: " + id));
        if ("CANCELLED".equals(cm.getStatus())) {
            throw new IllegalStateException("Credit memo is already cancelled.");
        }
        if (cm.getRemainingAmount().compareTo(cm.getAmount()) < 0) {
            throw new IllegalStateException("Cannot cancel a credit memo that has already been applied to invoices.");
        }
        reverseJournalIfPosted(cm.getJournalEntryRef(), username, "Credit memo " + cm.getCreditMemoNumber() + " cancelled");
        cm.setStatus("CANCELLED");
        cm.setRemainingAmount(BigDecimal.ZERO);
        return toCreditMemoDTO(creditMemoRepository.save(cm));
    }

    @Override
    @Transactional
    public void recordCreditMemoFromEvent(String creditMemoNumber, String rmaNumber, String orderNumber,
                                          Long customerId, BigDecimal amount, String currency) {
        if (creditMemoNumber == null || customerId == null || amount == null || amount.signum() <= 0) return;
        if (creditMemoRepository.findByCreditMemoNumber(creditMemoNumber).isPresent()) return;

        CustomerReference customer = customerReferenceRepository.findById(customerId).orElse(null);
        if (customer == null) return;

        String jeRef = journalEntryRepository.findBySourceDocTypeAndSourceDocRef("CREDIT_MEMO", creditMemoNumber)
                .map(JournalEntry::getJournalNumber).orElse(null);

        creditMemoRepository.save(CustomerCreditMemo.builder()
                .tenantId(TenantContext.getTenantId())
                .creditMemoNumber(creditMemoNumber)
                .customer(customer)
                .customerName(customer.getCustomerName())
                .rmaNumber(rmaNumber)
                .orderNumber(orderNumber)
                .memoDate(LocalDate.now())
                .amount(amount)
                .remainingAmount(amount)
                .currency(normalizeCurrency(currency))
                .reason("RMA Credit Disposition (" + (rmaNumber != null ? rmaNumber : "") + ")")
                .status("POSTED")
                .journalEntryRef(jeRef)
                .createdBy("system")
                .build());
    }

    // ── OPEN-ITEM AR / AP CLEARING ENGINE ────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public OpenItemClearingSummaryDTO getClearingSummary() {
        List<OpenClearingRecordDTO> history = clearingRepository.findAllByOrderByIdDesc().stream()
                .map(this::toClearingDTO)
                .toList();

        // AR open invoices
        List<OpenDocumentItemDTO> arInvoices = invoiceRepository.findAllByOrderByIdDesc().stream()
                .filter(i -> !"CANCELLED".equals(i.getStatus()))
                .map(i -> OpenDocumentItemDTO.builder()
                        .documentRef(i.getInvoiceNumber())
                        .documentType("CUSTOMER_INVOICE")
                        .counterpartyRef("CUSTOMER:" + i.getCustomer().getId())
                        .counterpartyName(i.getCustomerName())
                        .documentDate(i.getInvoiceDate())
                        .dueDate(i.getDueDate())
                        .currency(i.getCurrency())
                        .originalAmount(i.getTotalAmount())
                        .clearedAmount(i.getPaidAmount())
                        .openAmount(i.getOpenBalance())
                        .status(i.getOpenBalance().signum() <= 0 ? "CLEARED"
                                : (i.getPaidAmount().signum() > 0 ? "PARTIAL" : "OPEN"))
                        .build())
                .toList();

        // AR unapplied receipts + credit memos
        List<OpenDocumentItemDTO> arSettlements = new ArrayList<>();
        receiptRepository.findAllByOrderByIdDesc().stream()
                .filter(r -> !"CANCELLED".equals(r.getStatus()))
                .forEach(r -> {
                    BigDecimal cleared = r.getAmount().subtract(r.getUnallocatedAmount());
                    arSettlements.add(OpenDocumentItemDTO.builder()
                            .documentRef(r.getReceiptNumber())
                            .documentType("CASH_RECEIPT")
                            .counterpartyRef("CUSTOMER:" + r.getCustomer().getId())
                            .counterpartyName(r.getCustomerName())
                            .documentDate(r.getReceiptDate())
                            .currency(r.getCurrency())
                            .originalAmount(r.getAmount())
                            .clearedAmount(cleared)
                            .openAmount(r.getUnallocatedAmount())
                            .status(r.getUnallocatedAmount().signum() <= 0 ? "CLEARED"
                                    : (cleared.signum() > 0 ? "PARTIAL" : "OPEN"))
                            .build());
                });
        creditMemoRepository.findAllByOrderByIdDesc().stream()
                .filter(c -> !"CANCELLED".equals(c.getStatus()))
                .forEach(c -> {
                    BigDecimal cleared = c.getAmount().subtract(c.getRemainingAmount());
                    arSettlements.add(OpenDocumentItemDTO.builder()
                            .documentRef(c.getCreditMemoNumber())
                            .documentType("CREDIT_MEMO")
                            .counterpartyRef("CUSTOMER:" + c.getCustomer().getId())
                            .counterpartyName(c.getCustomerName())
                            .documentDate(c.getMemoDate())
                            .currency(c.getCurrency())
                            .originalAmount(c.getAmount())
                            .clearedAmount(cleared)
                            .openAmount(c.getRemainingAmount())
                            .status(c.getRemainingAmount().signum() <= 0 ? "CLEARED"
                                    : (cleared.signum() > 0 ? "PARTIAL" : "OPEN"))
                            .build());
                });

        // AP open payables (from GL account 2000 credits) & settlements (SupplierPayments + DebitNotes)
        Map<String, BigDecimal> apClearedByInvoice = new HashMap<>();
        Map<String, BigDecimal> apClearedBySettlement = new HashMap<>();
        for (OpenItemClearing clr : clearingRepository.findByLedgerTypeOrderByIdDesc("AP")) {
            apClearedByInvoice.merge(clr.getInvoiceRef(), clr.getClearedAmount(), BigDecimal::add);
            apClearedBySettlement.merge(clr.getSettlementRef(), clr.getClearedAmount(), BigDecimal::add);
        }

        Map<Long, String> supplierNameCache = new HashMap<>();
        supplierReferenceRepository.findAll().forEach(s -> supplierNameCache.put(s.getId(), s.getSupplierName()));

        List<JournalLine> apLines = journalLineRepository
                .findByAccountCodeAndCounterpartyRefIsNotNullAndJournalEntry_Status(AP_CONTROL, JournalEntry.JournalStatus.POSTED);

        Map<String, OpenDocumentItemDTO> apInvoicesMap = new LinkedHashMap<>();
        List<OpenDocumentItemDTO> apSettlements = new ArrayList<>();

        for (JournalLine line : apLines) {
            JournalEntry je = line.getJournalEntry();
            String docRef = (je.getSourceDocRef() != null && !je.getSourceDocRef().isBlank())
                    ? je.getSourceDocRef() : je.getJournalNumber();
            String supName = line.getSupplier() != null
                    ? line.getSupplier().getSupplierName()
                    : supplierNameCache.getOrDefault(parseIdSuffix(line.getCounterpartyRef()), line.getCounterpartyRef());

            if (line.getCreditAmount().signum() > 0 && !"REVERSAL".equals(je.getSourceDocType())) {
                OpenDocumentItemDTO existing = apInvoicesMap.get(docRef);
                BigDecimal orig = (existing != null ? existing.getOriginalAmount() : BigDecimal.ZERO).add(line.getCreditAmount());
                BigDecimal cleared = apClearedByInvoice.getOrDefault(docRef, BigDecimal.ZERO);
                BigDecimal open = orig.subtract(cleared).max(BigDecimal.ZERO);
                apInvoicesMap.put(docRef, OpenDocumentItemDTO.builder()
                        .documentRef(docRef)
                        .documentType("VENDOR_INVOICE")
                        .counterpartyRef(line.getCounterpartyRef())
                        .counterpartyName(supName)
                        .documentDate(je.getPostingDate())
                        .dueDate(je.getPostingDate().plusDays(30))
                        .currency(line.getCurrency())
                        .originalAmount(orig)
                        .clearedAmount(cleared)
                        .openAmount(open)
                        .status(open.signum() <= 0 ? "CLEARED" : (cleared.signum() > 0 ? "PARTIAL" : "OPEN"))
                        .build());
            } else if (line.getDebitAmount().signum() > 0 && "DEBIT_NOTE".equals(je.getSourceDocType())) {
                BigDecimal orig = line.getDebitAmount();
                BigDecimal cleared = apClearedBySettlement.getOrDefault(docRef, BigDecimal.ZERO);
                BigDecimal open = orig.subtract(cleared).max(BigDecimal.ZERO);
                apSettlements.add(OpenDocumentItemDTO.builder()
                        .documentRef(docRef)
                        .documentType("DEBIT_NOTE")
                        .counterpartyRef(line.getCounterpartyRef())
                        .counterpartyName(supName)
                        .documentDate(je.getPostingDate())
                        .currency(line.getCurrency())
                        .originalAmount(orig)
                        .clearedAmount(cleared)
                        .openAmount(open)
                        .status(open.signum() <= 0 ? "CLEARED" : (cleared.signum() > 0 ? "PARTIAL" : "OPEN"))
                        .build());
            }
        }

        for (SupplierPayment pay : supplierPaymentRepository.findAll()) {
            if (pay.getStatus() == PaymentStatus.CANCELLED) continue;
            BigDecimal cleared = apClearedBySettlement.getOrDefault(pay.getPaymentNumber(), BigDecimal.ZERO);
            BigDecimal open = pay.getAmount().subtract(cleared).max(BigDecimal.ZERO);
            apSettlements.add(OpenDocumentItemDTO.builder()
                    .documentRef(pay.getPaymentNumber())
                    .documentType("SUPPLIER_PAYMENT")
                    .counterpartyRef("SUPPLIER:" + pay.getSupplier().getId())
                    .counterpartyName(pay.getSupplier().getSupplierName())
                    .documentDate(pay.getPaymentDate())
                    .currency(pay.getCurrency())
                    .originalAmount(pay.getAmount())
                    .clearedAmount(cleared)
                    .openAmount(open)
                    .status(open.signum() <= 0 ? "CLEARED" : (cleared.signum() > 0 ? "PARTIAL" : "OPEN"))
                    .build());
        }

        List<OpenDocumentItemDTO> apInvoices = new ArrayList<>(apInvoicesMap.values());

        BigDecimal totalArOpen = arInvoices.stream().map(OpenDocumentItemDTO::getOpenAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalArCredits = arSettlements.stream().map(OpenDocumentItemDTO::getOpenAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalApOpen = apInvoices.stream().map(OpenDocumentItemDTO::getOpenAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalApPay = apSettlements.stream().map(OpenDocumentItemDTO::getOpenAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        return OpenItemClearingSummaryDTO.builder()
                .totalArOpenInvoices(totalArOpen)
                .totalArUnappliedCredits(totalArCredits)
                .totalApOpenPayables(totalApOpen)
                .totalApUnappliedPayments(totalApPay)
                .arOpenInvoices(arInvoices)
                .arAvailableSettlements(arSettlements)
                .apOpenInvoices(apInvoices)
                .apAvailableSettlements(apSettlements)
                .clearingHistory(history)
                .build();
    }

    @Override
    @Transactional
    public OpenClearingRecordDTO clearOpenItem(ClearOpenItemRequest request, String username) {
        String ledger = request.getLedgerType().trim().toUpperCase();
        BigDecimal amt = request.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amt.signum() <= 0) {
            throw new IllegalArgumentException("Clearing amount must be positive.");
        }

        if ("AR".equals(ledger)) {
            CustomerInvoice inv = invoiceRepository.lockByInvoiceNumber(request.getInvoiceRef().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Customer invoice not found: " + request.getInvoiceRef()));
            if ("CANCELLED".equals(inv.getStatus())) {
                throw new IllegalStateException("Cannot clear against a cancelled invoice.");
            }
            if (amt.compareTo(inv.getOpenBalance()) > 0) {
                throw new IllegalArgumentException("Clearing amount (" + amt + ") exceeds invoice open balance (" + inv.getOpenBalance() + ").");
            }

            if ("CASH_RECEIPT".equalsIgnoreCase(request.getSettlementType())) {
                CashReceipt rcpt = receiptRepository.lockByReceiptNumber(request.getSettlementRef().trim())
                        .orElseThrow(() -> new ResourceNotFoundException("Cash receipt not found: " + request.getSettlementRef()));
                if ("CANCELLED".equals(rcpt.getStatus())) {
                    throw new IllegalStateException("Cannot clear using a cancelled cash receipt.");
                }
                if (!rcpt.getCustomer().getId().equals(inv.getCustomer().getId())) {
                    throw new IllegalArgumentException("Cash receipt belongs to a different customer.");
                }
                if (!inv.getCurrency().equalsIgnoreCase(rcpt.getCurrency())) {
                    throw new IllegalArgumentException("Currency mismatch: invoice is " + inv.getCurrency() + " but receipt is " + rcpt.getCurrency() + ".");
                }
                if (amt.compareTo(rcpt.getUnallocatedAmount()) > 0) {
                    throw new IllegalArgumentException("Clearing amount exceeds receipt unallocated balance (" + rcpt.getUnallocatedAmount() + ").");
                }
                rcpt.setUnallocatedAmount(rcpt.getUnallocatedAmount().subtract(amt));
                receiptRepository.save(rcpt);
                return toClearingDTO(applyArClearing(inv, rcpt.getReceiptNumber(), "CASH_RECEIPT", amt, request.getRemarks(), username));
            } else if ("CREDIT_MEMO".equalsIgnoreCase(request.getSettlementType())) {
                CustomerCreditMemo cm = creditMemoRepository.lockByCreditMemoNumber(request.getSettlementRef().trim())
                        .orElseThrow(() -> new ResourceNotFoundException("Credit memo not found: " + request.getSettlementRef()));
                if ("CANCELLED".equals(cm.getStatus())) {
                    throw new IllegalStateException("Cannot clear using a cancelled credit memo.");
                }
                if (!cm.getCustomer().getId().equals(inv.getCustomer().getId())) {
                    throw new IllegalArgumentException("Credit memo belongs to a different customer.");
                }
                if (!inv.getCurrency().equalsIgnoreCase(cm.getCurrency())) {
                    throw new IllegalArgumentException("Currency mismatch: invoice is " + inv.getCurrency() + " but credit memo is " + cm.getCurrency() + ".");
                }
                if (amt.compareTo(cm.getRemainingAmount()) > 0) {
                    throw new IllegalArgumentException("Clearing amount exceeds credit memo remaining amount (" + cm.getRemainingAmount() + ").");
                }
                cm.setRemainingAmount(cm.getRemainingAmount().subtract(amt));
                if (cm.getRemainingAmount().signum() == 0) cm.setStatus("APPLIED");
                creditMemoRepository.save(cm);
                return toClearingDTO(applyArClearing(inv, cm.getCreditMemoNumber(), "CREDIT_MEMO", amt, request.getRemarks(), username));
            }
            throw new IllegalArgumentException("Unsupported AR settlementType: " + request.getSettlementType());
        } else if ("AP".equals(ledger)) {
            clearingRepository.lockApClearing(); // serialise before reading the open balances below
            OpenItemClearingSummaryDTO snapshot = getClearingSummary();
            OpenDocumentItemDTO apInv = snapshot.getApOpenInvoices().stream()
                    .filter(i -> i.getDocumentRef().equals(request.getInvoiceRef().trim()))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("AP payable document not found: " + request.getInvoiceRef()));
            OpenDocumentItemDTO apSettle = snapshot.getApAvailableSettlements().stream()
                    .filter(s -> s.getDocumentRef().equals(request.getSettlementRef().trim()))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("AP settlement not found: " + request.getSettlementRef()));
            if (!Objects.equals(apInv.getCounterpartyRef(), apSettle.getCounterpartyRef())) {
                throw new IllegalArgumentException("Payable and settlement belong to different suppliers.");
            }
            if (!Objects.equals(apInv.getCurrency(), apSettle.getCurrency())) {
                throw new IllegalArgumentException("Currency mismatch between payable (" + apInv.getCurrency() + ") and settlement (" + apSettle.getCurrency() + ").");
            }
            if (amt.compareTo(apInv.getOpenAmount()) > 0) {
                throw new IllegalArgumentException("Clearing amount exceeds AP open balance (" + apInv.getOpenAmount() + ").");
            }
            if (amt.compareTo(apSettle.getOpenAmount()) > 0) {
                throw new IllegalArgumentException("Clearing amount exceeds available settlement balance (" + apSettle.getOpenAmount() + ").");
            }

            OpenItemClearing saved = clearingRepository.save(OpenItemClearing.builder()
                    .tenantId(TenantContext.getTenantId())
                    .clearingNumber(documentSequenceService.generate("CLR"))
                    .ledgerType("AP")
                    .counterpartyRef(apInv.getCounterpartyRef())
                    .counterpartyName(apInv.getCounterpartyName())
                    .invoiceRef(apInv.getDocumentRef())
                    .settlementRef(apSettle.getDocumentRef())
                    .settlementType(apSettle.getDocumentType())
                    .clearedAmount(amt)
                    .currency(apInv.getCurrency())
                    .clearedDate(LocalDate.now())
                    .remarks(request.getRemarks())
                    .clearedBy(username)
                    .build());
            return toClearingDTO(saved);
        }

        throw new IllegalArgumentException("ledgerType must be AR or AP.");
    }

    // ── HELPERS ──────────────────────────────────────────────────────────────

    private OpenItemClearing applyArClearing(CustomerInvoice inv, String settlementRef, String settlementType,
                                             BigDecimal amount, String remarks, String username) {
        BigDecimal newPaid = inv.getPaidAmount().add(amount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal newOpen = inv.getTotalAmount().subtract(newPaid).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        inv.setPaidAmount(newPaid);
        inv.setOpenBalance(newOpen);
        inv.setStatus(newOpen.signum() <= 0 ? "PAID" : "PARTIAL");
        invoiceRepository.save(inv);

        return clearingRepository.save(OpenItemClearing.builder()
                .tenantId(TenantContext.getTenantId())
                .clearingNumber(documentSequenceService.generate("CLR"))
                .ledgerType("AR")
                .counterpartyRef("CUSTOMER:" + inv.getCustomer().getId())
                .counterpartyName(inv.getCustomerName())
                .invoiceRef(inv.getInvoiceNumber())
                .settlementRef(settlementRef)
                .settlementType(settlementType)
                .clearedAmount(amount)
                .currency(inv.getCurrency())
                .clearedDate(LocalDate.now())
                .remarks(remarks)
                .clearedBy(username)
                .build());
    }

    private JournalEntryDTO postJournal(LocalDate date, String narration, String docType, String docRef,
                                        Long costCenterId, Long profitCenterId,
                                        List<JournalLineCreateDTO> lines, String username) {
        JournalEntryCreateDTO dto = JournalEntryCreateDTO.builder()
                .postingDate(date)
                .narration(narration)
                .sourceDocType(docType)
                .sourceDocRef(docRef)
                .costCenterId(costCenterId)
                .profitCenterId(profitCenterId)
                .lines(lines)
                .build();
        JournalEntryDTO created = journalEntryService.create(dto, username);
        return journalEntryService.submit(created.getId(), username);
    }

    /** Same rule as manual clearOpenItem: an AR item is only settled in its own currency. */
    private void assertAutoClearCurrency(CustomerInvoice inv, String settlementCurrency, String what) {
        if (inv.getCurrency() != null && !inv.getCurrency().equalsIgnoreCase(settlementCurrency)) {
            throw new IllegalArgumentException("Currency mismatch: invoice " + inv.getInvoiceNumber() + " is "
                    + inv.getCurrency() + " but " + what + " is " + settlementCurrency + ".");
        }
    }

    /** @return "REVERSED", "WITHDRAWN" or null when the journal needed nothing. */
    private String reverseJournalIfPosted(String journalNumber, String username, String reason) {
        if (journalNumber == null || journalNumber.isBlank()) return null;
        JournalEntry j = journalEntryRepository.findByJournalNumber(journalNumber).orElse(null);
        if (j == null) return null;
        if (j.getStatus() == JournalEntry.JournalStatus.POSTED) {
            // Follow reversal chains: if this journal's reversal was itself reversed, the original effect is
            // back in the ledger, so the live tail of the chain is what must be reversed now.
            JournalEntry live = j;
            int hops = 0;
            while (live.getReversedByJournalId() != null && hops++ < 10) {
                JournalEntry rev = journalEntryRepository.findById(live.getReversedByJournalId()).orElse(null);
                if (rev == null || rev.getReversedByJournalId() == null) { live = null; break; }
                live = journalEntryRepository.findById(rev.getReversedByJournalId()).orElse(null);
                if (live == null) break;
            }
            if (live != null && live.getStatus() == JournalEntry.JournalStatus.POSTED && live.getReversedByJournalId() == null) {
                journalEntryService.reverse(live.getId(), username, reason);
                return "REVERSED";
            }
            return null;
        }
        if (j.getStatus() == JournalEntry.JournalStatus.PENDING_APPROVAL
                || j.getStatus() == JournalEntry.JournalStatus.DRAFT) {
            // Not in the ledger yet: withdraw it so it cannot be approved for a cancelled document.
            journalEntryService.withdraw(j.getId(), username, reason);
            return "WITHDRAWN";
        }
        return null;
    }

    /**
     * One-off / repeatable repair for documents cancelled before cancellation handled unposted
     * journals: withdraws their still-pending journals and reverses any that were approved (posted)
     * after the cancellation. Idempotent — a second run finds nothing to do.
     */
    @Override
    @Transactional
    public Map<String, Object> reconcileCancelledDocumentJournals(String username) {
        List<String> withdrawn = new ArrayList<>();
        List<String> reversed = new ArrayList<>();
        java.util.function.BiConsumer<String, String> fix = (jeRef, doc) -> {
            String action = reverseJournalIfPosted(jeRef, username, "Reconciliation: " + doc + " is cancelled");
            if ("WITHDRAWN".equals(action)) withdrawn.add(jeRef + " (" + doc + ")");
            if ("REVERSED".equals(action)) reversed.add(jeRef + " (" + doc + ")");
        };
        invoiceRepository.findAll().stream().filter(i -> "CANCELLED".equals(i.getStatus()))
                .forEach(i -> fix.accept(i.getJournalEntryRef(), "invoice " + i.getInvoiceNumber()));
        receiptRepository.findAll().stream().filter(r -> "CANCELLED".equals(r.getStatus()))
                .forEach(r -> fix.accept(r.getJournalEntryRef(), "cash receipt " + r.getReceiptNumber()));
        creditMemoRepository.findAll().stream().filter(m -> "CANCELLED".equals(m.getStatus()))
                .forEach(m -> fix.accept(m.getJournalEntryRef(), "credit memo " + m.getCreditMemoNumber()));
        log.info("[O2C] Reconciled cancelled-document journals by {}: withdrawn={} reversed={}", username, withdrawn, reversed);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("withdrawnJournals", withdrawn);
        out.put("reversedJournals", reversed);
        return out;
    }

    private String resolveAccountCode(String preferredCode, Account.AccountType fallbackType) {
        Optional<Account> exact = accountRepository.findByAccountCode(preferredCode);
        if (exact.isPresent() && Boolean.TRUE.equals(exact.get().getActiveStatus())
                && exact.get().getPostingPermission() != Account.PostingPermission.HEADER_ONLY) {
            return exact.get().getAccountCode();
        }
        return accountRepository.findAll().stream()
                .filter(a -> Boolean.TRUE.equals(a.getActiveStatus())
                        && a.getPostingPermission() != Account.PostingPermission.HEADER_ONLY
                        && a.getAccountType() == fallbackType)
                .map(Account::getAccountCode)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No active postable " + fallbackType + " account found in Chart of Accounts."));
    }

    private CustomerReference findCustomerOrThrow(Long customerId) {
        return customerReferenceRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Customer " + customerId + " is not yet synced to finance-service."));
    }

    private String normalizeCurrency(String c) {
        String cur = (c != null && !c.isBlank()) ? c.trim().toUpperCase() : "INR";
        if (!cur.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Currency must be a 3-letter ISO code, got: " + c);
        }
        return cur;
    }

    private String trimOrNull(String s) {
        return (s != null && !s.isBlank()) ? s.trim() : null;
    }

    private Long parseIdSuffix(String ref) {
        if (ref == null || !ref.contains(":")) return -1L;
        try { return Long.parseLong(ref.substring(ref.indexOf(':') + 1)); } catch (Exception e) { return -1L; }
    }

    private CustomerInvoiceDTO toInvoiceDTO(CustomerInvoice i) {
        return CustomerInvoiceDTO.builder()
                .id(i.getId())
                .invoiceNumber(i.getInvoiceNumber())
                .customerId(i.getCustomer().getId())
                .customerName(i.getCustomerName())
                .salesOrderNumber(i.getSalesOrderNumber())
                .dispatchNumber(i.getDispatchNumber())
                .contractNumber(i.getContractNumber())
                .invoiceDate(i.getInvoiceDate())
                .dueDate(i.getDueDate())
                .currency(i.getCurrency())
                .subtotalAmount(i.getSubtotalAmount())
                .taxAmount(i.getTaxAmount())
                .totalAmount(i.getTotalAmount())
                .paidAmount(i.getPaidAmount())
                .openBalance(i.getOpenBalance())
                .status(i.getStatus())
                .journalEntryRef(i.getJournalEntryRef())
                .remarks(i.getRemarks())
                .createdBy(i.getCreatedBy())
                .createdAt(i.getCreatedAt())
                .lines(i.getLines().stream().map(l -> CustomerInvoiceLineDTO.builder()
                        .id(l.getId())
                        .description(l.getDescription())
                        .partNumber(l.getPartNumber())
                        .quantity(l.getQuantity())
                        .unitPrice(l.getUnitPrice())
                        .taxPercent(l.getTaxPercent())
                        .lineTotal(l.getLineTotal())
                        .build()).toList())
                .build();
    }

    private CashReceiptDTO toReceiptDTO(CashReceipt r) {
        return CashReceiptDTO.builder()
                .id(r.getId())
                .receiptNumber(r.getReceiptNumber())
                .customerId(r.getCustomer().getId())
                .customerName(r.getCustomerName())
                .invoiceNumber(r.getInvoiceNumber())
                .receiptDate(r.getReceiptDate())
                .amount(r.getAmount())
                .unallocatedAmount(r.getUnallocatedAmount())
                .currency(r.getCurrency())
                .paymentMethod(r.getPaymentMethod())
                .referenceNo(r.getReferenceNo())
                .status(r.getStatus())
                .journalEntryRef(r.getJournalEntryRef())
                .remarks(r.getRemarks())
                .createdBy(r.getCreatedBy())
                .createdAt(r.getCreatedAt())
                .build();
    }

    private CustomerCreditMemoDTO toCreditMemoDTO(CustomerCreditMemo c) {
        return CustomerCreditMemoDTO.builder()
                .id(c.getId())
                .creditMemoNumber(c.getCreditMemoNumber())
                .customerId(c.getCustomer().getId())
                .customerName(c.getCustomerName())
                .invoiceNumber(c.getInvoiceNumber())
                .rmaNumber(c.getRmaNumber())
                .orderNumber(c.getOrderNumber())
                .memoDate(c.getMemoDate())
                .amount(c.getAmount())
                .remainingAmount(c.getRemainingAmount())
                .currency(c.getCurrency())
                .reason(c.getReason())
                .status(c.getStatus())
                .journalEntryRef(c.getJournalEntryRef())
                .createdBy(c.getCreatedBy())
                .createdAt(c.getCreatedAt())
                .build();
    }

    private OpenClearingRecordDTO toClearingDTO(OpenItemClearing c) {
        return OpenClearingRecordDTO.builder()
                .id(c.getId())
                .clearingNumber(c.getClearingNumber())
                .ledgerType(c.getLedgerType())
                .counterpartyRef(c.getCounterpartyRef())
                .counterpartyName(c.getCounterpartyName())
                .invoiceRef(c.getInvoiceRef())
                .settlementRef(c.getSettlementRef())
                .settlementType(c.getSettlementType())
                .clearedAmount(c.getClearedAmount())
                .currency(c.getCurrency())
                .clearedDate(c.getClearedDate())
                .remarks(c.getRemarks())
                .clearedBy(c.getClearedBy())
                .build();
    }
}
