-- Step 5A: Trade Compliance user citizenship & clearance attributes (ITAR/EAR)
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS citizenship_country VARCHAR(60),
    ADD COLUMN IF NOT EXISTS security_clearance VARCHAR(40) NOT NULL DEFAULT 'STANDARD',
    ADD COLUMN IF NOT EXISTS itar_authorized BOOLEAN NOT NULL DEFAULT FALSE;
