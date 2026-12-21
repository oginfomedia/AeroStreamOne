ALTER TABLE public.quality_audit_findings
    ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;

CREATE UNIQUE INDEX IF NOT EXISTS ux_capa_audit_finding
    ON public.capa_records(audit_finding_id)
    WHERE audit_finding_id IS NOT NULL AND status <> 'REJECTED';
