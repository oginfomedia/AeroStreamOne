-- Module 3 (Step 3D): Standalone Preventive CAPAs, Effectiveness Checks & Quality Audits (AS9100 / Customer / Internal)
ALTER TABLE public.capa_records
    ALTER COLUMN ncr_id DROP NOT NULL,
    ADD COLUMN IF NOT EXISTS title VARCHAR(250),
    ADD COLUMN IF NOT EXISTS source_type VARCHAR(40) NOT NULL DEFAULT 'NCR',
    ADD COLUMN IF NOT EXISTS source_ref VARCHAR(120),
    ADD COLUMN IF NOT EXISTS audit_finding_id BIGINT,
    ADD COLUMN IF NOT EXISTS effectiveness_due_date TIMESTAMP,
    ADD COLUMN IF NOT EXISTS effectiveness_status VARCHAR(30) DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS effectiveness_notes VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS effectiveness_checked_by VARCHAR(120),
    ADD COLUMN IF NOT EXISTS effectiveness_checked_at TIMESTAMP;

CREATE TABLE IF NOT EXISTS public.quality_audits (
    id                  BIGSERIAL PRIMARY KEY,
    audit_number        VARCHAR(60) NOT NULL UNIQUE,
    audit_type          VARCHAR(40) NOT NULL,
    title               VARCHAR(250) NOT NULL,
    standard_clauses    VARCHAR(250),
    department_or_scope VARCHAR(200),
    lead_auditor        VARCHAR(120) NOT NULL,
    auditee_contact     VARCHAR(120),
    planned_date        TIMESTAMP NOT NULL,
    actual_date         TIMESTAMP,
    status              VARCHAR(30) NOT NULL DEFAULT 'PLANNED',
    summary_notes       VARCHAR(2000),
    created_by          VARCHAR(120),
    created_at          TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.quality_audit_findings (
    id                  BIGSERIAL PRIMARY KEY,
    audit_id            BIGINT NOT NULL REFERENCES public.quality_audits(id) ON DELETE CASCADE,
    finding_number      VARCHAR(60) NOT NULL UNIQUE,
    clause_ref          VARCHAR(100) NOT NULL,
    severity            VARCHAR(30) NOT NULL,
    description         VARCHAR(2000) NOT NULL,
    objective_evidence  VARCHAR(1000),
    status              VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    linked_capa_id      BIGINT,
    linked_capa_number  VARCHAR(60),
    verified_by         VARCHAR(120),
    verified_at         TIMESTAMP,
    verification_notes  VARCHAR(1000),
    created_at          TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_audit_findings_audit ON public.quality_audit_findings(audit_id);
