-- Step 3: AS9102 Forms 1, 2, and 3 fields
ALTER TABLE public.fai_record
    ADD COLUMN IF NOT EXISTS drawing_number character varying(255),
    ADD COLUMN IF NOT EXISTS parent_assembly_part_no character varying(255),
    ADD COLUMN IF NOT EXISTS fai_type character varying(50),
    ADD COLUMN IF NOT EXISTS raw_material_spec character varying(255),
    ADD COLUMN IF NOT EXISTS special_process_ref character varying(500),
    ADD COLUMN IF NOT EXISTS functional_test_ref character varying(255),
    ADD COLUMN IF NOT EXISTS inspector_username       character varying(255),
    ADD COLUMN IF NOT EXISTS po_number                character varying(100),
    ADD COLUMN IF NOT EXISTS fai_reason               character varying(50),
    ADD COLUMN IF NOT EXISTS special_process_cert_ref character varying(500),
    ADD COLUMN IF NOT EXISTS signature_version        integer;

-- Every record completed before this migration was signed with the v1 payload.
UPDATE public.fai_record SET signature_version = 1
 WHERE signature_hash IS NOT NULL AND signature_version IS NULL;

ALTER TABLE public.fai_characteristic
    ADD COLUMN IF NOT EXISTS balloon_location character varying(100),
    ADD COLUMN IF NOT EXISTS cmm_tool_used character varying(255),
    ALTER COLUMN remarks TYPE character varying(1000);