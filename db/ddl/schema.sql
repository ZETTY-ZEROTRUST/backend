CREATE TABLE IF NOT EXISTS public.users (
                                            id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                                            user_public_id UUID NOT NULL UNIQUE,
                                            email VARCHAR(255) NOT NULL UNIQUE,
                                            password_hash VARCHAR(255) NOT NULL,
                                            display_name VARCHAR(255),
                                            status VARCHAR(30) NOT NULL,
                                            auth_version BIGINT NOT NULL CHECK (auth_version >= 0),
                                            created_at TIMESTAMPTZ NOT NULL,
                                            updated_at TIMESTAMPTZ NOT NULL,
                                            last_login_at TIMESTAMPTZ
);

-- Loan application schema (local synthetic data).
CREATE TABLE IF NOT EXISTS public.loan_applications (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_public_id UUID NOT NULL UNIQUE,
    owner_user_id BIGINT NOT NULL,
    application_status VARCHAR(30) NOT NULL,
    annual_income BIGINT NOT NULL CHECK (annual_income >= 0),
    existing_loan_balance BIGINT NOT NULL CHECK (existing_loan_balance >= 0),
    requested_amount BIGINT NOT NULL CHECK (requested_amount > 0),
    estimated_limit BIGINT CHECK (estimated_limit >= 0),
    submitted_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_loan_applications_owner
        FOREIGN KEY (owner_user_id)
        REFERENCES public.users(id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_loan_applications_owner_submitted
    ON public.loan_applications(owner_user_id, submitted_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS public.loan_protected_details (
    application_id BIGINT PRIMARY KEY,
    basic_info_ciphertext BYTEA NOT NULL,
    identifier_ciphertext BYTEA NOT NULL,
    eligibility_ciphertext BYTEA NOT NULL,
    encryption_key_version VARCHAR(50) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_loan_protected_details_application
        FOREIGN KEY (application_id)
        REFERENCES public.loan_applications(id) ON DELETE RESTRICT
);
