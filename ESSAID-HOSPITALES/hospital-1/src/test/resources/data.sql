INSERT INTO pacientes(id_paciente,nombre,apellido,dni,fecha_nacimiento,telefono,subject_id) VALUES (1,'Ana','Rojas','70000001','1990-04-12','900000001','user-ana'),(2,'Luis','Paredes','70000002','1985-09-30','900000002','user-luis');
INSERT INTO antecedentes(id_antecedente,id_paciente,descripcion,fecha_registro) VALUES (1,1,'Alergia de prueba','2023-02-01');
INSERT INTO atenciones(id_atencion,id_paciente,diagnostico,tratamiento,fecha_atencion) VALUES (1,1,'Control de prueba','Seguimiento','2024-01-20');
INSERT INTO care_grant(id,doctor_subject,patient_id,valid_until) VALUES (1,'doctor-1',1,'2030-12-31');
INSERT INTO sede_hospitalaria(id_sede,codigo_sede,nombre_sede,direccion_sede,activa) VALUES (1,'HNL-TEST-SEDE','Hospital Nacional Arzobispo Loayza','Av. Alfonso Ugarte 848, Cercado de Lima',1);
INSERT INTO consultorio(id_consultorio,id_sede,codigo_consultorio,nombre_consultorio) VALUES (1,1,'HNL-TEST-CONS','Consultorio de pruebas de catálogo');
INSERT INTO profesional_medico(id_profesional,identidad_profesional,nombre_profesional,colegiatura,especialidad_profesional,habilitado) VALUES
(1,'doctor-1','Profesional de prueba','CMP-TST-001','Medicina general',1);
