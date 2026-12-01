USE hospital_nacional_cayetano_heredia;
CREATE TABLE IF NOT EXISTS hechos_sanitarios (
hecho_id BIGINT AUTO_INCREMENT PRIMARY KEY, paciente_id BIGINT NOT NULL,
profesional_sub VARCHAR(120) NOT NULL, clase_hecho VARCHAR(32) NOT NULL, texto_hecho VARCHAR(2000) NOT NULL,
cod_hecho VARCHAR(80), sistema_cod VARCHAR(300), dia_hecho DATE NOT NULL, resultado_texto VARCHAR(1000), unidad_resultado VARCHAR(80),
situacion VARCHAR(32) NOT NULL, reemplaza_id BIGINT, correlacion VARCHAR(100) NOT NULL UNIQUE, creado_el TIMESTAMP(6) NOT NULL,
FOREIGN KEY (paciente_id) REFERENCES pacientes_h2(paciente_id), FOREIGN KEY (reemplaza_id) REFERENCES hechos_sanitarios(hecho_id),
INDEX ix_h2_clinical_patient_date (paciente_id,dia_hecho,clase_hecho));
