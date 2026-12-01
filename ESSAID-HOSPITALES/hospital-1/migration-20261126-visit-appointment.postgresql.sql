-- Generated from the MySQL schema; data is not included.

-- Review and apply only to an empty PostgreSQL database.

ALTER TABLE atenciones ADD COLUMN IF NOT EXISTS cita_origen_id BIGINT NULL REFERENCES citas_medicas(id_cita);
