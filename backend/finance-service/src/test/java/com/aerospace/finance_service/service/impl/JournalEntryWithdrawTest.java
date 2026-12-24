package com.aerospace.finance_service.service.impl;

import com.aerospace.common.approval.ApprovalActionStatus;
import com.aerospace.common.approval.ApprovalEngine;
import com.aerospace.common.approval.ApprovalHistory;
import com.aerospace.common.approval.ApprovalHistoryRepository;
import com.aerospace.finance_service.entity.JournalEntry;
import com.aerospace.finance_service.entity.JournalEntry.JournalStatus;
import com.aerospace.finance_service.repository.JournalEntryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Regression E2E D-09f: a withdrawn journal is REJECTED and its open approval steps are closed. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JournalEntryWithdrawTest {

    @Mock JournalEntryRepository journalEntryRepository;
    @Mock ApprovalEngine approvalEngine;
    @Mock ApprovalHistoryRepository approvalHistoryRepository;
    @InjectMocks JournalEntryServiceImpl service;

    @Test
    void withdraw_pendingJournal_rejectsIt_andClosesApprovalSteps_postedIsRefused() {
        JournalEntry je = JournalEntry.builder().id(7L).journalNumber("JE-7").status(JournalStatus.PENDING_APPROVAL).build();
        ApprovalHistory pendingStep = ApprovalHistory.builder().id(1L).moduleCode("JOURNAL_ENTRY").documentId(7L)
                .approvalLevel(1).status(ApprovalActionStatus.PENDING).build();
        ApprovalHistory waitingStep = ApprovalHistory.builder().id(2L).moduleCode("JOURNAL_ENTRY").documentId(7L)
                .approvalLevel(2).status(ApprovalActionStatus.WAITING).build();
        when(journalEntryRepository.lockById(7L)).thenReturn(Optional.of(je));
        when(journalEntryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(approvalHistoryRepository.findByModuleCodeAndDocumentIdOrderByApprovalLevelAsc("JOURNAL_ENTRY", 7L))
                .thenReturn(List.of(pendingStep, waitingStep));

        service.withdraw(7L, "acct", "Invoice INV-1 cancelled");

        assertEquals(JournalStatus.REJECTED, je.getStatus());
        assertEquals(ApprovalActionStatus.REJECTED, pendingStep.getStatus());
        assertEquals(ApprovalActionStatus.REJECTED, waitingStep.getStatus());
        assertTrue(pendingStep.getRemarks().contains("Invoice INV-1 cancelled"));
        // A withdrawn journal can no longer be approved into the ledger.
        assertThrows(IllegalStateException.class, () -> service.approve(7L, "mgr", java.util.Set.of("MANAGER"), "ok"));
        verify(approvalEngine, never()).approve(any(), any(), any(), any(), any(), any());

        JournalEntry posted = JournalEntry.builder().id(8L).journalNumber("JE-8").status(JournalStatus.POSTED).build();
        when(journalEntryRepository.lockById(8L)).thenReturn(Optional.of(posted));
        assertThrows(IllegalStateException.class, () -> service.withdraw(8L, "acct", "x"));
    }

    /** A journal withdrawn with its cancelled O2C document stays immutable (no edit to revive it). */
    @Test
    void withdrawnO2cJournal_cannotBeEdited() {
        JournalEntry je = JournalEntry.builder().id(9L).journalNumber("JE-9").status(JournalStatus.REJECTED)
                .sourceDocType("CUSTOMER_INVOICE").sourceDocRef("INV-9").build();
        when(journalEntryRepository.findById(9L)).thenReturn(Optional.of(je));
        assertThrows(IllegalStateException.class,
                () -> service.update(9L, new com.aerospace.finance_service.dto.JournalEntryCreateDTO()));
    }
}
