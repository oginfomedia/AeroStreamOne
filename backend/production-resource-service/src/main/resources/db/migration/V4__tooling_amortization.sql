-- Module 6 (Step 6C): Tooling Amortisation (purchase cost & amortisation unit divisor)
ALTER TABLE public.tooling
    ADD COLUMN IF NOT EXISTS purchase_cost NUMERIC(14,2),
    ADD COLUMN IF NOT EXISTS amortization_units INTEGER;
