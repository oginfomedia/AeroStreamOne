-- AS9100 §8.7 follow-up to V3:
--   * MRB must be one QA signer + one Engineering/Manager signer -> store each signer's roles
--   * signature_version: 1 = legacy record (signer name was typed in, no hash, cannot be verified)
--                        2 = signer taken from the JWT, SHA-256 signature stored

ALTER TABLE public.non_conformance_reports
    ADD COLUMN IF NOT EXISTS dispositioned_by_roles character varying(255),
    ADD COLUMN IF NOT EXISTS mrb_approved_by_roles  character varying(255),
    ADD COLUMN IF NOT EXISTS signature_version      integer;

ALTER TABLE public.capa_records
    ADD COLUMN IF NOT EXISTS signature_version integer;

-- Already signed under V3 (hash present) -> v2, still verifiable.
UPDATE public.non_conformance_reports SET signature_version = 2
 WHERE disposition_signature_hash IS NOT NULL AND signature_version IS NULL;
UPDATE public.capa_records SET signature_version = 2
 WHERE closure_signature_hash IS NOT NULL AND signature_version IS NULL;

-- Dispositioned / closed before JWT signing -> v1 legacy: the typed name is kept as-is,
-- but the record is flagged so nobody mistakes it for a verified signature.
UPDATE public.non_conformance_reports SET signature_version = 1
 WHERE status = 'DISPOSITIONED' AND disposition_signature_hash IS NULL AND signature_version IS NULL;
UPDATE public.capa_records SET signature_version = 1
 WHERE status = 'CLOSED' AND closure_signature_hash IS NULL AND signature_version IS NULL;
