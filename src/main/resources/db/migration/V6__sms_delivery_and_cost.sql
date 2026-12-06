ALTER TABLE sms_log
    ADD COLUMN cost                NUMERIC(10,4),
    ADD COLUMN parts               INT,
    ADD COLUMN delivery_status     TEXT,
    ADD COLUMN failure_reason      TEXT,
    ADD COLUMN network_code        TEXT,
    ADD COLUMN delivery_updated_at TIMESTAMPTZ;

CREATE INDEX idx_sms_log_provider_ref ON sms_log (provider_ref);