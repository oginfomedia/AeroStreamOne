-- Module 2 (Step 2A): Serial-Level Tracking in Stock, GRN Receipts & Material Issues
CREATE TABLE IF NOT EXISTS public.stock_serials (
    id                          BIGSERIAL PRIMARY KEY,
    part_id                     BIGINT NOT NULL REFERENCES public.part(id) ON DELETE CASCADE,
    serial_number               VARCHAR(100) NOT NULL,
    batch_number                VARCHAR(100) NOT NULL,
    heat_lot_number             VARCHAR(100),
    status                      VARCHAR(30) NOT NULL DEFAULT 'PENDING_QA',
    location                    VARCHAR(100),
    po_number                   VARCHAR(100),
    grn_number                  VARCHAR(100),
    source_production_order_ref VARCHAR(100),
    manufactured_at             TIMESTAMP,
    expiry_date                 TIMESTAMP,
    issue_record_id             BIGINT,
    issued_to_order_ref         VARCHAR(100),
    issued_at                   TIMESTAMP,
    created_at                  TIMESTAMP NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uk_stock_serial_part_sn UNIQUE (part_id, serial_number),
    CONSTRAINT chk_stock_serial_status CHECK (status IN (
        'PENDING_QA', 'APPROVED', 'RESERVED', 'ISSUED', 'REJECTED', 'SCRAPPED'
    ))
);

CREATE INDEX IF NOT EXISTS idx_stock_serials_part_status
    ON public.stock_serials(part_id, status);
CREATE INDEX IF NOT EXISTS idx_stock_serials_part_batch
    ON public.stock_serials(part_id, batch_number);
CREATE INDEX IF NOT EXISTS idx_stock_serials_sn
    ON public.stock_serials(serial_number);

ALTER TABLE public.material_receipt_items
    ADD COLUMN IF NOT EXISTS heat_lot_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS serial_numbers  VARCHAR(2000);

ALTER TABLE public.material_issue_record_lines
    ADD COLUMN IF NOT EXISTS serial_numbers  VARCHAR(2000);