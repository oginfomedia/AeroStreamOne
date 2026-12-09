-- AS9100 §8.7 — NCR / MRB disposition accountability + CAPA closure signature.

-- 1) NCR: who signed (from JWT), signature hashes, customer concession, MRB second approver
ALTER TABLE public.non_conformance_reports
    ADD COLUMN IF NOT EXISTS dispositioned_username      character varying(255),
    ADD COLUMN IF NOT EXISTS disposition_signature_hash  character varying(64),
    ADD COLUMN IF NOT EXISTS customer_concession_ref     character varying(100),
    ADD COLUMN IF NOT EXISTS mrb_approved_by             character varying(255),
    ADD COLUMN IF NOT EXISTS mrb_approved_by_username    character varying(255),
    ADD COLUMN IF NOT EXISTS mrb_approved_at             timestamp(6) without time zone,
    ADD COLUMN IF NOT EXISTS mrb_approval_signature_hash character varying(64),
    ADD COLUMN IF NOT EXISTS mrb_remarks                 character varying(1000);

-- 2) New enum values: disposition REWORK, status PENDING_MRB_APPROVAL
ALTER TABLE public.non_conformance_reports DROP CONSTRAINT IF EXISTS non_conformance_reports_disposition_type_check;
ALTER TABLE public.non_conformance_reports ADD CONSTRAINT non_conformance_reports_disposition_type_check
    CHECK (disposition_type IN ('RETURN_TO_VENDOR', 'SCRAP', 'USE_AS_IS', 'REWORK'));

ALTER TABLE public.non_conformance_reports DROP CONSTRAINT IF EXISTS non_conformance_reports_status_check;
ALTER TABLE public.non_conformance_reports ADD CONSTRAINT non_conformance_reports_status_check
    CHECK (status IN ('OPEN', 'PENDING_MRB_APPROVAL', 'DISPOSITIONED'));

-- 3) CAPA closure: closer's login id + closure signature hash
ALTER TABLE public.capa_records
    ADD COLUMN IF NOT EXISTS verified_by_username   character varying(255),
    ADD COLUMN IF NOT EXISTS closure_signature_hash character varying(64);