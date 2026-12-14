-- RMA REPLACE: units owed to the customer as a free-of-charge replacement. Dispatch ships
-- them through the normal allocate/pick/pack/ship flow but does not bill them again.
ALTER TABLE sales_order_lines ADD COLUMN IF NOT EXISTS replacement_qty_pending integer DEFAULT 0;
UPDATE sales_order_lines SET replacement_qty_pending = 0 WHERE replacement_qty_pending IS NULL;

-- RMA CREDIT_RECOMMENDED: the credit memo raised for the customer (posted to finance AR).
ALTER TABLE return_authorizations ADD COLUMN IF NOT EXISTS credit_memo_number varchar(100);
ALTER TABLE return_authorizations ADD COLUMN IF NOT EXISTS credit_amount numeric(15,2);
