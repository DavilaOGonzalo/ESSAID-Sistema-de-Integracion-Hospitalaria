$ErrorActionPreference = 'Stop'
$mysql = 'C:\xampp\mysql\bin\mysql.exe'
if (-not (Test-Path $mysql)) { throw 'No se encontro el cliente MySQL de XAMPP.' }

$catalogs = @(
    @{ N=1; Db='hospital_nacional_arzobispo_loayza'; Doctors='profesional_medico'; Subject='identidad_profesional'; Name='nombre_profesional'; License='colegiatura'; DoctorSpecialty='especialidad_profesional'; Enabled='habilitado'; Services='servicio_medico'; Code='codigo_servicio'; ServiceName='nombre_servicio'; Description='descripcion'; ServiceSpecialty='especialidad'; Site='sede'; Price='precio'; Active='activo'; Access='tipo_acceso'; Approval='requiere_autorizacion'; Payment='modalidad_pago'; Conditions='condiciones'; Schedules='medico_horario'; ScheduleSubject='doctor_subject'; ScheduleCode='codigo_servicio'; Day='fecha'; From='hora_inicio'; To='hora_fin'; Minutes='duracion_minutos'; ScheduleActive='activo'; Assignment='asignacion_profesional'; DoctorId='id_profesional'; ServiceId='id_servicio'; RoomId='id_consultorio'; Room='consultorio' },
    @{ N=2; Db='hospital_nacional_cayetano_heredia'; Doctors='personal_facultativo'; Subject='sujeto_facultativo'; Name='nombres_facultativo'; License='cmp_facultativo'; DoctorSpecialty='rama_medica'; Enabled='vigente_medico'; Services='prestaciones'; Code='codigo_serv'; ServiceName='nombre_prestacion'; Description='detalle'; ServiceSpecialty='area_especialidad'; Site='sucursal'; Price='tarifa'; Active='vigente'; Access='acceso'; Approval='requiere_permiso'; Payment='forma_pago'; Conditions='requisitos'; Schedules='doctor_calendar'; ScheduleSubject='medico_sub'; ScheduleCode='prestacion_codigo'; Day='dia'; From='desde'; To='hasta'; Minutes='slot_min'; ScheduleActive='habilitado'; Assignment='facultativo_prestacion'; DoctorId='facultativo_id'; ServiceId='id_prestacion'; RoomId='ambiente_id'; Room='ambientes_atencion' },
    @{ N=3; Db='hospital_nacional_dos_de_mayo'; Doctors='medical_practitioners'; Subject='identity_subject'; Name='full_name'; License='license_number'; DoctorSpecialty='specialty_name'; Enabled='is_enabled'; Services='medical_services'; Code='service_code'; ServiceName='service_name'; Description='service_description'; ServiceSpecialty='specialty_name'; Site='site_name'; Price='price'; Active='is_active'; Access='access_type'; Approval='requires_approval'; Payment='payment_mode'; Conditions='service_conditions'; Schedules='practitioner_schedules'; ScheduleSubject='practitioner_subject'; ScheduleCode='service_code'; Day='schedule_date'; From='start_at'; To='end_at'; Minutes='slot_length'; ScheduleActive='enabled'; Assignment='practitioner_assignments'; DoctorId='practitioner_id'; ServiceId='service_id'; RoomId='room_id'; Room='consulting_rooms' }
)
$names = @('Elena Marisol Valdivia Ponce','Ricardo Alonso Benavides Luna','Lucia Fernanda Quiroz Medina','Javier Esteban Mendoza Salas','Paola Isabel Cardenas Rios','Andres Felipe Navarro Vera','Camila Alejandra Torres Huaman','Diego Sebastian Paredes Leon','Valeria Patricia Morales Soto')
$specialties = @('Pediatria','Cardiologia','Dermatologia','Neurologia','Traumatologia','Oftalmologia','Ginecologia','Endocrinologia','Neumologia','Gastroenterologia','Reumatologia','Otorrinolaringologia')
$serviceNames = @('Consulta pediatrica integral','Evaluacion cardiologica y electrocardiograma','Evaluacion dermatologica de lesiones','Consulta neurologica especializada','Evaluacion traumatologica y funcional','Examen oftalmologico integral','Consulta ginecologica preventiva','Evaluacion endocrinologica','Evaluacion de funcion respiratoria','Consulta gastroenterologica','Evaluacion reumatologica','Consulta otorrinolaringologica')
foreach ($c in $catalogs) {
    $db = $c.Db
    $existing = & $mysql -uroot -N -B -e "SELECT DISTINCT $($c.ServiceSpecialty) FROM $db.$($c.Services) WHERE $($c.ServiceSpecialty) IS NOT NULL AND $($c.ServiceSpecialty)<>''"
    if ($LASTEXITCODE -ne 0) { throw "No se pudo consultar $db" }
    $selected = @(0..($specialties.Count-1) | Where-Object { $specialties[$_] -notin $existing } | Select-Object -First 4)
    $codes = @()
    $statements = @('START TRANSACTION')
    for ($i=0; $i -lt 4; $i++) {
        $j = $selected[$i]; $code = "ESSAID-H$($c.N)-S$($i+1)"; $codes += $code
        $statements += "INSERT INTO $db.$($c.Services) ($($c.Code),$($c.ServiceName),$($c.Description),$($c.ServiceSpecialty),$($c.Site),$($c.Price),$($c.Active),$($c.Access),$($c.Approval),$($c.Payment),$($c.Conditions)) SELECT '$code','$($serviceNames[$j])','Atencion ambulatoria especializada','$($specialties[$j])','Sede principal',65.00,1,'DIRECT',0,'IN_PERSON','Cita sujeta a disponibilidad' WHERE NOT EXISTS (SELECT 1 FROM $db.$($c.Services) WHERE $($c.Code)='$code')"
    }
    for ($i=0; $i -lt 9; $i++) {
        $subject = "essaid-h$($c.N)-clinician-$('{0:D2}' -f ($i+1))"; $license = "SYN-H$($c.N)-$('{0:D3}' -f ($i+1))"; $name = $names[($i+($c.N-1)*3)%9]; $spec = $specialties[$selected[$i%4]]
        $statements += "INSERT INTO $db.$($c.Doctors) ($($c.Subject),$($c.Name),$($c.License),$($c.DoctorSpecialty),$($c.Enabled)) SELECT '$subject','$name','$license','$spec',1 WHERE NOT EXISTS (SELECT 1 FROM $db.$($c.Doctors) WHERE $($c.Subject)='$subject')"
        $code = $codes[$i%4]
        $statements += "INSERT INTO $db.$($c.Assignment) ($($c.DoctorId),$($c.ServiceId),$($c.RoomId)) SELECT d.$($c.DoctorId),s.$($c.ServiceId),r.$($c.RoomId) FROM $db.$($c.Doctors) d JOIN $db.$($c.Services) s ON s.$($c.Code)='$code' JOIN $db.$($c.Room) r ON r.$($c.RoomId)=(SELECT MIN($($c.RoomId)) FROM $db.$($c.Room)) WHERE d.$($c.Subject)='$subject' AND NOT EXISTS (SELECT 1 FROM $db.$($c.Assignment) a WHERE a.$($c.DoctorId)=d.$($c.DoctorId) AND a.$($c.ServiceId)=s.$($c.ServiceId) AND a.$($c.RoomId)=r.$($c.RoomId))"
    }
    for ($i=0; $i -lt 15; $i++) {
        $subject = "essaid-h$($c.N)-clinician-$('{0:D2}' -f (($i%9)+1))"; $code=$codes[$i%4]; $day=(Get-Date '2026-12-01').AddDays($i).ToString('yyyy-MM-dd'); $hour=8+(($i+$c.N)%8); $start=('{0:D2}:00:00' -f $hour); $end=('{0:D2}:00:00' -f ($hour+1))
        $statements += "INSERT INTO $db.$($c.Schedules) ($($c.ScheduleSubject),$($c.ScheduleCode),$($c.Day),$($c.From),$($c.To),$($c.Minutes),$($c.ScheduleActive)) SELECT '$subject','$code','$day','$start','$end',30,1 WHERE NOT EXISTS (SELECT 1 FROM $db.$($c.Schedules) WHERE $($c.ScheduleSubject)='$subject' AND $($c.ScheduleCode)='$code' AND $($c.Day)='$day' AND $($c.From)='$start')"
    }
    $statements += 'COMMIT'
    & $mysql -uroot -e ($statements -join ';')
    if ($LASTEXITCODE -ne 0) { throw "Fallo la carga en $db" }
    & $mysql -uroot -N -e "SELECT '$db', (SELECT COUNT(*) FROM $db.$($c.Doctors)), (SELECT COUNT(DISTINCT $($c.ServiceSpecialty)) FROM $db.$($c.Services)), (SELECT COUNT(*) FROM $db.$($c.Services)), (SELECT COUNT(*) FROM $db.$($c.Schedules)), (SELECT COUNT(*) FROM $db.$($c.Assignment))"
    if ($LASTEXITCODE -ne 0) { throw "Fallo la verificacion en $db" }
}
