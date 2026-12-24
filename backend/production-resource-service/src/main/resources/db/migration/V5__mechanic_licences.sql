-- Module 4 (Step 4A): Part 66 / FAA A&P / DGCA AME Mechanic Licences & Type Ratings
CREATE TABLE IF NOT EXISTS public.mechanic_licences (
    id               BIGSERIAL PRIMARY KEY,
    employee_id      BIGINT NOT NULL REFERENCES public.employees(id) ON DELETE CASCADE,
    licence_number   VARCHAR(80) NOT NULL UNIQUE,
    authority        VARCHAR(40) NOT NULL,
    licence_category VARCHAR(40) NOT NULL,
    type_ratings     VARCHAR(500),
    issue_date       DATE NOT NULL,
    expiry_date      DATE NOT NULL,
    status           VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    remarks          VARCHAR(500),
    created_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_mechanic_lic_employee ON public.mechanic_licences(employee_id);
CREATE INDEX IF NOT EXISTS idx_mechanic_lic_number ON public.mechanic_licences(licence_number);
