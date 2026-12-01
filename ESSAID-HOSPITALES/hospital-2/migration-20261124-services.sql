-- Migración aditiva. Ejecutar solo contra hospital_nacional_cayetano_heredia; no elimina ni transforma datos.
USE hospital_nacional_cayetano_heredia;
CREATE TABLE IF NOT EXISTS prestaciones (
 id_prestacion BIGINT AUTO_INCREMENT PRIMARY KEY,
 codigo_serv VARCHAR(60) NOT NULL UNIQUE,
 nombre_prestacion VARCHAR(160) NOT NULL,
 detalle VARCHAR(1000) NULL,
 area_especialidad VARCHAR(120) NULL,
 sucursal VARCHAR(120) NULL,
 tarifa DECIMAL(10,2) NOT NULL,
 vigente BOOLEAN NOT NULL DEFAULT TRUE,
 acceso VARCHAR(16) NOT NULL,
 requiere_permiso BOOLEAN NOT NULL DEFAULT FALSE,
 forma_pago VARCHAR(24) NOT NULL,
 requisitos VARCHAR(1000) NULL
);
