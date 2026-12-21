-- Module 3 (Step 3A): Special Processes & NADCAP Run Logs
ALTER TABLE public.routing_operations
    DROP CONSTRAINT IF EXISTS routing_operations_operation_type_check,
    ADD CONSTRAINT routing_operations_operation_type_check
        CHECK (operation_type IN ('PRODUCTION', 'SPECIAL_PROCESS', 'QA_INSPECTION'));

ALTER TABLE public.routing_operations
    ADD COLUMN IF NOT EXISTS special_process_type VARCHAR(50),
    ADD COLUMN IF NOT EXISTS acceptance_spec VARCHAR(120),
    ADD COLUMN IF NOT EXISTS witness_coupon_required BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE public.production_stage_logs
    DROP CONSTRAINT IF EXISTS production_stage_logs_operation_type_check,
    ADD CONSTRAINT production_stage_logs_operation_type_check
        CHECK (operation_type IN ('PRODUCTION', 'SPECIAL_PROCESS', 'QA_INSPECTION'));

ALTER TABLE public.production_stage_logs
    ADD COLUMN IF NOT EXISTS special_process_type VARCHAR(50),
    ADD COLUMN IF NOT EXISTS acceptance_spec VARCHAR(120),
    ADD COLUMN IF NOT EXISTS witness_coupon_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS run_batch_ref VARCHAR(120),
    ADD COLUMN IF NOT EXISTS temperature_c NUMERIC(10, 2),
    ADD COLUMN IF NOT EXISTS pressure_bar NUMERIC(10, 3),
    ADD COLUMN IF NOT EXISTS soak_duration_minutes INTEGER,
    ADD COLUMN IF NOT EXISTS ndt_method VARCHAR(100),
    ADD COLUMN IF NOT EXISTS witness_coupon_ref VARCHAR(120),
    ADD COLUMN IF NOT EXISTS witness_coupon_result VARCHAR(20),
    ADD COLUMN IF NOT EXISTS nadcap_cert_snapshot VARCHAR(150);
