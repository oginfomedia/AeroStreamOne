-- Module 4 (Step 4B): Release Certificates (FAA 8130-3 / EASA Form 1), Labour Clock-In/Out & MRO Commercial
CREATE TABLE IF NOT EXISTS public.mro_labour_logs (
    id                  BIGSERIAL PRIMARY KEY,
    task_card_id        BIGINT NOT NULL REFERENCES public.mro_task_cards(id) ON DELETE CASCADE,
    mechanic_username   VARCHAR(100) NOT NULL,
    mechanic_licence_no VARCHAR(80),
    clock_in_at         TIMESTAMP NOT NULL,
    clock_out_at        TIMESTAMP,
    minutes_logged      INTEGER NOT NULL DEFAULT 0,
    hourly_rate         NUMERIC(10,2) NOT NULL DEFAULT 85.00,
    labour_cost         NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    work_notes          VARCHAR(500),
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
);

CREATE TABLE IF NOT EXISTS public.mro_release_certificates (
    id                    BIGSERIAL PRIMARY KEY,
    certificate_number    VARCHAR(40) NOT NULL UNIQUE,
    form_type             VARCHAR(20) NOT NULL,
    aircraft_id           BIGINT NOT NULL REFERENCES public.mro_aircraft(id) ON DELETE CASCADE,
    tail_number           VARCHAR(40) NOT NULL,
    aircraft_type         VARCHAR(100) NOT NULL,
    work_order_id         BIGINT,
    task_card_id          BIGINT,
    part_description      VARCHAR(255) NOT NULL,
    part_number           VARCHAR(100) NOT NULL,
    serial_or_batch       VARCHAR(100),
    quantity              INTEGER NOT NULL DEFAULT 1,
    work_status           VARCHAR(30) NOT NULL DEFAULT 'INSPECTED',
    remarks               VARCHAR(1000),
    certifying_licence_no VARCHAR(80) NOT NULL,
    certifying_staff_name VARCHAR(150) NOT NULL,
    certifying_authority  VARCHAR(40) NOT NULL,
    certifying_category   VARCHAR(40) NOT NULL,
    signature_hash        VARCHAR(128) NOT NULL,
    issued_at             TIMESTAMP NOT NULL DEFAULT NOW(),
    issued_by             VARCHAR(100) NOT NULL,
    status                VARCHAR(20) NOT NULL DEFAULT 'ISSUED'
);

CREATE TABLE IF NOT EXISTS public.mro_quotes (
    id                      BIGSERIAL PRIMARY KEY,
    quote_number            VARCHAR(40) NOT NULL UNIQUE,
    aircraft_id             BIGINT NOT NULL REFERENCES public.mro_aircraft(id) ON DELETE CASCADE,
    customer_name           VARCHAR(200) NOT NULL,
    quote_type              VARCHAR(30) NOT NULL,
    estimated_labour_hours  NUMERIC(10,2) NOT NULL DEFAULT 0,
    labour_rate             NUMERIC(10,2) NOT NULL DEFAULT 95.00,
    estimated_material_cost NUMERIC(14,2) NOT NULL DEFAULT 0,
    flat_rate_amount        NUMERIC(14,2),
    nte_cap_amount          NUMERIC(14,2),
    quoted_total            NUMERIC(14,2) NOT NULL DEFAULT 0,
    status                  VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    approved_by             VARCHAR(100),
    approved_at             TIMESTAMP,
    notes                   VARCHAR(500),
    created_by              VARCHAR(100),
    created_at              TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.mro_service_orders (
    id                        BIGSERIAL PRIMARY KEY,
    service_number            VARCHAR(40) NOT NULL UNIQUE,
    order_category            VARCHAR(30) NOT NULL,
    aircraft_id               BIGINT REFERENCES public.mro_aircraft(id) ON DELETE SET NULL,
    customer_or_vendor        VARCHAR(200) NOT NULL,
    part_number               VARCHAR(100) NOT NULL,
    part_name                 VARCHAR(200) NOT NULL,
    removed_serial_number     VARCHAR(100),
    replacement_serial_number VARCHAR(100),
    core_deposit_amount       NUMERIC(14,2) DEFAULT 0,
    core_due_date             DATE,
    core_returned_at          DATE,
    claim_amount              NUMERIC(14,2) DEFAULT 0,
    defect_summary            VARCHAR(500),
    status                    VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    resolution_notes          VARCHAR(500),
    created_by                VARCHAR(100),
    created_at                TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_mro_labour_card ON public.mro_labour_logs(task_card_id);
CREATE INDEX IF NOT EXISTS idx_mro_rel_aircraft ON public.mro_release_certificates(aircraft_id);
CREATE INDEX IF NOT EXISTS idx_mro_quotes_aircraft ON public.mro_quotes(aircraft_id);
CREATE INDEX IF NOT EXISTS idx_mro_svc_cat ON public.mro_service_orders(order_category);
