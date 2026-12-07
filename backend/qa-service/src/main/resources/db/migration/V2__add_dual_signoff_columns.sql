-- AS9100 Dual Sign-Off (Operator Stamp + QA Inspector Stamp)
-- *_name holds the signer's display (full) name; *_username holds their unique login ID,
-- which is what the separation-of-duties check compares (two people can share a name).
ALTER TABLE public.inspection_report
    ADD COLUMN IF NOT EXISTS operator_name character varying(255),
    ADD COLUMN IF NOT EXISTS operator_username character varying(255),
    ADD COLUMN IF NOT EXISTS operator_stamp_code character varying(255),
    ADD COLUMN IF NOT EXISTS operator_signed_at timestamp(6) without time zone,
    ADD COLUMN IF NOT EXISTS inspector_username character varying(255),
    ADD COLUMN IF NOT EXISTS qa_badge_number character varying(255),
    ADD COLUMN IF NOT EXISTS qa_signed_at timestamp(6) without time zone;
