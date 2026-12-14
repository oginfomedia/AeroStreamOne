-- Make-or-buy classification on the item master. Only BUY / MAKE_OR_BUY items may be
-- raised on a Purchase Requisition or Purchase Order.
ALTER TABLE public.part
    ADD COLUMN IF NOT EXISTS procurement_type varchar(20) NOT NULL DEFAULT 'BUY';

ALTER TABLE public.part
    DROP CONSTRAINT IF EXISTS part_procurement_type_check;
ALTER TABLE public.part
    ADD CONSTRAINT part_procurement_type_check
        CHECK (procurement_type IN ('BUY', 'MAKE', 'MAKE_OR_BUY'));

-- Existing items typed as finished goods are made in-house, not bought.
UPDATE public.part
SET procurement_type = 'MAKE'
WHERE upper(replace(replace(trim(coalesce(part_type, '')), ' ', '_'), '-', '_'))
      IN ('FINISHED_GOOD', 'FINISHED_GOODS', 'FG');
