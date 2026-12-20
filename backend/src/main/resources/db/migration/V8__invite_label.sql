ALTER TABLE invite
    ADD COLUMN IF NOT EXISTS label text NULL;

ALTER TABLE invite
    DROP CONSTRAINT IF EXISTS chk_invite_label_len;

ALTER TABLE invite
    ADD CONSTRAINT chk_invite_label_len CHECK (label IS NULL OR char_length(label) <= 60);
