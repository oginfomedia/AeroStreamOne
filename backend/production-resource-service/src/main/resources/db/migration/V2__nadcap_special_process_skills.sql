-- Module 3 (Step 3A): NADCAP Special Process qualification flags on skills
ALTER TABLE public.skills
    ADD COLUMN IF NOT EXISTS nadcap_accredited BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS nadcap_process_code VARCHAR(40);
