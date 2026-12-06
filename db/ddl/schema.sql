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
