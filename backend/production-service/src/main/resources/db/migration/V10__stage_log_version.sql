ALTER TABLE production_stage_logs
    ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;
