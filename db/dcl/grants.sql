BEGIN;

GRANT CONNECT ON DATABASE zetty_backend
    TO zetty_backend_app;

GRANT USAGE ON SCHEMA public
    TO zetty_backend_app;

GRANT SELECT, INSERT, UPDATE ON TABLE public.users
    TO zetty_backend_app;

COMMIT;