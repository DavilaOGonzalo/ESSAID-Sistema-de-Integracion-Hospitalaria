USE hospital_nacional_cayetano_heredia;
ALTER TABLE consultas_medicas ADD COLUMN IF NOT EXISTS turno_origen_id BIGINT NULL REFERENCES citas_h2(cita_id);
