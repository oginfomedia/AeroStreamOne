-- Certificate of Conformance hardening:
--   issued_by_username : login ID of the signer, taken from the JWT (issued_by keeps the display name)
--   signature_version  : 1 = legacy payload (can't be re-verified), 2 = full-record payload
ALTER TABLE public.certificate_of_conformance
    ADD COLUMN IF NOT EXISTS issued_by_username character varying(255),
    ADD COLUMN IF NOT EXISTS signature_version  integer;

-- Every certificate issued before this migration was signed with the v1 payload.
UPDATE public.certificate_of_conformance SET signature_version = 1
 WHERE signature_hash IS NOT NULL AND signature_version IS NULL;
