-- Module 1 (Step 1C): ECN / ECO Configuration Control & Controlled Cut-over
CREATE TABLE IF NOT EXISTS public.engineering_change_orders (
    id                      BIGSERIAL PRIMARY KEY,
    eco_number              VARCHAR(40) NOT NULL UNIQUE,
    part_id                 BIGINT NOT NULL REFERENCES public.part(id),
    part_sku_code           VARCHAR(100) NOT NULL,
    part_name               VARCHAR(255) NOT NULL,
    current_revision        VARCHAR(20) NOT NULL,
    proposed_revision       VARCHAR(20) NOT NULL,
    proposed_drawing_number VARCHAR(100),
    proposed_specification  VARCHAR(255),
    change_type             VARCHAR(40) NOT NULL DEFAULT 'REVISION_UPGRADE',
    change_reason           VARCHAR(2000) NOT NULL,
    impact_summary_json     TEXT,
    status                  VARCHAR(30) NOT NULL DEFAULT 'DRAFT',

    eng_approved_by         VARCHAR(100),
    eng_approved_at         TIMESTAMP,
    eng_remarks             VARCHAR(500),

    qa_approved_by          VARCHAR(100),
    qa_approved_at          TIMESTAMP,
    qa_remarks              VARCHAR(500),

    customer_mrb_required   BOOLEAN NOT NULL DEFAULT FALSE,
    customer_concession_ref VARCHAR(120),
    mrb_approved_by         VARCHAR(100),
    mrb_approved_at         TIMESTAMP,
    mrb_remarks             VARCHAR(500),

    cutover_date            DATE,
    implemented_by          VARCHAR(100),
    implemented_at          TIMESTAMP,
    triggered_fai_number    VARCHAR(60),
    rejection_reason        VARCHAR(500),

    created_by              VARCHAR(100),
    created_at              TIMESTAMP NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP NOT NULL DEFAULT now(),

    CONSTRAINT chk_eco_status CHECK (status IN (
        'DRAFT', 'IMPACT_ANALYZED', 'PENDING_APPROVAL', 'APPROVED', 'IMPLEMENTED', 'REJECTED', 'CANCELLED'
    )),
    CONSTRAINT chk_eco_change_type CHECK (change_type IN (
        'REVISION_UPGRADE', 'BOM_CHANGE', 'ROUTING_CHANGE', 'SPEC_CHANGE', 'ALTERNATE_CHANGE'
    ))
);

CREATE INDEX IF NOT EXISTS idx_eco_part_id ON public.engineering_change_orders(part_id);
CREATE INDEX IF NOT EXISTS idx_eco_status ON public.engineering_change_orders(status);