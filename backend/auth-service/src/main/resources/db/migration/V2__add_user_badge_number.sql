-- AS9100 dual sign-off: shop-floor badge number so an operator can co-sign by badge scan
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS badge_number character varying(64);

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_badge_number ON public.users (badge_number);
