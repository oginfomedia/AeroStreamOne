package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.client.EcnCrossServiceClient;
import com.aerospace.inventory_service.dto.EcnCreateRequestDTO;
import com.aerospace.inventory_service.entity.EcnStatus;
import com.aerospace.inventory_service.entity.EngineeringChangeOrder;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.repository.*;
import com.aerospace.inventory_service.security.Signer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EcnServiceImplRulesTest {

    @Mock private EngineeringChangeOrderRepository ecoRepository;
    @Mock private PartRepository partRepository;
    @Mock private StockBalanceRepository stockBalanceRepository;
    @Mock private BomLineRepository bomLineRepository;
    @Mock private BomHeaderRepository bomHeaderRepository;
    @Mock private DocumentSequenceService sequenceService;
    @Mock private EcnCrossServiceClient crossServiceClient;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private EcnServiceImpl service;

    private static final Signer PE1 = new Signer("pe1", "PE One", Set.of("PRODUCTION_ENGINEER"));
    private static final Signer PE2 = new Signer("pe2", "PE Two", Set.of("PRODUCTION_ENGINEER"));
    private static final Signer MGR = new Signer("mgr1", "Manager", Set.of("MANAGER"));

    private static Part part(String rev) {
        Part p = new Part();
        p.setId(1L);
        p.setSkuCode("TST-ASSY-01");
        p.setName("Bracket Assembly");
        p.setRevision(rev);
        return p;
    }

    private static EcnCreateRequestDTO request(String proposedRev) {
        EcnCreateRequestDTO r = new EcnCreateRequestDTO();
        r.setPartId(1L);
        r.setProposedRevision(proposedRev);
        r.setChangeReason("Hole pattern changed");
        return r;
    }

    @Test
    void createEco_sameRevision_isRejected() {
        when(partRepository.findById(1L)).thenReturn(Optional.of(part("A")));
        assertThrows(IllegalArgumentException.class, () -> service.createEco(request("a"), PE1));
        verify(ecoRepository, never()).save(any());
    }

    @Test
    void createEco_whileAnotherEcoIsOpen_isRejected() {
        when(partRepository.findById(1L)).thenReturn(Optional.of(part("A")));
        when(ecoRepository.existsByPartIdAndStatusIn(eq(1L), anyList())).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> service.createEco(request("B"), PE1));
        verify(ecoRepository, never()).save(any());
    }

    @Test
    void cutOver_staleEco_isRejected_andPartUntouched() {
        EngineeringChangeOrder eco = EngineeringChangeOrder.builder().id(9L).ecoNumber("ECO-9").partId(1L)
                .currentRevision("A").proposedRevision("B").status(EcnStatus.APPROVED).build();
        Part live = part("B"); // someone already moved the part to B
        when(ecoRepository.findById(9L)).thenReturn(Optional.of(eco));
        when(partRepository.findById(1L)).thenReturn(Optional.of(live));

        assertThrows(IllegalStateException.class, () -> service.cutOver(9L, MGR));
        verify(partRepository, never()).save(any());
        verifyNoInteractions(crossServiceClient);
    }

    @Test
    void cancel_byUnrelatedEngineer_isRejected_butCreatorMayCancel() {
        EngineeringChangeOrder eco = EngineeringChangeOrder.builder().id(9L).ecoNumber("ECO-9").partId(1L)
                .currentRevision("A").proposedRevision("B").status(EcnStatus.DRAFT).createdBy("pe1").build();
        when(ecoRepository.findById(9L)).thenReturn(Optional.of(eco));

        assertThrows(IllegalStateException.class, () -> service.cancel(9L, null, PE2));

        when(ecoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertEquals("CANCELLED", service.cancel(9L, null, PE1).getStatus());
    }
}
