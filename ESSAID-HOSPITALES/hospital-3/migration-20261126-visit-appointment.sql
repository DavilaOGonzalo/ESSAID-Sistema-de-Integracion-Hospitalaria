USE hospital_nacional_dos_de_mayo;
ALTER TABLE registro_atencion ADD COLUMN IF NOT EXISTS source_appointment_id BIGINT NULL REFERENCES medical_appointments(appointment_id);
