package com.aerospace.finance_service.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// Local mirror of sales-service's CustomerCreditMemoEvent (topic customer-credit-memo-created).
@Data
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
