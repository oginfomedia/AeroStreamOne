package com.aerospace.finance_service.event;

import com.aerospace.finance_service.entity.PostingTriggerType;
import com.aerospace.finance_service.service.PostingEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Nets supplier debit notes (return-to-vendor after an NCR) against Accounts Payable.
 * Previously a debit note lived only in procurement-service, so the AP ledger and aging
 * still showed the full invoice as owed. Configure a posting rule for DEBIT_NOTE_RAISED:
 *   Dr Accounts Payable (supplier-tagged) / Cr Purchase Returns (or Inventory).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DebitNoteEventConsumer {

    private final PostingEngine postingEngine;

    @KafkaListener(topics = "debit-note-raised", groupId = "finance-service")
    public void onDebitNoteRaised(DebitNoteRaisedEvent event) {
        if (event.getAmount() == null || event.getAmount().signum() <= 0) {
            log.warn("DebitNoteRaisedEvent {} has no positive amount — skipping AP netting", event.getDebitNoteNumber());
            return;
        }
        try {
            postingEngine.postFromEvent(PostingTriggerType.DEBIT_NOTE_RAISED,
                    event.getAmount(), event.getCurrency(), "DEBIT_NOTE", event.getDebitNoteNumber(),
                    null, null, event.getSupplierId(), null);
        } catch (Exception ex) {
            log.error("Failed to post AP netting for debit note {}: {}", event.getDebitNoteNumber(), ex.getMessage(), ex);
        }
    }
}
