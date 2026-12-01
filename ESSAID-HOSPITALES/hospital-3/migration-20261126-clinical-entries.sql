USE hospital_nacional_dos_de_mayo;
CREATE TABLE IF NOT EXISTS clinical_facts (
fact_id BIGINT AUTO_INCREMENT PRIMARY KEY, person_ref BIGINT NOT NULL,
author_subject VARCHAR(120) NOT NULL, fact_type VARCHAR(32) NOT NULL, description_text VARCHAR(2000) NOT NULL,
clinical_code VARCHAR(80), code_system_uri VARCHAR(300), effective_date DATE NOT NULL, result_value VARCHAR(1000), result_unit VARCHAR(80),
fact_status VARCHAR(32) NOT NULL, corrected_fact_id BIGINT, operation_ref VARCHAR(100) NOT NULL UNIQUE, recorded_at TIMESTAMP(6) NOT NULL,
FOREIGN KEY (person_ref) REFERENCES registro_paciente(codigo), FOREIGN KEY (corrected_fact_id) REFERENCES clinical_facts(fact_id),
INDEX ix_h3_clinical_patient_date (person_ref,effective_date,fact_type));
