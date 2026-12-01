-- Migración aditiva. Ejecutar solo contra hospital_nacional_dos_de_mayo; no elimina ni transforma datos.
USE hospital_nacional_dos_de_mayo;
CREATE TABLE IF NOT EXISTS medical_services (
 service_id BIGINT AUTO_INCREMENT PRIMARY KEY,
 service_code VARCHAR(60) NOT NULL UNIQUE,
 service_name VARCHAR(160) NOT NULL,
 service_description VARCHAR(1000) NULL,
 specialty_name VARCHAR(120) NULL,
 site_name VARCHAR(120) NULL,
 price DECIMAL(10,2) NOT NULL,
 is_active BOOLEAN NOT NULL DEFAULT TRUE,
 access_type VARCHAR(16) NOT NULL,
 requires_approval BOOLEAN NOT NULL DEFAULT FALSE,
 payment_mode VARCHAR(24) NOT NULL,
 service_conditions VARCHAR(1000) NULL
);
