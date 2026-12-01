USE hospital_nacional_arzobispo_loayza;
CREATE TABLE IF NOT EXISTS detalle_clinico (
id_detalle BIGINT AUTO_INCREMENT PRIMARY KEY, id_paciente BIGINT NOT NULL,
medico_emisor VARCHAR(120) NOT NULL, categoria VARCHAR(32) NOT NULL, descripcion VARCHAR(2000) NOT NULL,
codigo VARCHAR(80), sistema_codigo VARCHAR(300), fecha_clinica DATE NOT NULL, valor VARCHAR(1000), unidad VARCHAR(80),
estado VARCHAR(32) NOT NULL, corrige_id BIGINT, referencia_operacion VARCHAR(100) NOT NULL UNIQUE, registrado_en TIMESTAMP(6) NOT NULL,
FOREIGN KEY (id_paciente) REFERENCES pacientes(id_paciente), FOREIGN KEY (corrige_id) REFERENCES detalle_clinico(id_detalle),
INDEX ix_h1_clinical_patient_date (id_paciente,fecha_clinica,categoria));
