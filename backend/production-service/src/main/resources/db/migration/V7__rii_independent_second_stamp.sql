-- Module 3 (Step 3B): Required Inspection Item (RII) Independent Second Stamp
ALTER TABLE public.routing_operations
    ADD COLUMN IF NOT EXISTS rii_required BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE public.production_stage_logs
    ADD COLUMN IF NOT EXISTS rii_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS rii_inspector_username VARCHAR(100),
    ADD COLUMN IF NOT EXISTS rii_inspector_full_name VARCHAR(150),
    ADD COLUMN IF NOT EXISTS rii_inspector_badge VARCHAR(64),
    ADD COLUMN IF NOT EXISTS rii_stamped_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS rii_remarks VARCHAR(255);