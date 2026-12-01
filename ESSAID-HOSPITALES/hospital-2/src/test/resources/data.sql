INSERT INTO pacientes_h2(paciente_id,Nombre,Apellido,documento,nacimiento,direccion,subject_id) VALUES (1,'Ana','Rojas','70000001','1990-04-12','Dirección H2','user-ana'),(2,'Luis','Paredes','70000002','1985-09-30','Dirección H2','user-luis');
INSERT INTO historial_clinico(historial_id,paciente_id,detalle_clinico,fecha) VALUES (1,1,'Alergia de prueba','2023-02-01');
INSERT INTO consultas_medicas(consulta_id,paciente_id,diagnostico_medico,indicaciones,fecha_consulta) VALUES (1,1,'Control de prueba','Seguimiento','2024-01-20');
INSERT INTO care_grant(id,doctor_subject,patient_id,valid_until) VALUES (1,'doctor-1',1,'2030-12-31');
INSERT INTO sucursales(sucursal_id,clave_sucursal,rotulo_sucursal,ubicacion_sucursal,vigente_sucursal) VALUES (1,'HCH-TEST-SEDE','Hospital Nacional Cayetano Heredia','Av. Honorio Delgado 262, San Martín de Porres, Lima',1);
INSERT INTO ambientes_atencion(ambiente_id,sucursal_id,clave_ambiente,rotulo_ambiente) VALUES (1,1,'HCH-TEST-CONS','Consultorio de pruebas de catálogo');
INSERT INTO personal_facultativo(facultativo_id,sujeto_facultativo,nombres_facultativo,cmp_facultativo,rama_medica,vigente_medico) VALUES (1,'doctor-1','Profesional de prueba','CMP-TST-001','Medicina general',1);
