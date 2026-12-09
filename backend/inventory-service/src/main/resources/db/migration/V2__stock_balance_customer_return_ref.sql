-- Marks a PENDING_QA batch that came back from a customer (sales-service RMA).
-- Only these batches may be released through the plain /qa-decision endpoint;
-- every other receipt must be approved in QA Inspection with operator + QA sign-off.
ALTER TABLE public.stock_balance
    ADD COLUMN IF NOT EXISTS customer_return_ref character varying(100);
