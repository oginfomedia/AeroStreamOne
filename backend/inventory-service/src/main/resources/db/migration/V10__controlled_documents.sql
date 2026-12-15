-- Module 1 (Step 1D): Controlled Drawings, CAD Models & CNC Programs
CREATE TABLE IF NOT EXISTS public.controlled_documents (
    id              BIGSERIAL PRIMARY KEY,
    doc_number      VARCHAR(50) NOT NULL UNIQUE,
    part_id         BIGINT NOT NULL REFERENCES public.part(id) ON DELETE CASCADE,
    part_revision   VARCHAR(20) NOT NULL DEFAULT 'A',
    doc_type        VARCHAR(30) NOT NULL,
    title           VARCHAR(255) NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    content_type    VARCHAR(150),
    file_size_bytes BIGINT NOT NULL,
    sha256_checksum VARCHAR(64) NOT NULL,
    file_data       BYTEA NOT NULL,
    doc_revision    VARCHAR(20) NOT NULL DEFAULT '1',
    status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    uploaded_by     VARCHAR(100),
    approved_by     VARCHAR(100),
    approved_at     TIMESTAMP,
    created_at      TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_ctrl_doc_type CHECK (doc_type IN (
        'DRAWING', 'CAD_MODEL', 'CNC_PROGRAM', 'WORK_INSTRUCTION', 'SPECIFICATION'
    )),
    CONSTRAINT chk_ctrl_doc_status CHECK (status IN ('DRAFT', 'RELEASED', 'OBSOLETE'))
);

CREATE INDEX IF NOT EXISTS idx_ctrl_doc_part ON public.controlled_documents(part_id);