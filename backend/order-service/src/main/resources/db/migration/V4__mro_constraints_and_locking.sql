ALTER TABLE public.mro_task_cards
    ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;

ALTER TABLE public.mro_labour_logs
    ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;

CREATE UNIQUE INDEX IF NOT EXISTS ux_mro_labour_active_card_user
    ON public.mro_labour_logs(task_card_id, mechanic_username)
    WHERE status = 'ACTIVE';
