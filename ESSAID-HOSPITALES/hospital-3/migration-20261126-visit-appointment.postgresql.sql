-- Generated from the MySQL schema; data is not included.

-- Review and apply only to an empty PostgreSQL database.

ALTER TABLE registro_atencion ADD COLUMN IF NOT EXISTS source_appointment_id BIGINT NULL REFERENCES medical_appointments(appointment_id);
