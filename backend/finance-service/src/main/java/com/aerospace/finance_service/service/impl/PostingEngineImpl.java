package com.aerospace.finance_service.service.impl;

import com.aerospace.finance_service.dto.JournalEntryCreateDTO;
import com.aerospace.finance_service.dto.JournalEntryDTO;
import com.aerospace.finance_service.dto.JournalLineCreateDTO;
import com.aerospace.finance_service.dto.TaxCalculationResult;
import com.aerospace.finance_service.entity.PostingRule;
import com.aerospace.finance_service.entity.PostingTriggerType;
import com.aerospace.finance_service.entity.TaxRate;
import com.aerospace.finance_service.exception.ResourceNotFoundException;
import com.aerospace.finance_service.repository.PostingRuleRepository;
import com.aerospace.finance_service.service.JournalEntryService;
import com.aerospace.finance_service.service.PostingEngine;
import com.aerospace.finance_service.service.TaxCalculator;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PostingEngineImpl implements PostingEngine {

    private static final Logger log = LoggerFactory.getLogger(PostingEngineImpl.class);

    private final PostingRuleRepository postingRuleRepository;
    private final TaxCalculator taxCalculator;
    private final JournalEntryService journalEntryService;
    private static final String SYSTEM_USER = "posting-engine";

    /**
     * The single entry point every business-event consumer calls. Given a trigger type
     * and an amount, it: (1) looks up the configured PostingRule for that trigger —
     * fails loudly if none, a missing rule should never silently swallow money; (2)
     * builds a balanced 2-line journal entry from the rule's debit/credit accounts;
     * (3) if the rule references a tax rule, asks TaxCalculator for the split and adds
     * a third (or fourth, for reverse charge) line; (4) submits it — JournalEntryService
     * decides auto-post vs approval routing based on the configured threshold, exactly
     * like a manually created journal would.
     */
    @Override
    public JournalEntryDTO postFromEvent(PostingTriggerType triggerEvent, BigDecimal amount, String currency,
                                          String sourceDocType, String sourceDocRef,
                                          Long costCenterId, Long profitCenterId,
                                          Long supplierId, Long customerId) {

        PostingRule rule = postingRuleRepository.findByTriggerEventAndIsActiveTrue(triggerEvent)
                .orElseThrow(() -> new ResourceNotFoundException("No active posting rule configured for trigger event: " + triggerEvent));

        Long effectiveCostCenter = costCenterId != null ? costCenterId : rule.getCostCenterId();
        Long effectiveProfitCenter = profitCenterId != null ? profitCenterId : rule.getProfitCenterId();

        List<JournalLineCreateDTO> lines = new ArrayList<>();

        // `amount` is the NET (pre-tax) value. A plain tax line must be balanced by grossing up
        // the counter side, otherwise debits != credits:
        //   OUTPUT tax (sales):    Dr AR (net+tax) / Cr Revenue (net) / Cr Output tax (tax)
        //   INPUT  tax (purchase): Dr Expense (net) / Dr Input tax (tax) / Cr AP (net+tax)
        // Reverse charge adds its own self-balancing Dr/Cr pair, so the main lines stay at net.
        BigDecimal debitAmount = amount;
        BigDecimal creditAmount = amount;

        if (rule.getTaxRuleCode() != null && !rule.getTaxRuleCode().isBlank()) {
            TaxCalculationResult tax = taxCalculator.calculate(rule.getTaxRuleCode(), amount);
            if (!tax.isReverseCharge()) {
                if (tax.getDirection() == TaxRate.TaxDirection.OUTPUT) {
                    debitAmount = amount.add(tax.getTaxAmount());
                } else if (tax.getDirection() == TaxRate.TaxDirection.INPUT) {
                    creditAmount = amount.add(tax.getTaxAmount());
                }
                lines.add(JournalLineCreateDTO.builder()
                        .accountCode(tax.getTaxAccountCode())
                        .debitAmount(tax.getDirection() == TaxRate.TaxDirection.INPUT ? tax.getTaxAmount() : BigDecimal.ZERO)
                        .creditAmount(tax.getDirection() == TaxRate.TaxDirection.OUTPUT ? tax.getTaxAmount() : BigDecimal.ZERO)
                        .currency(currency).costCenterId(effectiveCostCenter).profitCenterId(effectiveProfitCenter)
                        .description("Tax: " + rule.getTaxRuleCode()).build());
            } else {
                lines.add(JournalLineCreateDTO.builder()
                        .accountCode(tax.getTaxAccountCode()).debitAmount(tax.getTaxAmount())
                        .currency(currency).costCenterId(effectiveCostCenter).profitCenterId(effectiveProfitCenter)
                        .description("Reverse charge input tax: " + rule.getTaxRuleCode()).build());
                lines.add(JournalLineCreateDTO.builder()
                        .accountCode(tax.getReverseChargeCounterAccountCode()).creditAmount(tax.getTaxAmount())
                        .currency(currency).costCenterId(effectiveCostCenter).profitCenterId(effectiveProfitCenter)
                        .description("Reverse charge output tax (self-assessed): " + rule.getTaxRuleCode()).build());
            }
        }

        // Debit side = AR/customer by convention (the two only trigger types that ever
        // carry a counterparty), credit side = AP/supplier — hardcoded rather than a
        // generic PostingRule column, since only VENDOR_INVOICE_APPROVED and
        // CUSTOMER_INVOICE ever pass a non-null supplierId/customerId here.
        JournalLineCreateDTO.JournalLineCreateDTOBuilder debitLine = JournalLineCreateDTO.builder()
                .accountCode(rule.getDebitAccountCode()).debitAmount(debitAmount).currency(currency)
                .costCenterId(effectiveCostCenter).profitCenterId(effectiveProfitCenter)
                .description("Auto-posted: " + triggerEvent);
        // A credit memo REDUCES what the customer owes, so the customer tag goes on the credit (AR) side.
        boolean customerOnCredit = triggerEvent == PostingTriggerType.CUSTOMER_CREDIT_MEMO;
        if (customerId != null && !customerOnCredit) debitLine.customerId(customerId);
        // A debit note REDUCES what we owe the supplier, so the supplier tag belongs on the
        // debit (AP) side for that trigger; for every other trigger it tags the credit side.
        boolean supplierOnDebit = triggerEvent == PostingTriggerType.DEBIT_NOTE_RAISED;
        if (supplierId != null && supplierOnDebit) debitLine.supplierId(supplierId);
        lines.add(debitLine.build());

        JournalLineCreateDTO.JournalLineCreateDTOBuilder creditLine = JournalLineCreateDTO.builder()
                .accountCode(rule.getCreditAccountCode()).creditAmount(creditAmount).currency(currency)
                .costCenterId(effectiveCostCenter).profitCenterId(effectiveProfitCenter)
                .description("Auto-posted: " + triggerEvent);
        if (supplierId != null && !supplierOnDebit) creditLine.supplierId(supplierId);
        if (customerId != null && customerOnCredit) creditLine.customerId(customerId);
        lines.add(creditLine.build());

        JournalEntryCreateDTO entryDto = JournalEntryCreateDTO.builder()
                .postingDate(LocalDate.now())
                .narration("Auto-posted from event " + triggerEvent + " (" + sourceDocRef + ")")
                .sourceDocType(sourceDocType).sourceDocRef(sourceDocRef)
                .costCenterId(effectiveCostCenter).profitCenterId(effectiveProfitCenter)
                .lines(lines).build();

        // Kafka gives at-least-once delivery — a legitimate event can be redelivered
        // and land here twice. When the event carries a sourceDocType/sourceDocRef pair,
        // treat a pre-existing journal for that same pair as this exact event already
        // having been posted, and return it as-is instead of posting a duplicate.
        if (sourceDocType != null && !sourceDocType.isBlank() && sourceDocRef != null && !sourceDocRef.isBlank()) {
            Optional<JournalEntryDTO> existing = journalEntryService.findBySourceDoc(sourceDocType, sourceDocRef);
            if (existing.isPresent()) {
                log.warn("Duplicate posting event for {} {} — journal entry already exists, skipping", sourceDocType, sourceDocRef);
                return existing.get();
            }
        }

        JournalEntryDTO created = journalEntryService.create(entryDto, SYSTEM_USER);
        return journalEntryService.submit(created.getId(), SYSTEM_USER);
    }
}
