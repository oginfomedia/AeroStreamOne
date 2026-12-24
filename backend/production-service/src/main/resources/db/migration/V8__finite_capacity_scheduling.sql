-- Step 6B: Finite-Capacity Scheduling & Work-Centre Gantt Chart fields on stage logs
ALTER TABLE production_stage_logs
    ADD COLUMN IF NOT EXISTS scheduled_start timestamp(6) without time zone,
    ADD COLUMN IF NOT EXISTS scheduled_end timestamp(6) without time zone,
    ADD COLUMN IF NOT EXISTS scheduled_machine_id bigint,
    ADD COLUMN IF NOT EXISTS scheduled_machine_code character varying(100),
    ADD COLUMN IF NOT EXISTS duration_minutes integer,
    ADD COLUMN IF NOT EXISTS machine_reservation_id bigint;

CREATE INDEX IF NOT EXISTS idx_stage_log_schedule_machine
    ON production_stage_logs (scheduled_machine_id, scheduled_start, scheduled_end);
