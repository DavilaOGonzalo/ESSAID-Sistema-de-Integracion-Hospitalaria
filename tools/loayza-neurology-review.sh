#!/usr/bin/env bash
set -euo pipefail
cd ~/essaid-backend/deploy/oracle
sudo docker run --rm --env-file .env -i postgres:16-alpine sh -c 'psql "host=$LOAYZA_DB_HOST port=5432 dbname=postgres user=$LOAYZA_DB_USER password=$LOAYZA_DB_PASSWORD sslmode=require connect_timeout=10" -v ON_ERROR_STOP=1 -At' <<'SQL'
SELECT 'doctor|'||id_profesional||'|'||identidad_profesional||'|'||nombre_profesional||'|'||especialidad_profesional||'|'||habilitado||'|'||colegiatura FROM profesional_medico ORDER BY id_profesional;
SELECT 'service|'||id_servicio||'|'||codigo_servicio||'|'||nombre_servicio||'|'||coalesce(especialidad,'')||'|'||activo||'|'||precio FROM servicio_medico WHERE activo ORDER BY id_servicio;
SELECT 'assignment|'||p.identidad_profesional||'|'||s.codigo_servicio||'|'||r.id_consultorio||'|'||r.nombre_consultorio FROM asignacion_profesional a JOIN profesional_medico p USING(id_profesional) JOIN servicio_medico s USING(id_servicio) JOIN consultorio r USING(id_consultorio) ORDER BY p.id_profesional,s.id_servicio;
SELECT 'salas_schedule|'||doctor_subject||'|'||codigo_servicio||'|'||fecha||'|'||hora_inicio||'|'||hora_fin||'|'||duracion_minutos FROM medico_horario WHERE doctor_subject='essaid-h1-clinician-04' AND fecha >= CURRENT_DATE ORDER BY fecha,hora_inicio LIMIT 20;
SQL
