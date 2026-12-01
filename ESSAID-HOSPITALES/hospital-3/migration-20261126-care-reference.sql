USE hospital_nacional_dos_de_mayo;
ALTER TABLE care_grant ADD COLUMN IF NOT EXISTS verification_reference VARCHAR(160) NULL;
