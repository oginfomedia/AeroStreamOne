-- Calibration accountability + storing which gauge/tool was used on each QA inspection
ALTER TABLE public.qa_calibration_record
    ADD COLUMN IF NOT EXISTS performed_by_username character varying(255);

ALTER TABLE public.inspection_report
    ADD COLUMN IF NOT EXISTS equipment_asset_tag character varying(255);