-- Module 2 (Step 2C): Life-Limited Parts (LLP), TSN/CSN/TSO/CSO & Component History Cards
ALTER TABLE public.part
    ADD COLUMN IF NOT EXISTS life_limited      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS life_limit_hours  NUMERIC(12, 2),
    ADD COLUMN IF NOT EXISTS life_limit_cycles INTEGER,
    ADD COLUMN IF NOT EXISTS life_limit_days   INTEGER;

ALTER TABLE public.stock_serials
    ADD COLUMN IF NOT EXISTS tsn_hours          NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS csn_cycles         INTEGER        NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS tso_hours          NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS cso_cycles         INTEGER        NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_overhauled_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS back_to_birth_ref  VARCHAR(255),
    ADD COLUMN IF NOT EXISTS installed_on_ref   VARCHAR(100);

CREATE TABLE IF NOT EXISTS public.llp_usage_logs (
    id                 BIGSERIAL PRIMARY KEY,
    stock_serial_id    BIGINT NOT NULL REFERENCES public.stock_serials(id) ON DELETE CASCADE,
    part_id            BIGINT NOT NULL,
    serial_number      VARCHAR(100) NOT NULL,
    event_type         VARCHAR(30)  NOT NULL,
    hours_delta        NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    cycles_delta       INTEGER        NOT NULL DEFAULT 0,
    tsn_after          NUMERIC(12, 2) NOT NULL,
    csn_after          INTEGER        NOT NULL,
    tso_after          NUMERIC(12, 2) NOT NULL,
    cso_after          INTEGER        NOT NULL,
    reference_doc      VARCHAR(255),
    remarks            VARCHAR(1000),
    recorded_by        VARCHAR(100),
    recorded_at        TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_llp_event_type CHECK (event_type IN ('BIRTH', 'USAGE', 'OVERHAUL'))
);

CREATE INDEX IF NOT EXISTS idx_llp_logs_serial
    ON public.llp_usage_logs(stock_serial_id, recorded_at DESC);