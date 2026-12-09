ALTER TABLE public.stock_balance
    ADD COLUMN IF NOT EXISTS manufactured_at timestamp(6) without time zone;

ALTER TABLE public.material_receipt_items
    ADD COLUMN IF NOT EXISTS manufactured_at timestamp(6) without time zone;

ALTER TABLE public.material_issue_record_lines
    ADD COLUMN IF NOT EXISTS manufactured_at timestamp(6) without time zone;