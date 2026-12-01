USE hospital_nacional_arzobispo_loayza;
ALTER TABLE atenciones ADD COLUMN IF NOT EXISTS cita_origen_id BIGINT NULL REFERENCES citas_medicas(id_cita);
