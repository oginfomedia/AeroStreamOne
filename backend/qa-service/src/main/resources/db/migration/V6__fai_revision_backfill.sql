-- Module 1 follow-up: auto-queued FAIs used to be saved with no part revision, so the
-- per-revision duplicate check (part_id + part_revision) never saw them. Every part was at
-- revision 'A' before Module 1 (inventory V7 default), so legacy blanks are revision 'A'.
--
-- Only UNSIGNED records are touched: part_revision is part of the FAI signature hash, so
-- changing it on a signed (completed) FAI would make its signature fail verification.
-- Signed legacy FAIs with no revision are treated as revision 'A' by the application instead.
UPDATE public.fai_record
   SET part_revision = 'A'
 WHERE signature_hash IS NULL
   AND (part_revision IS NULL OR TRIM(part_revision) = '');

UPDATE public.fai_record
   SET part_revision = UPPER(TRIM(part_revision))
 WHERE signature_hash IS NULL
   AND part_revision <> UPPER(TRIM(part_revision));
