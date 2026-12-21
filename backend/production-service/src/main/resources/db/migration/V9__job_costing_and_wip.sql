-- Module 6 (Step 6C): Job & Program Costing + WIP Valuation
ALTER TABLE public.routing_operations
    ADD COLUMN IF NOT EXISTS standard_labour_rate NUMERIC(10,2),
    ADD COLUMN IF NOT EXISTS standard_overhead_rate NUMERIC(10,2);

ALTER TABLE public.production_orders
    ADD COLUMN IF NOT EXISTS program_code VARCHAR(100),
    ADD COLUMN IF NOT EXISTS contract_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS standard_labour_rate NUMERIC(10,2) NOT NULL DEFAULT 45.00,
    ADD COLUMN IF NOT EXISTS standard_overhead_rate NUMERIC(10,2) NOT NULL DEFAULT 60.00;

ALTER TABLE public.production_stage_logs
    ADD COLUMN IF NOT EXISTS actual_minutes INTEGER,
    ADD COLUMN IF NOT EXISTS labour_cost NUMERIC(14,2),
    ADD COLUMN IF NOT EXISTS overhead_cost NUMERIC(14,2),
    ADD COLUMN IF NOT EXISTS tooling_amortization_cost NUMERIC(14,2);

CREATE INDEX IF NOT EXISTS idx_prod_orders_contract ON public.production_orders(contract_number);
CREATE INDEX IF NOT EXISTS idx_prod_orders_program ON public.production_orders(program_code);
