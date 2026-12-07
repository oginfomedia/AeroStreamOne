-- Real name for QA sign-offs and certificates ("Full Name (username)")
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS full_name character varying(150);
