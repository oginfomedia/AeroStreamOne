-- Module 4 (Step 4A): Part 145 MRO Aircraft Registry, Component Tree, Check Due Lists, AD/SB, MEL/CDL & Task Cards
CREATE TABLE IF NOT EXISTS public.mro_aircraft (
    id                    BIGSERIAL PRIMARY KEY,
    tail_number           VARCHAR(40) NOT NULL UNIQUE,
    aircraft_type         VARCHAR(100) NOT NULL,
    msn                   VARCHAR(80),
    operator_name         VARCHAR(200),
    airframe_hours        NUMERIC(12,2) NOT NULL DEFAULT 0,
    airframe_cycles       INTEGER NOT NULL DEFAULT 0,
    engine1_hours         NUMERIC(12,2) NOT NULL DEFAULT 0,
    engine1_cycles        INTEGER NOT NULL DEFAULT 0,
    engine2_hours         NUMERIC(12,2) NOT NULL DEFAULT 0,
    engine2_cycles        INTEGER NOT NULL DEFAULT 0,
    apu_hours             NUMERIC(12,2) NOT NULL DEFAULT 0,
    apu_cycles            INTEGER NOT NULL DEFAULT 0,
    a_check_interval_hrs  INTEGER NOT NULL DEFAULT 500,
    a_check_last_hrs      NUMERIC(12,2) NOT NULL DEFAULT 0,
    b_check_interval_hrs  INTEGER NOT NULL DEFAULT 1500,
    b_check_last_hrs      NUMERIC(12,2) NOT NULL DEFAULT 0,
    c_check_interval_days INTEGER NOT NULL DEFAULT 540,
    c_check_last_date     DATE,
    d_check_interval_days INTEGER NOT NULL DEFAULT 2190,
    d_check_last_date     DATE,
    status                VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    notes                 VARCHAR(1000),
    created_at            TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.mro_aircraft_components (
    id                  BIGSERIAL PRIMARY KEY,
    aircraft_id         BIGINT NOT NULL REFERENCES public.mro_aircraft(id) ON DELETE CASCADE,
    parent_component_id BIGINT REFERENCES public.mro_aircraft_components(id) ON DELETE SET NULL,
    part_number         VARCHAR(100) NOT NULL,
    part_name           VARCHAR(200) NOT NULL,
    serial_number       VARCHAR(100) NOT NULL,
    ata_chapter         VARCHAR(30),
    position_code       VARCHAR(60),
    tsn_hours           NUMERIC(12,2) NOT NULL DEFAULT 0,
    csn_cycles          INTEGER NOT NULL DEFAULT 0,
    tso_hours           NUMERIC(12,2) NOT NULL DEFAULT 0,
    cso_cycles          INTEGER NOT NULL DEFAULT 0,
    installed_at        DATE NOT NULL DEFAULT CURRENT_DATE,
    removed_at          DATE,
    status              VARCHAR(30) NOT NULL DEFAULT 'INSTALLED',
    notes               VARCHAR(500)
);

CREATE TABLE IF NOT EXISTS public.mro_ad_sb_directives (
    id                      BIGSERIAL PRIMARY KEY,
    aircraft_id             BIGINT NOT NULL REFERENCES public.mro_aircraft(id) ON DELETE CASCADE,
    directive_type          VARCHAR(10) NOT NULL,
    reference_number        VARCHAR(80) NOT NULL,
    title                   VARCHAR(255) NOT NULL,
    ata_chapter             VARCHAR(30),
    effective_date          DATE,
    compliance_limit_hours  NUMERIC(12,2),
    compliance_due_date     DATE,
    status                  VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    complied_at             TIMESTAMP,
    complied_by             VARCHAR(100),
    compliance_notes        VARCHAR(500)
);

CREATE TABLE IF NOT EXISTS public.mro_mel_deferrals (
    id                      BIGSERIAL PRIMARY KEY,
    aircraft_id             BIGINT NOT NULL REFERENCES public.mro_aircraft(id) ON DELETE CASCADE,
    mel_reference           VARCHAR(80) NOT NULL,
    ata_chapter             VARCHAR(30),
    defect_description      VARCHAR(500) NOT NULL,
    category                VARCHAR(15) NOT NULL,
    deferred_at             TIMESTAMP NOT NULL DEFAULT NOW(),
    expiry_at               TIMESTAMP NOT NULL,
    operational_limitations VARCHAR(500),
    status                  VARCHAR(30) NOT NULL DEFAULT 'DEFERRED',
    cleared_by              VARCHAR(100),
    cleared_at              TIMESTAMP
);

CREATE TABLE IF NOT EXISTS public.mro_task_cards (
    id                       BIGSERIAL PRIMARY KEY,
    aircraft_id              BIGINT NOT NULL REFERENCES public.mro_aircraft(id) ON DELETE CASCADE,
    work_order_id            BIGINT,
    card_number              VARCHAR(40) NOT NULL UNIQUE,
    card_type                VARCHAR(30) NOT NULL DEFAULT 'ROUTINE',
    title                    VARCHAR(255) NOT NULL,
    ata_chapter              VARCHAR(30),
    work_instructions        TEXT,
    customer_approval_status VARCHAR(30) NOT NULL DEFAULT 'NOT_REQUIRED',
    customer_approved_by     VARCHAR(100),
    customer_approved_at     TIMESTAMP,
    estimated_hours          NUMERIC(8,2) NOT NULL DEFAULT 1.0,
    actual_hours             NUMERIC(8,2) NOT NULL DEFAULT 0.0,
    mechanic_licence_no      VARCHAR(80),
    signed_off_by            VARCHAR(100),
    signed_off_at            TIMESTAMP,
    sign_off_notes           VARCHAR(500),
    status                   VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    created_by               VARCHAR(100),
    created_at               TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_mro_comp_aircraft ON public.mro_aircraft_components(aircraft_id);
CREATE INDEX IF NOT EXISTS idx_mro_adsb_aircraft ON public.mro_ad_sb_directives(aircraft_id);
CREATE INDEX IF NOT EXISTS idx_mro_mel_aircraft ON public.mro_mel_deferrals(aircraft_id);
CREATE INDEX IF NOT EXISTS idx_mro_cards_aircraft ON public.mro_task_cards(aircraft_id);
