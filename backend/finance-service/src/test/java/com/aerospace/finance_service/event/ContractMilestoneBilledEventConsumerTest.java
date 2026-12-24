package com.aerospace.finance_service.event;

import com.aerospace.finance_service.entity.CustomerReference;
import com.aerospace.finance_service.repository.CustomerReferenceRepository;
import com.aerospace.finance_service.service.OrderToCashService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Regression: a milestone event that beats the customer-registered event must still raise the invoice. */
@ExtendWith(MockitoExtension.class)
class ContractMilestoneBilledEventConsumerTest {

    @Mock OrderToCashService orderToCashService;
    @Mock CustomerReferenceRepository customerReferenceRepository;
    @InjectMocks ContractMilestoneBilledEventConsumer consumer;

    @Test
    void unsyncedCustomer_isMirroredFromEvent_thenInvoiceCreated() {
        when(customerReferenceRepository.existsById(7L)).thenReturn(false);
        ContractMilestoneBilledEvent ev = ContractMilestoneBilledEvent.builder().invoiceRef("CINV-1").contractNumber("CTR-1")
                .milestoneCode("MS1").customerId(7L).customerName("Skyline Air").customerCode("CUST-7")
                .amount(new BigDecimal("100")).currency("USD").build();

        consumer.onMilestoneBilled(ev);

        ArgumentCaptor<CustomerReference> ref = ArgumentCaptor.forClass(CustomerReference.class);
        verify(customerReferenceRepository).save(ref.capture());
        assertEquals(7L, ref.getValue().getId());
        assertEquals("Skyline Air", ref.getValue().getCustomerName());
        verify(orderToCashService).createInvoiceFromContractMilestone("CINV-1", "CTR-1", "MS1", null, 7L, new BigDecimal("100"), "USD");
    }

    @Test
    void syncedCustomer_isNotOverwritten() {
        when(customerReferenceRepository.existsById(7L)).thenReturn(true);
        consumer.onMilestoneBilled(ContractMilestoneBilledEvent.builder().invoiceRef("CINV-2").customerId(7L)
                .customerName("X").amount(BigDecimal.ONE).currency("USD").build());
        verify(customerReferenceRepository, never()).save(any());
    }
}
