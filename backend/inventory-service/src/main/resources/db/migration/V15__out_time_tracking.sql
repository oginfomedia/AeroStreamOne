-- Module 2 (Step 2D): Out-Time Tracking for Prepregs, Adhesives & Sealants
ALTER TABLE public.part
    ADD COLUMN IF NOT EXISTS out_time_tracked      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS max_out_time_minutes  INTEGER,
    ADD COLUMN IF NOT EXISTS storage_temp_range    VARCHAR(100);

CREATE TABLE IF NOT EXISTS public.batch_out_times (
    id                      BIGSERIAL PRIMARY KEY,
    part_id                 BIGINT NOT NULL REFERENCES public.part(id) ON DELETE CASCADE,
    batch_number            VARCHAR(100) NOT NULL,
    out_time_state          VARCHAR(30)  NOT NULL DEFAULT 'IN_FREEZER',
    last_checked_out_at     TIMESTAMP,
    accumulated_out_minutes INTEGER      NOT NULL DEFAULT 0,
    extended_out_minutes    INTEGER      NOT NULL DEFAULT 0,
    retested_by             VARCHAR(100),
    retest_cert_ref         VARCHAR(255),
    created_at              TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT uk_batch_out_time_part_batch UNIQUE (part_id, batch_number),
    CONSTRAINT chk_out_time_state CHECK (out_time_state IN (
        'IN_FREEZER', 'THAWED_OUT', 'EXPIRED_OUT_TIME'
    ))
);

CREATE TABLE IF NOT EXISTS public.out_time_logs (
    id                      BIGSERIAL PRIMARY KEY,
    batch_out_time_id       BIGINT NOT NULL REFERENCES public.batch_out_times(id) ON DELETE CASCADE,
    part_id                 BIGINT NOT NULL,
    batch_number            VARCHAR(100) NOT NULL,
    action_type             VARCHAR(30)  NOT NULL,
    minutes_delta           INTEGER      NOT NULL DEFAULT 0,
    total_after_minutes     INTEGER      NOT NULL,
    remaining_after_minutes INTEGER      NOT NULL,
    purpose_or_ref          VARCHAR(255),
    remarks                 VARCHAR(1000),
    actor_username          VARCHAR(100),
    recorded_at             TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT chk_out_time_action CHECK (action_type IN (
        'RECEIPT_FROZEN', 'CHECK_OUT', 'CHECK_IN', 'RETEST_EXTENSION'
    ))
);

CREATE INDEX IF NOT EXISTS idx_out_time_logs_batch
    ON public.out_time_logs(batch_out_time_id, recorded_at DESC);