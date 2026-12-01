INSERT INTO registro_paciente(codigo,nombre_paciente,apellido_paciente,nro_dni,fecha_nac,grupo_sanguineo,subject_id) VALUES (1,'Ana','Rojas','70000001','1990-04-12','O+','user-ana'),(2,'Luis','Paredes','70000002','1985-09-30','A-','user-luis');
INSERT INTO historial_paciente(codigo_historial,codigo,antecedentes_medicos,registrado_el) VALUES (1,1,'Alergia de prueba','2023-02-01');
INSERT INTO registro_atencion(codigo_atencion,codigo,motivo,resultado,fecha_registro) VALUES (1,1,'Control de prueba','Seguimiento','2024-01-20');
INSERT INTO care_grant(id,doctor_subject,patient_id,valid_until) VALUES (1,'doctor-1',1,'2030-12-31');
INSERT INTO hospital_sites(site_id,site_code,site_name,site_address,is_active) VALUES (1,'HDM-TEST-SEDE','Hospital Nacional Dos de Mayo','Av. Miguel Grau cuadra 13, Cercado de Lima',1);
INSERT INTO consulting_rooms(room_id,site_id,room_code,room_name) VALUES (1,1,'HDM-TEST-CONS','Consultorio de pruebas de catálogo');
INSERT INTO medical_practitioners(practitioner_id,identity_subject,full_name,license_number,specialty_name,is_enabled) VALUES (1,'doctor-1','Profesional de prueba','CMP-TST-001','Medicina general',1);
