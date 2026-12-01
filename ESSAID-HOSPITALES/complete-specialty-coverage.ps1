$ErrorActionPreference='Stop'
$mysql='C:\xampp\mysql\bin\mysql.exe'
foreach($n in 2..3){
  $db="bd_hospital_$n"
  $code="ESSAID-H$n-TRAUMA"
  $subject="essaid-h$n-clinician-10"
  $license="SYN-H$n-010"
  if($n -eq 2){
    $sql=@"
START TRANSACTION;
INSERT INTO $db.prestaciones(codigo_serv,nombre_prestacion,detalle,area_especialidad,sucursal,tarifa,vigente,acceso,requiere_permiso,forma_pago,requisitos) SELECT '$code','Evaluacion traumatologica y funcional','Evaluacion de movilidad y lesiones musculoesqueleticas','Traumatologia','Sede principal',70,1,'DIRECT',0,'IN_PERSON','Cita sujeta a disponibilidad' WHERE NOT EXISTS(SELECT 1 FROM $db.prestaciones WHERE codigo_serv='$code');
INSERT INTO $db.personal_facultativo(sujeto_facultativo,nombres_facultativo,cmp_facultativo,rama_medica,vigente_medico) SELECT '$subject','Mariana Beatriz Lujan Flores','$license','Traumatologia',1 WHERE NOT EXISTS(SELECT 1 FROM $db.personal_facultativo WHERE sujeto_facultativo='$subject');
INSERT INTO $db.facultativo_prestacion(facultativo_id,id_prestacion,ambiente_id) SELECT d.facultativo_id,s.id_prestacion,r.ambiente_id FROM $db.personal_facultativo d JOIN $db.prestaciones s ON s.codigo_serv='$code' JOIN $db.ambientes_atencion r ON r.ambiente_id=(SELECT MIN(ambiente_id) FROM $db.ambientes_atencion) WHERE d.sujeto_facultativo='$subject' AND NOT EXISTS(SELECT 1 FROM $db.facultativo_prestacion a WHERE a.facultativo_id=d.facultativo_id AND a.id_prestacion=s.id_prestacion AND a.ambiente_id=r.ambiente_id);
INSERT INTO $db.doctor_calendar(medico_sub,prestacion_codigo,dia,desde,hasta,slot_min,habilitado) SELECT '$subject','$code','2026-12-17','09:00:00','10:00:00',30,1 WHERE NOT EXISTS(SELECT 1 FROM $db.doctor_calendar WHERE medico_sub='$subject' AND prestacion_codigo='$code' AND dia='2026-12-17');
COMMIT;
"@
  } else {
    $sql=@"
START TRANSACTION;
INSERT INTO $db.medical_services(service_code,service_name,service_description,specialty_name,site_name,price,is_active,access_type,requires_approval,payment_mode,service_conditions) SELECT '$code','Evaluacion traumatologica y funcional','Evaluacion de movilidad y lesiones musculoesqueleticas','Traumatologia','Sede principal',70,1,'DIRECT',0,'IN_PERSON','Cita sujeta a disponibilidad' WHERE NOT EXISTS(SELECT 1 FROM $db.medical_services WHERE service_code='$code');
INSERT INTO $db.medical_practitioners(identity_subject,full_name,license_number,specialty_name,is_enabled) SELECT '$subject','Mariana Beatriz Lujan Flores','$license','Traumatologia',1 WHERE NOT EXISTS(SELECT 1 FROM $db.medical_practitioners WHERE identity_subject='$subject');
INSERT INTO $db.practitioner_assignments(practitioner_id,service_id,room_id) SELECT d.practitioner_id,s.service_id,r.room_id FROM $db.medical_practitioners d JOIN $db.medical_services s ON s.service_code='$code' JOIN $db.consulting_rooms r ON r.room_id=(SELECT MIN(room_id) FROM $db.consulting_rooms) WHERE d.identity_subject='$subject' AND NOT EXISTS(SELECT 1 FROM $db.practitioner_assignments a WHERE a.practitioner_id=d.practitioner_id AND a.service_id=s.service_id AND a.room_id=r.room_id);
INSERT INTO $db.practitioner_schedules(practitioner_subject,service_code,schedule_date,start_at,end_at,slot_length,enabled) SELECT '$subject','$code','2026-12-17','10:00:00','11:00:00',30,1 WHERE NOT EXISTS(SELECT 1 FROM $db.practitioner_schedules WHERE practitioner_subject='$subject' AND service_code='$code' AND schedule_date='2026-12-17');
COMMIT;
"@
  }
  & $mysql -uroot -e $sql
  if($LASTEXITCODE -ne 0){throw "Fallo al completar $db"}
}
