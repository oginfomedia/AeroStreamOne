ALTER TABLE public.qa_calibration_record
    ADD COLUMN IF NOT EXISTS as_left_in_tolerance BOOLEAN;
