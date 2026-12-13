CREATE TABLE staff_users (
    user_id       SERIAL PRIMARY KEY,
    username      VARCHAR(30) NOT NULL UNIQUE CHECK (username ~ '^[a-z0-9._-]{3,30}$'),
    password_hash TEXT NOT NULL,
    role          VARCHAR(10) NOT NULL CHECK (role IN ('ADMIN', 'REVIEWER')),
    enabled       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);