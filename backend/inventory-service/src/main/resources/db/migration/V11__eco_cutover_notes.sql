-- Module 1 follow-up: keep the notes produced at ECO cut-over (e.g. why the automatic Delta FAI
-- could not be opened) instead of discarding them, so users can see and act on them.
ALTER TABLE public.engineering_change_orders
    ADD COLUMN IF NOT EXISTS cutover_notes VARCHAR(1000);
