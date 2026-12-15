-- Module 1 (Step 1A): Engineering Revision, Drawing & Effectivity on Item Master
ALTER TABLE public.part
    ADD COLUMN IF NOT EXISTS revision varchar(20) NOT NULL DEFAULT 'A',
    ADD COLUMN IF NOT EXISTS drawing_number varchar(100),
    ADD COLUMN IF NOT EXISTS specification varchar(255),
    ADD COLUMN IF NOT EXISTS effectivity_from_date date,
    ADD COLUMN IF NOT EXISTS effectivity_serial_from varchar(100),
    ADD COLUMN IF NOT EXISTS effectivity_serial_to varchar(100);
