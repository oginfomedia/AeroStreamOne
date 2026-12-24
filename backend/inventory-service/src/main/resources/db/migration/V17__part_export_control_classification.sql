-- Step 5A: Trade Compliance & Export Control classification on Parts (ITAR / EAR)
ALTER TABLE part
    ADD COLUMN IF NOT EXISTS export_controlled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS export_control_regime VARCHAR(20) NOT NULL DEFAULT 'NONE',
    ADD COLUMN IF NOT EXISTS eccn_or_usml_code VARCHAR(60),
    ADD COLUMN IF NOT EXISTS minimum_clearance_level VARCHAR(40) NOT NULL DEFAULT 'STANDARD';
