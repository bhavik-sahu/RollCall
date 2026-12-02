-- V1__baseline.sql
-- Baseline schema for RollCall (all timestamps stored in UTC)

CREATE TABLE IF NOT EXISTS app_info (
    key        TEXT PRIMARY KEY,
    value      TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO app_info (key, value)
VALUES ('schema_version_note', 'baseline')
ON CONFLICT (key) DO NOTHING;
