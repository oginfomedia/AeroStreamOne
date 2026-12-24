package com.aerospace.finance_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.finance_service.dto.JournalEntryCreateDTO;
import com.aerospace.finance_service.dto.JournalEntryDTO;
import com.aerospace.finance_service.dto.OrderToCashDTOs.*;
import com.aerospace.finance_service.entity.*;
import com.aerospace.finance_service.entity.SupplierPayment.PaymentMethod;
import com.aerospace.finance_service.repository.*;
import com.aerospace.finance_service.service.JournalEntryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderToCashServiceImplTest {

    @Mock CustomerInvoiceRepository invoiceRepository;
    @Mock CashReceiptRepository receiptRepository;
    @Mock CustomerCreditMemoRepository creditMemoRepository;
    @Mock OpenItemClearingRepository clearingRepository;
    @Mock CustomerReferenceRepository customerReferenceRepository;
    @Mock SupplierReferenceRepository supplierReferenceRepository;
    @Mock SupplierPaymentRepository supplierPaymentRepository;
    @Mock JournalLineRepository journalLineRepository;
    @Mock JournalEntryRepository journalEntryRepository;
    @Mock AccountRepository accountRepository;
    @Mock JournalEntryService journalEntryService;
    @Mock DocumentSequenceService documentSequenceService;

    OrderToCashServiceImpl service;
    CustomerReference cust;

    @BeforeEach
    void setUp() {
        service = new OrderToCashServiceImpl(
                invoiceRepository, receiptRepository, creditMemoRepository, clearingRepository,
                customerReferenceRepository, supplierReferenceRepository, supplierPaymentRepository,
                journalLineRepository, journalEntryRepository, accountRepository,
                journalEntryService, documentSequenceService);
        cust = CustomerReference.builder().id(1L).customerName("Skyline Air").build();
        when(customerReferenceRepository.findById(1L)).thenReturn(Optional.of(cust));
        when(documentSequenceService.generate(anyString())).thenAnswer(i -> i.getArgument(0) + "-0001");
        when(accountRepository.findByAccountCode("1200")).thenReturn(Optional.of(
                Account.builder().id(1L).accountCode("1200").accountType(Account.AccountType.ASSET).activeStatus(true)
                        .postingPermission(Account.PostingPermission.POSTABLE).build()));
        when(accountRepository.findByAccountCode("4000")).thenReturn(Optional.of(
                Account.builder().id(2L).accountCode("4000").accountType(Account.AccountType.REVENUE).activeStatus(true)
                        .postingPermission(Account.PostingPermission.POSTABLE).build()));
        when(journalEntryService.create(any(JournalEntryCreateDTO.class), anyString()))
                .thenReturn(JournalEntryDTO.builder().id(1L).journalNumber("JE-0001").build());
        when(journalEntryService.submit(1L, "acct"))
                .thenReturn(JournalEntryDTO.builder().id(1L).journalNumber("JE-0001").build());
        when(invoiceRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(receiptRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(clearingRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void createInvoice_rejectsReversedDueDateAndNegativePrice() {
        var req = new CreateCustomerInvoiceRequest(
                1L, null, null, null, LocalDate.now(), LocalDate.now().minusDays(2),
                "USD", null, null, null, List.of(new CustomerInvoiceLineRequest("Part A", "P-1", 1, new BigDecimal("100"), BigDecimal.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomerInvoice(req, "acct"));

        req.setDueDate(LocalDate.now().plusDays(15));
        req.setLines(List.of(new CustomerInvoiceLineRequest("Part A", "P-1", 1, new BigDecimal("-10"), BigDecimal.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomerInvoice(req, "acct"));
    }

    @Test
    void clearOpenItem_blocksCancelledReceipt_currencyMismatch_andOverClearing() {
        CustomerInvoice usdInv = CustomerInvoice.builder()
                .id(10L).invoiceNumber("INV-1").customer(cust).customerName("Skyline Air")
                .currency("USD").totalAmount(new BigDecimal("1000.00")).paidAmount(BigDecimal.ZERO)
                .openBalance(new BigDecimal("1000.00")).status("POSTED").build();
        CashReceipt inrRcpt = CashReceipt.builder()
                .id(20L).receiptNumber("RCPT-1").customer(cust).customerName("Skyline Air")
                .currency("INR").amount(new BigDecimal("1000.00")).unallocatedAmount(new BigDecimal("1000.00"))
                .paymentMethod(PaymentMethod.BANK_TRANSFER).status("POSTED").build();
        CashReceipt cancelledUsd = CashReceipt.builder()
                .id(21L).receiptNumber("RCPT-2").customer(cust).customerName("Skyline Air")
                .currency("USD").amount(new BigDecimal("500.00")).unallocatedAmount(new BigDecimal("500.00"))
                .paymentMethod(PaymentMethod.BANK_TRANSFER).status("CANCELLED").build();
        CashReceipt usdRcpt = CashReceipt.builder()
                .id(22L).receiptNumber("RCPT-3").customer(cust).customerName("Skyline Air")
                .currency("USD").amount(new BigDecimal("600.00")).unallocatedAmount(new BigDecimal("600.00"))
                .paymentMethod(PaymentMethod.BANK_TRANSFER).status("POSTED").build();

        when(invoiceRepository.lockByInvoiceNumber("INV-1")).thenReturn(Optional.of(usdInv));
        when(receiptRepository.lockByReceiptNumber("RCPT-1")).thenReturn(Optional.of(inrRcpt));
        when(receiptRepository.lockByReceiptNumber("RCPT-2")).thenReturn(Optional.of(cancelledUsd));
        when(receiptRepository.lockByReceiptNumber("RCPT-3")).thenReturn(Optional.of(usdRcpt));

        assertThrows(IllegalArgumentException.class, () -> service.clearOpenItem(
                new ClearOpenItemRequest("AR", "INV-1", "RCPT-1", "CASH_RECEIPT", new BigDecimal("200"), null), "acct"));
        assertThrows(IllegalStateException.class, () -> service.clearOpenItem(
                new ClearOpenItemRequest("AR", "INV-1", "RCPT-2", "CASH_RECEIPT", new BigDecimal("200"), null), "acct"));
        assertThrows(IllegalArgumentException.class, () -> service.clearOpenItem(
                new ClearOpenItemRequest("AR", "INV-1", "RCPT-3", "CASH_RECEIPT", new BigDecimal("700"), null), "acct"));

        OpenClearingRecordDTO cleared = service.clearOpenItem(
                new ClearOpenItemRequest("AR", "INV-1", "RCPT-3", "CASH_RECEIPT", new BigDecimal("400"), "Partial"), "acct");
        assertEquals("AR", cleared.getLedgerType());
        assertEquals(0, new BigDecimal("600.00").compareTo(usdInv.getOpenBalance()));
        assertEquals("PARTIAL", usdInv.getStatus());
        assertEquals(0, new BigDecimal("200.00").compareTo(usdRcpt.getUnallocatedAmount()));
    }

    /** Regression E2E D-05: auto-clear on receipt must lock the invoice and refuse a foreign-currency receipt. */
    @Test
    void createCashReceipt_autoClear_rejectsCurrencyMismatch_andUsesLockedInvoice() {
        CustomerInvoice inrInv = CustomerInvoice.builder()
                .id(30L).invoiceNumber("INV-30").customer(cust).customerName("Skyline Air")
                .currency("INR").totalAmount(new BigDecimal("900.00")).paidAmount(BigDecimal.ZERO)
                .openBalance(new BigDecimal("900.00")).status("POSTED").build();
        when(invoiceRepository.lockByInvoiceNumber("INV-30")).thenReturn(Optional.of(inrInv));
        when(invoiceRepository.findByInvoiceNumber("INV-30")).thenReturn(Optional.of(inrInv));
        when(accountRepository.findByAccountCode("1100")).thenReturn(Optional.of(
                Account.builder().id(3L).accountCode("1100").accountType(Account.AccountType.ASSET).activeStatus(true)
                        .postingPermission(Account.PostingPermission.POSTABLE).build()));

        var eur = new CreateCashReceiptRequest(1L, "INV-30", LocalDate.now(), new BigDecimal("500"), "EUR",
                PaymentMethod.BANK_TRANSFER, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> service.createCashReceipt(eur, "acct"));
        assertEquals(0, new BigDecimal("900.00").compareTo(inrInv.getOpenBalance()), "foreign receipt must not reduce the invoice");

        var inr = new CreateCashReceiptRequest(1L, "INV-30", LocalDate.now(), new BigDecimal("500"), "INR",
                PaymentMethod.BANK_TRANSFER, null, null, null);
        service.createCashReceipt(inr, "acct");
        assertEquals(0, new BigDecimal("400.00").compareTo(inrInv.getOpenBalance()));
        verify(invoiceRepository, never()).findByInvoiceNumber("INV-30");
    }

    /** Regression E2E D-09f: cancelling a document whose JE is still pending must withdraw it, not leave it approvable. */
    @Test
    void cancelInvoice_withPendingJournal_withdrawsIt_andPostedJournal_isReversed() {
        CustomerInvoice inv = CustomerInvoice.builder()
                .id(40L).invoiceNumber("INV-40").customer(cust).customerName("Skyline Air").currency("USD")
                .totalAmount(new BigDecimal("900.00")).paidAmount(BigDecimal.ZERO).openBalance(new BigDecimal("900.00"))
                .status("POSTED").journalEntryRef("JE-40").build();
        JournalEntry pending = JournalEntry.builder().id(40L).journalNumber("JE-40")
                .status(JournalEntry.JournalStatus.PENDING_APPROVAL).build();
        when(invoiceRepository.lockById(40L)).thenReturn(Optional.of(inv));
        when(journalEntryRepository.findByJournalNumber("JE-40")).thenReturn(Optional.of(pending));

        service.cancelCustomerInvoice(40L, "acct");
        assertEquals("CANCELLED", inv.getStatus());
        verify(journalEntryService).withdraw(org.mockito.ArgumentMatchers.eq(40L), anyString(), anyString());
        verify(journalEntryService, never()).reverse(anyLong(), anyString(), anyString());

        CustomerInvoice inv2 = CustomerInvoice.builder()
                .id(41L).invoiceNumber("INV-41").customer(cust).customerName("Skyline Air").currency("USD")
                .totalAmount(new BigDecimal("100.00")).paidAmount(BigDecimal.ZERO).openBalance(new BigDecimal("100.00"))
                .status("POSTED").journalEntryRef("JE-41").build();
        JournalEntry posted = JournalEntry.builder().id(41L).journalNumber("JE-41")
                .status(JournalEntry.JournalStatus.POSTED).build();
        when(invoiceRepository.lockById(41L)).thenReturn(Optional.of(inv2));
        when(journalEntryRepository.findByJournalNumber("JE-41")).thenReturn(Optional.of(posted));
        service.cancelCustomerInvoice(41L, "acct");
        verify(journalEntryService).reverse(org.mockito.ArgumentMatchers.eq(41L), anyString(), anyString());
    }

    /** Regression E2E C-06c / D-02h: billed milestone becomes an AR invoice numbered with its CINV ref; bad currency is a 400. */
    @Test
    void contractMilestone_createsArInvoiceOnce_withMilestoneRefAsNumber_andCurrencyIsValidated() {
        when(invoiceRepository.findByInvoiceNumber("CINV-9")).thenReturn(Optional.empty());
        when(journalEntryService.submit(1L, "system"))
                .thenReturn(JournalEntryDTO.builder().id(1L).journalNumber("JE-0001").build());

        CustomerInvoiceDTO dto = service.createInvoiceFromContractMilestone("CINV-9", "CTR-9", "MS1", "CDR", 1L, new BigDecimal("3000.00"), "USD");
        assertEquals("CINV-9", dto.getInvoiceNumber());
        assertEquals("CTR-9", dto.getContractNumber());
        assertEquals(0, new BigDecimal("3000.00").compareTo(dto.getTotalAmount()));
        verify(journalEntryService).create(any(JournalEntryCreateDTO.class), anyString());

        // Kafka redelivery: invoice already exists -> no second invoice / journal
        CustomerInvoice existing = CustomerInvoice.builder().id(9L).invoiceNumber("CINV-9").customer(cust).customerName("Skyline Air")
                .currency("USD").totalAmount(new BigDecimal("3000.00")).paidAmount(BigDecimal.ZERO)
                .openBalance(new BigDecimal("3000.00")).status("POSTED").build();
        when(invoiceRepository.findByInvoiceNumber("CINV-9")).thenReturn(Optional.of(existing));
        service.createInvoiceFromContractMilestone("CINV-9", "CTR-9", "MS1", "CDR", 1L, new BigDecimal("3000.00"), "USD");
        verify(journalEntryService, org.mockito.Mockito.times(1)).create(any(JournalEntryCreateDTO.class), anyString());

        var bad = new CreateCustomerInvoiceRequest(1L, null, null, null, LocalDate.now(), LocalDate.now().plusDays(5),
                "TOOLONGCUR", null, null, null, List.of(new CustomerInvoiceLineRequest("Part A", "P-1", 1, new BigDecimal("100"), BigDecimal.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomerInvoice(bad, "acct"));
    }

    /** Regression: repair of documents cancelled before the D-09f fix — pending withdrawn, posted reversed, idempotent. */
    @Test
    void reconcileCancelledDocumentJournals_withdrawsPending_reversesPosted() {
        CustomerInvoice pendingInv = CustomerInvoice.builder().id(50L).invoiceNumber("INV-50").customer(cust)
                .status("CANCELLED").journalEntryRef("JE-50").build();
        CustomerInvoice postedInv = CustomerInvoice.builder().id(51L).invoiceNumber("INV-51").customer(cust)
                .status("CANCELLED").journalEntryRef("JE-51").build();
        CustomerInvoice liveInv = CustomerInvoice.builder().id(52L).invoiceNumber("INV-52").customer(cust)
                .status("POSTED").journalEntryRef("JE-52").build();
        when(invoiceRepository.findAll()).thenReturn(List.of(pendingInv, postedInv, liveInv));
        when(receiptRepository.findAll()).thenReturn(List.of());
        when(creditMemoRepository.findAll()).thenReturn(List.of());
        when(journalEntryRepository.findByJournalNumber("JE-50")).thenReturn(Optional.of(
                JournalEntry.builder().id(50L).journalNumber("JE-50").status(JournalEntry.JournalStatus.PENDING_APPROVAL).build()));
        when(journalEntryRepository.findByJournalNumber("JE-51")).thenReturn(Optional.of(
                JournalEntry.builder().id(51L).journalNumber("JE-51").status(JournalEntry.JournalStatus.POSTED).build()));

        var out = service.reconcileCancelledDocumentJournals("fm");
        assertEquals(List.of("JE-50 (invoice INV-50)"), out.get("withdrawnJournals"));
        assertEquals(List.of("JE-51 (invoice INV-51)"), out.get("reversedJournals"));
        verify(journalEntryService).withdraw(org.mockito.ArgumentMatchers.eq(50L), anyString(), anyString());
        verify(journalEntryService).reverse(org.mockito.ArgumentMatchers.eq(51L), anyString(), anyString());
        verify(journalEntryRepository, never()).findByJournalNumber("JE-52");
    }
}
