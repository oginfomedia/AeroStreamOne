-- Module 2 (Step 2B): Carry raw-material Heat/Lot snapshot onto Material Issue lines
ALTER TABLE public.material_issue_record_lines
    ADD COLUMN IF NOT EXISTS heat_lot_number VARCHAR(255);
