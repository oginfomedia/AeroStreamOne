-- Module 1 (Step 1D follow-up): snapshot the CNC program revision onto each stage log,
-- so the eDHR / traveler records exactly which program revision cut the part.
ALTER TABLE public.production_stage_logs
    ADD COLUMN IF NOT EXISTS cnc_program_revision VARCHAR(40);
