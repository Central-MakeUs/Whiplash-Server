-- Rows created before installation credentials remain unclaimable.
ALTER TABLE device ADD COLUMN installation_secret_hash BINARY(32) NULL;
