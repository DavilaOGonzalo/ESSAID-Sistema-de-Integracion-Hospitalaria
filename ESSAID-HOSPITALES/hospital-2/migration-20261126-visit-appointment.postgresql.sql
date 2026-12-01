-- Generated from the MySQL schema; data is not included.

-- Review and apply only to an empty PostgreSQL database.

ALTER TABLE consultas_medicas ADD COLUMN IF NOT EXISTS turno_origen_id BIGINT NULL REFERENCES citas_h2(cita_id);
