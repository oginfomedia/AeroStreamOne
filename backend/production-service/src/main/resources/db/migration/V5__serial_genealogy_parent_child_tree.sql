-- Module 2 (Step 2B): Parent Serial -> Child Serials -> Raw-Material Heat/Lot Genealogy
ALTER TABLE public.production_materials
    ADD COLUMN IF NOT EXISTS serial_numbers  VARCHAR(2000),
    ADD COLUMN IF NOT EXISTS heat_lot_number VARCHAR(255);

CREATE TABLE IF NOT EXISTS public.serial_genealogy_links (
    id                      BIGSERIAL PRIMARY KEY,
    production_order_id     BIGINT NOT NULL REFERENCES public.production_orders(id) ON DELETE CASCADE,
    parent_serial_number    VARCHAR(100) NOT NULL,
    parent_part_id          BIGINT,
    parent_part_number      VARCHAR(100),
    child_material_id       BIGINT REFERENCES public.production_materials(id) ON DELETE SET NULL,
    child_part_id           BIGINT,
    child_part_number       VARCHAR(100),
    child_part_name         VARCHAR(255),
    child_serial_number     VARCHAR(100),
    child_batch_number      VARCHAR(100),
    heat_lot_number         VARCHAR(100),
    material_issue_number   VARCHAR(100),
    quantity_used           INTEGER NOT NULL DEFAULT 1,
    linked_by               VARCHAR(100),
    linked_at               TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_genealogy_parent_sn
    ON public.serial_genealogy_links(parent_serial_number);
CREATE INDEX IF NOT EXISTS idx_genealogy_child_sn
    ON public.serial_genealogy_links(child_serial_number);
CREATE INDEX IF NOT EXISTS idx_genealogy_order
    ON public.serial_genealogy_links(production_order_id);
