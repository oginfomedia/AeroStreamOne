-- Module 6 (Step 6D): Order-to-Cash (Customer Invoices, Cash Receipts, Credit Memos & Open-Item AR/AP Clearing)
CREATE TABLE IF NOT EXISTS customer_invoices (
    id                 BIGSERIAL PRIMARY KEY,
    tenant_id          VARCHAR(50),
    invoice_number     VARCHAR(40) NOT NULL UNIQUE,
    customer_id        BIGINT NOT NULL REFERENCES customer_references(id),
    customer_name      VARCHAR(200),
    sales_order_number VARCHAR(50),
    dispatch_number    VARCHAR(50),
    contract_number    VARCHAR(100),
    invoice_date       DATE NOT NULL,
    due_date           DATE NOT NULL,
    currency           VARCHAR(3) NOT NULL DEFAULT 'INR',
    subtotal_amount    NUMERIC(18,2) NOT NULL DEFAULT 0,
    tax_amount         NUMERIC(18,2) NOT NULL DEFAULT 0,
    total_amount       NUMERIC(18,2) NOT NULL DEFAULT 0,
    paid_amount        NUMERIC(18,2) NOT NULL DEFAULT 0,
    open_balance       NUMERIC(18,2) NOT NULL DEFAULT 0,
    status             VARCHAR(30) NOT NULL DEFAULT 'POSTED',
    journal_entry_ref  VARCHAR(30),
    remarks            VARCHAR(500),
    created_by         VARCHAR(100) NOT NULL,
    created_at         TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS customer_invoice_lines (
    id          BIGSERIAL PRIMARY KEY,
    invoice_id  BIGINT NOT NULL REFERENCES customer_invoices(id) ON DELETE CASCADE,
    description VARCHAR(255) NOT NULL,
    part_number VARCHAR(100),
    quantity    INTEGER NOT NULL DEFAULT 1,
    unit_price  NUMERIC(18,2) NOT NULL DEFAULT 0,
    tax_percent NUMERIC(6,2) NOT NULL DEFAULT 0,
    line_total  NUMERIC(18,2) NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS cash_receipts (
    id                 BIGSERIAL PRIMARY KEY,
    tenant_id          VARCHAR(50),
    receipt_number     VARCHAR(30) NOT NULL UNIQUE,
    customer_id        BIGINT NOT NULL REFERENCES customer_references(id),
    customer_name      VARCHAR(200),
    invoice_number     VARCHAR(50),
    receipt_date       DATE NOT NULL,
    amount             NUMERIC(18,2) NOT NULL,
    unallocated_amount NUMERIC(18,2) NOT NULL,
    currency           VARCHAR(3) NOT NULL DEFAULT 'INR',
    payment_method     VARCHAR(20) NOT NULL,
    reference_no       VARCHAR(100),
    status             VARCHAR(20) NOT NULL DEFAULT 'POSTED',
    journal_entry_ref  VARCHAR(30),
    remarks            VARCHAR(500),
    created_by         VARCHAR(100) NOT NULL,
    created_at         TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS customer_credit_memos (
    id                 BIGSERIAL PRIMARY KEY,
    tenant_id          VARCHAR(50),
    credit_memo_number VARCHAR(40) NOT NULL UNIQUE,
    customer_id        BIGINT NOT NULL REFERENCES customer_references(id),
    customer_name      VARCHAR(200),
    invoice_number     VARCHAR(50),
    rma_number         VARCHAR(50),
    order_number       VARCHAR(50),
    memo_date          DATE NOT NULL,
    amount             NUMERIC(18,2) NOT NULL,
    remaining_amount   NUMERIC(18,2) NOT NULL,
    currency           VARCHAR(3) NOT NULL DEFAULT 'INR',
    reason             VARCHAR(500),
    status             VARCHAR(20) NOT NULL DEFAULT 'POSTED',
    journal_entry_ref  VARCHAR(30),
    created_by         VARCHAR(100) NOT NULL,
    created_at         TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS open_item_clearings (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         VARCHAR(50),
    clearing_number   VARCHAR(30) NOT NULL UNIQUE,
    ledger_type       VARCHAR(10) NOT NULL,
    counterparty_ref  VARCHAR(60) NOT NULL,
    counterparty_name VARCHAR(200),
    invoice_ref       VARCHAR(60) NOT NULL,
    settlement_ref    VARCHAR(60) NOT NULL,
    settlement_type   VARCHAR(30) NOT NULL,
    cleared_amount    NUMERIC(18,2) NOT NULL,
    currency          VARCHAR(3) NOT NULL,
    cleared_date      DATE NOT NULL,
    remarks           VARCHAR(500),
    cleared_by        VARCHAR(100) NOT NULL,
    created_at        TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_cust_inv_customer ON customer_invoices(customer_id);
CREATE INDEX IF NOT EXISTS idx_cust_inv_status ON customer_invoices(status);
CREATE INDEX IF NOT EXISTS idx_cash_rcpt_customer ON cash_receipts(customer_id);
CREATE INDEX IF NOT EXISTS idx_cust_cm_customer ON customer_credit_memos(customer_id);
CREATE INDEX IF NOT EXISTS idx_clearing_ledger ON open_item_clearings(ledger_type, counterparty_ref);
