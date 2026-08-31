ALTER TABLE users
    ADD COLUMN provider       VARCHAR(20),
    ADD COLUMN provider_id    VARCHAR(100),
    ALTER COLUMN password_hash DROP NOT NULL;

ALTER TABLE users
    ADD CONSTRAINT uq_provider_id UNIQUE (provider, provider_id);