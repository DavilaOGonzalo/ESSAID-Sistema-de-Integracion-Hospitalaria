-- Migración aditiva. Ejecutar solo contra hospital_nacional_arzobispo_loayza; no elimina ni transforma datos.
USE hospital_nacional_arzobispo_loayza;
CREATE TABLE IF NOT EXISTS servicio_medico (
 id_servicio BIGINT AUTO_INCREMENT PRIMARY KEY,
 codigo_servicio VARCHAR(60) NOT NULL UNIQUE,
 nombre_servicio VARCHAR(160) NOT NULL,
 descripcion VARCHAR(1000) NULL,
 especialidad VARCHAR(120) NULL,
 sede VARCHAR(120) NULL,
 precio DECIMAL(10,2) NOT NULL,
 activo BOOLEAN NOT NULL DEFAULT TRUE,
 tipo_acceso VARCHAR(16) NOT NULL,
 requiere_autorizacion BOOLEAN NOT NULL DEFAULT FALSE,
 modalidad_pago VARCHAR(24) NOT NULL,
 condiciones VARCHAR(1000) NULL
);
