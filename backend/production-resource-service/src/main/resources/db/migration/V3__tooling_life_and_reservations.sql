-- Module 3 (Step 3C): Tooling Life Tracking (Shots, Wear, Regrind) & Advance Reservations
ALTER TABLE public.tooling
    ADD COLUMN IF NOT EXISTS max_shot_limit INTEGER,
    ADD COLUMN IF NOT EXISTS current_shot_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_cumulative_shots INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS regrind_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS max_regrind_limit INTEGER,
    ADD COLUMN IF NOT EXISTS wear_percent INTEGER NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS public.tooling_life_logs (
    id                  BIGSERIAL PRIMARY KEY,
    tooling_id          BIGINT NOT NULL REFERENCES public.tooling(id) ON DELETE CASCADE,
    event_type          VARCHAR(30) NOT NULL,
    shots_added         INTEGER NOT NULL DEFAULT 0,
    shots_after         INTEGER NOT NULL,
    regrind_count_after INTEGER NOT NULL,
    performed_by        VARCHAR(100),
    remarks             VARCHAR(500),
    created_at          TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_tooling_life_logs_tool ON public.tooling_life_logs(tooling_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.tooling_reservations (
    id                  BIGSERIAL PRIMARY KEY,
    tooling_id          BIGINT NOT NULL REFERENCES public.tooling(id) ON DELETE CASCADE,
    reserved_from       TIMESTAMP NOT NULL,
    reserved_to         TIMESTAMP NOT NULL,
    production_order_id BIGINT,
    created_by          VARCHAR(100) NOT NULL,
    status              VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    version             BIGINT,
    created_at          TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_tooling_res_tool ON public.tooling_reservations(tooling_id, status);
