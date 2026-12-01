USE hospital_nacional_arzobispo_loayza;
ALTER TABLE care_grant ADD COLUMN IF NOT EXISTS verification_reference VARCHAR(160) NULL;
