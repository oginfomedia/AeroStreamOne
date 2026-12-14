package com.aerospace.sales_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// Raised when an RMA is dispositioned CREDIT_RECOMMENDED. Consumed by finance-service.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerCreditMemoEvent {
    private String creditMemoNumber;
    private String rmaNumber;
    private String orderNumber;
    private Long customerId;
    private BigDecimal amount;
    private String currency;
}
