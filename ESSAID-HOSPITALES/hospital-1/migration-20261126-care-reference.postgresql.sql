-- Generated from the MySQL schema; data is not included.

-- Review and apply only to an empty PostgreSQL database.

ALTER TABLE care_grant ADD COLUMN IF NOT EXISTS verification_reference VARCHAR(160) NULL;
