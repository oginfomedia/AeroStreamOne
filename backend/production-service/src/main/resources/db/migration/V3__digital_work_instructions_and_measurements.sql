-- Module 1 (Step 1D): Digital Work Instructions, CAD/CNC Links & Nominal +/- Tolerance Capture
ALTER TABLE public.routing_operations
    ALTER COLUMN instructions TYPE TEXT,
    ADD COLUMN IF NOT EXISTS controlled_document_id BIGINT,
    ADD COLUMN IF NOT EXISTS drawing_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS cad_file_ref VARCHAR(255),
    ADD COLUMN IF NOT EXISTS cnc_program_ref VARCHAR(255),
    ADD COLUMN IF NOT EXISTS cnc_program_revision VARCHAR(40);

CREATE TABLE IF NOT EXISTS public.routing_operation_parameters (
    id                   BIGSERIAL PRIMARY KEY,
    routing_operation_id BIGINT NOT NULL REFERENCES public.routing_operations(id) ON DELETE CASCADE,
    sequence_no          INT NOT NULL,
    param_name           VARCHAR(150) NOT NULL,
    nominal_value        NUMERIC(14, 4) NOT NULL,
    tolerance_plus       NUMERIC(14, 4) NOT NULL,
    tolerance_minus      NUMERIC(14, 4) NOT NULL,
    unit                 VARCHAR(30),
    is_critical          BOOLEAN NOT NULL DEFAULT FALSE
);

ALTER TABLE public.production_stage_logs
    ADD COLUMN IF NOT EXISTS instructions_snapshot TEXT,
    ADD COLUMN IF NOT EXISTS controlled_document_id BIGINT,
    ADD COLUMN IF NOT EXISTS drawing_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS cad_file_ref VARCHAR(255),
    ADD COLUMN IF NOT EXISTS cnc_program_ref VARCHAR(255);

CREATE TABLE IF NOT EXISTS public.production_stage_measurements (
    id              BIGSERIAL PRIMARY KEY,
    stage_log_id    BIGINT NOT NULL REFERENCES public.production_stage_logs(id) ON DELETE CASCADE,
    parameter_id    BIGINT,
    sequence_no     INT NOT NULL,
    param_name      VARCHAR(150) NOT NULL,
    nominal_value   NUMERIC(14, 4) NOT NULL,
    tolerance_plus  NUMERIC(14, 4) NOT NULL,
    tolerance_minus NUMERIC(14, 4) NOT NULL,
    unit            VARCHAR(30),
    is_critical     BOOLEAN NOT NULL DEFAULT FALSE,
    actual_value    NUMERIC(14, 4),
    in_tolerance    BOOLEAN,
    gauge_asset_tag VARCHAR(100),
    measured_by     VARCHAR(100),
    measured_at     TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_stage_meas_log ON public.production_stage_measurements(stage_log_id);