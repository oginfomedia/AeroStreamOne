-- Module 3 (Step 3C): ISO 17025 Traceability, As-Found / As-Left Readings & Gage R&R Studies
ALTER TABLE public.qa_calibration_record
    ADD COLUMN IF NOT EXISTS iso17025_lab_accreditation VARCHAR(120),
    ADD COLUMN IF NOT EXISTS reference_standard_id VARCHAR(120),
    ADD COLUMN IF NOT EXISTS measurement_uncertainty VARCHAR(80),
    ADD COLUMN IF NOT EXISTS nominal_reference NUMERIC(14, 4),
    ADD COLUMN IF NOT EXISTS tolerance_limit NUMERIC(14, 4),
    ADD COLUMN IF NOT EXISTS as_found_reading NUMERIC(14, 4),
    ADD COLUMN IF NOT EXISTS as_left_reading NUMERIC(14, 4),
    ADD COLUMN IF NOT EXISTS as_found_in_tolerance BOOLEAN;

CREATE TABLE IF NOT EXISTS public.qa_gage_rr_studies (
    id                      BIGSERIAL PRIMARY KEY,
    equipment_id            BIGINT NOT NULL REFERENCES public.qa_equipment(id) ON DELETE CASCADE,
    study_date              TIMESTAMP NOT NULL DEFAULT NOW(),
    conducted_by            VARCHAR(120),
    part_characteristic     VARCHAR(150) NOT NULL,
    tolerance_width         NUMERIC(14, 4) NOT NULL,
    num_operators           INTEGER NOT NULL DEFAULT 3,
    num_parts               INTEGER NOT NULL DEFAULT 10,
    num_trials              INTEGER NOT NULL DEFAULT 2,
    repeatability_ev        NUMERIC(14, 4) NOT NULL,
    reproducibility_av      NUMERIC(14, 4) NOT NULL,
    part_variation_pv       NUMERIC(14, 4),
    grr_combined            NUMERIC(14, 4) NOT NULL,
    grr_percent_tolerance   NUMERIC(8, 2) NOT NULL,
    ndc                     INTEGER,
    status                  VARCHAR(30) NOT NULL,
    remarks                 VARCHAR(1000),
    created_at              TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_gage_rr_equipment ON public.qa_gage_rr_studies(equipment_id, study_date DESC);
