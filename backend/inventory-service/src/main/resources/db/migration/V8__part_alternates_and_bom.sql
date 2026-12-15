-- Module 1 (Step 1B): Alternate/Substitute Parts + Multi-Level eBOM/mBOM

CREATE TABLE IF NOT EXISTS public.part_alternates (
    id                BIGSERIAL PRIMARY KEY,
    part_id           BIGINT NOT NULL REFERENCES public.part(id) ON DELETE CASCADE,
    alternate_part_id BIGINT NOT NULL REFERENCES public.part(id),
    alternate_type    VARCHAR(30) NOT NULL DEFAULT 'SUBSTITUTE',
    priority          INT NOT NULL DEFAULT 1,
    approval_ref      VARCHAR(120),
    notes             VARCHAR(500),
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMP NOT NULL DEFAULT now(),
    created_by        VARCHAR(100),
    CONSTRAINT uk_part_alternate UNIQUE (part_id, alternate_part_id),
    CONSTRAINT chk_part_alternate_not_self CHECK (part_id <> alternate_part_id),
    CONSTRAINT chk_part_alternate_type CHECK (alternate_type IN ('SUBSTITUTE', 'ALTERNATE', 'PMA', 'TSO'))
);

CREATE TABLE IF NOT EXISTS public.bom_headers (
    id             BIGSERIAL PRIMARY KEY,
    parent_part_id BIGINT NOT NULL REFERENCES public.part(id),
    bom_type       VARCHAR(10) NOT NULL DEFAULT 'EBOM',
    bom_revision   VARCHAR(20) NOT NULL DEFAULT 'A',
    status         VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    effective_from DATE,
    notes          VARCHAR(1000),
    created_at     TIMESTAMP NOT NULL DEFAULT now(),
    updated_at     TIMESTAMP NOT NULL DEFAULT now(),
    created_by     VARCHAR(100),
    CONSTRAINT uk_bom_parent_type_rev UNIQUE (parent_part_id, bom_type, bom_revision),
    CONSTRAINT chk_bom_type CHECK (bom_type IN ('EBOM', 'MBOM')),
    CONSTRAINT chk_bom_status CHECK (status IN ('DRAFT', 'ACTIVE', 'OBSOLETE'))
);

CREATE TABLE IF NOT EXISTS public.bom_lines (
    id                   BIGSERIAL PRIMARY KEY,
    bom_header_id        BIGINT NOT NULL REFERENCES public.bom_headers(id) ON DELETE CASCADE,
    line_number          INT NOT NULL,
    component_part_id    BIGINT NOT NULL REFERENCES public.part(id),
    quantity_per         NUMERIC(12, 4) NOT NULL,
    uom                  VARCHAR(20),
    scrap_factor_percent NUMERIC(6, 2) NOT NULL DEFAULT 0.00,
    yield_percent        NUMERIC(6, 2) NOT NULL DEFAULT 100.00,
    is_phantom           BOOLEAN NOT NULL DEFAULT FALSE,
    reference_designator VARCHAR(255),
    notes                VARCHAR(500),
    CONSTRAINT uk_bom_line_num UNIQUE (bom_header_id, line_number),
    CONSTRAINT chk_bom_qty_positive CHECK (quantity_per > 0),
    CONSTRAINT chk_bom_yield_positive CHECK (yield_percent > 0 AND yield_percent <= 100)
);

CREATE INDEX IF NOT EXISTS idx_bom_lines_component ON public.bom_lines(component_part_id);
CREATE INDEX IF NOT EXISTS idx_part_alternates_part ON public.part_alternates(part_id);