-- Module 6 (Step 6C): Aerospace Contracts, CLINs, Milestone Billing & Earned Value Management (EVM)
CREATE TABLE IF NOT EXISTS program_contracts (
    id                    BIGSERIAL PRIMARY KEY,
    contract_number       VARCHAR(100) NOT NULL UNIQUE,
    program_code          VARCHAR(100) NOT NULL,
    title                 VARCHAR(255) NOT NULL,
    customer_id           BIGINT NOT NULL,
    customer_name         VARCHAR(255),
    contract_type         VARCHAR(40) NOT NULL,
    currency              VARCHAR(10) NOT NULL DEFAULT 'USD',
    total_contract_value  NUMERIC(15,2) NOT NULL DEFAULT 0,
    budget_at_completion  NUMERIC(15,2) NOT NULL DEFAULT 0,
    actual_cost_incurred  NUMERIC(15,2) NOT NULL DEFAULT 0,
    start_date            DATE NOT NULL,
    end_date              DATE NOT NULL,
    status                VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    notes                 VARCHAR(1000),
    created_by            VARCHAR(100),
    created_at            TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS contract_clins (
    id               BIGSERIAL PRIMARY KEY,
    contract_id      BIGINT NOT NULL REFERENCES program_contracts(id) ON DELETE CASCADE,
    clin_number      VARCHAR(40) NOT NULL,
    description      VARCHAR(255) NOT NULL,
    part_number      VARCHAR(100),
    clin_type        VARCHAR(40) NOT NULL DEFAULT 'FFP',
    quantity         INTEGER NOT NULL DEFAULT 1,
    unit_price       NUMERIC(14,2) NOT NULL DEFAULT 0,
    total_value      NUMERIC(15,2) NOT NULL DEFAULT 0,
    planned_due_date DATE,
    percent_complete NUMERIC(5,2) NOT NULL DEFAULT 0,
    status           VARCHAR(30) NOT NULL DEFAULT 'OPEN'
);

CREATE TABLE IF NOT EXISTS contract_milestones (
    id              BIGSERIAL PRIMARY KEY,
    contract_id     BIGINT NOT NULL REFERENCES program_contracts(id) ON DELETE CASCADE,
    milestone_code  VARCHAR(50) NOT NULL,
    description     VARCHAR(255) NOT NULL,
    billing_percent NUMERIC(5,2) NOT NULL DEFAULT 0,
    amount          NUMERIC(15,2) NOT NULL DEFAULT 0,
    due_date        DATE,
    status          VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    invoice_ref     VARCHAR(100),
    billed_by       VARCHAR(100),
    billed_at       TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_contract_clins_contract ON contract_clins(contract_id);
CREATE INDEX IF NOT EXISTS idx_contract_milestones_contract ON contract_milestones(contract_id);
