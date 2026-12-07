-- Step 1: Add Aerospace Approved Supplier List (ASL) compliance fields
ALTER TABLE public.suppliers
    ADD COLUMN IF NOT EXISTS cage_code character varying(255),
    ADD COLUMN IF NOT EXISTS iso9001_status character varying(255),
    ADD COLUMN IF NOT EXISTS iso9001_expiry_date date;
