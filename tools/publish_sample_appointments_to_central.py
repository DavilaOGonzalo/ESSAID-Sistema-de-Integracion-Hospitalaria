"""Publish operational appointment and future-schedule snapshots to the admin view.

The hospital APIs remain authoritative. This writes only FHIR Appointment
projections plus formal doctor/service/schedule lookup rows; no clinical details are read.
"""
from __future__ import annotations

import hashlib
import json
import os
import sys
from datetime import date

import pymysql
from fhir.resources.R4B.appointment import Appointment

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "ESSAID-ADMIN"))
os.environ.setdefault("DJANGO_SETTINGS_MODULE", "ESSAID.settings")

HOSPITALS = [
    ("HOSPITAL-1", "hospital_nacional_arzobispo_loayza", "pacientes", "id_paciente", "subject_id", "servicio_medico", "codigo_servicio", "nombre_servicio", "especialidad", "precio", "modalidad_pago", "profesional_medico", "identidad_profesional", "nombre_profesional", "especialidad_profesional", "habilitado", "citas_medicas", "id_cita", "id_paciente", "codigo_servicio", "doctor_subject", "inicio", "fin", "estado", "tarifa_aplicada", "modalidad_pago", "medico_horario", "id_horario", "doctor_subject", "codigo_servicio", "fecha", "hora_inicio", "hora_fin", "duracion_minutos", "activo"),
    ("HOSPITAL-2", "hospital_nacional_cayetano_heredia", "pacientes_h2", "paciente_id", "subject_id", "prestaciones", "codigo_serv", "nombre_prestacion", "area_especialidad", "tarifa", "forma_pago", "personal_facultativo", "sujeto_facultativo", "nombres_facultativo", "rama_medica", "vigente_medico", "citas_h2", "cita_id", "paciente_id", "prestacion_codigo", "medico_sub", "inicio_cita", "fin_cita", "situacion", "tarifa_cobrada", "forma_pago", "doctor_calendar", "calendar_id", "medico_sub", "prestacion_codigo", "dia", "desde", "hasta", "slot_min", "habilitado"),
    ("HOSPITAL-3", "hospital_nacional_dos_de_mayo", "registro_paciente", "codigo", "subject_id", "medical_services", "service_code", "service_name", "specialty_name", "price", "payment_mode", "medical_practitioners", "identity_subject", "full_name", "specialty_name", "is_enabled", "medical_appointments", "appointment_id", "patient_code", "service_code", "practitioner_subject", "starts_at", "ends_at", "appointment_state", "price_snapshot", "payment_option", "practitioner_schedules", "schedule_id", "practitioner_subject", "service_code", "schedule_date", "start_at", "end_at", "slot_length", "enabled"),
]


def qi(v):
    return "`" + v.replace("`", "``") + "`"


def json_hash(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()


def format_clock(value):
    if hasattr(value, "strftime"):
        return value.strftime("%H:%M:%S")
    seconds = int(value.total_seconds())
    hours, remainder = divmod(seconds, 3600)
    minutes, seconds = divmod(remainder, 60)
    return f"{hours:02d}:{minutes:02d}:{seconds:02d}"


def main():
    password = os.getenv("ESSAID_DB_PASSWORD")
    if password is None:
        raise RuntimeError("Set ESSAID_DB_PASSWORD in the environment")
    import django
    django.setup()
    from central_clinical.models import ClinicalResource, ClinicalResourceHead, HospitalCatalogRecord

    hospital_conn = pymysql.connect(host=os.getenv("DB_HOST", "127.0.0.1"), port=int(os.getenv("DB_PORT", "3307")),
                                    user=os.getenv("DB_USER", "root"), password=password, charset="utf8mb4",
                                    cursorclass=pymysql.cursors.DictCursor)
    from django.db import transaction
    count = 0
    schedule_count = 0
    with hospital_conn:
        with hospital_conn.cursor() as cur, transaction.atomic():
            for config in HOSPITALS:
                (hospital, db, patients, pid, psubject, services, scode, sname, specialty, price, payment,
                 doctors, dsubject, dname, dspecialty, dactive, appointments, aid, apid, ascode, adsubject,
                 start_col, end_col, state, apprice, appayment, schedules, schedule_id, schedule_doctor,
                 schedule_service, schedule_date, schedule_start, schedule_end, schedule_minutes,
                 schedule_active) = config
                cur.execute(f"SELECT {qi(scode)} code,{qi(sname)} name,{qi(specialty)} specialty,{qi(price)} price,{qi(payment)} payment FROM {qi(db)}.{qi(services)} WHERE activo=1" if db.endswith("loayza") else
                            f"SELECT {qi(scode)} code,{qi(sname)} name,{qi(specialty)} specialty,{qi(price)} price,{qi(payment)} payment FROM {qi(db)}.{qi(services)} WHERE vigente=1" if hospital == "HOSPITAL-2" else
                            f"SELECT {qi(scode)} code,{qi(sname)} name,{qi(specialty)} specialty,{qi(price)} price,{qi(payment)} payment FROM {qi(db)}.{qi(services)} WHERE is_active=1")
                services_by_code = {str(r["code"]): r for r in cur.fetchall()}
                specialties_by_name = {}
                cur.execute(f"SELECT {qi(dsubject)} subject,{qi(dname)} name,{qi(dspecialty)} specialty FROM {qi(db)}.{qi(doctors)} WHERE {qi(dactive)}=1")
                doctors_by_subject = {str(r["subject"]): r for r in cur.fetchall()}

                service_records = {}
                doctor_records = {}
                for code, item in services_by_code.items():
                    specialty_name = str(item["specialty"] or "").strip()
                    specialty_record = None
                    if specialty_name:
                        specialty_record = specialties_by_name.get(specialty_name)
                        if specialty_record is None:
                            specialty_record, _ = HospitalCatalogRecord.objects.update_or_create(
                                source_hospital=hospital, kind="specialty", source_id=specialty_name,
                                defaults={"name": specialty_name, "source_data": {"name": specialty_name}})
                            specialties_by_name[specialty_name] = specialty_record
                    data = {"code": code, "name": str(item["name"]), "specialty": str(item["specialty"] or ""),
                            "price": str(item["price"]), "paymentMode": str(item["payment"])}
                    service_records[code], _ = HospitalCatalogRecord.objects.update_or_create(
                        source_hospital=hospital, kind="service", source_id=code,
                        defaults={"name": data["name"], "source_data": data, "specialty": specialty_record})
                for subject, item in doctors_by_subject.items():
                    data = {"subject": subject, "name": str(item["name"]), "specialty": str(item["specialty"] or "")}
                    doctor_records[subject], _ = HospitalCatalogRecord.objects.update_or_create(
                        source_hospital=hospital, kind="doctor", source_id=subject,
                        defaults={"name": data["name"], "source_data": data,
                                  "specialty": specialties_by_name.get(data["specialty"])})

                cur.execute(
                    f"SELECT h.{qi(schedule_id)} id,h.{qi(schedule_doctor)} doctor_subject,"
                    f"h.{qi(schedule_service)} service_code,h.{qi(schedule_date)} schedule_date,"
                    f"h.{qi(schedule_start)} start_time,h.{qi(schedule_end)} end_time,"
                    f"h.{qi(schedule_minutes)} slot_minutes FROM {qi(db)}.{qi(schedules)} h "
                    f"JOIN {qi(db)}.{qi(doctors)} d ON d.{qi(dsubject)}=h.{qi(schedule_doctor)} "
                    f"JOIN {qi(db)}.{qi(services)} s ON s.{qi(scode)}=h.{qi(schedule_service)} "
                    f"WHERE h.{qi(schedule_active)}=1 AND h.{qi(schedule_date)} >= %s "
                    f"AND d.{qi(dactive)}=1 AND s.{qi('activo' if hospital == 'HOSPITAL-1' else 'vigente' if hospital == 'HOSPITAL-2' else 'is_active')}=1 "
                    f"ORDER BY h.{qi(schedule_date)},h.{qi(schedule_start)},h.{qi(schedule_id)}",
                    (date.today(),))
                active_schedule_ids = set()
                for row in cur.fetchall():
                    doctor_subject = str(row["doctor_subject"])
                    service_code = str(row["service_code"])
                    doctor_record = doctor_records.get(doctor_subject)
                    service_record = service_records.get(service_code)
                    if not doctor_record or not service_record:
                        raise RuntimeError(f"Schedule references nonformal catalog data in {hospital}")
                    data = {
                        "id": str(row["id"]), "doctorSubject": doctor_subject, "serviceCode": service_code,
                        "date": row["schedule_date"].isoformat(),
                        "startTime": format_clock(row["start_time"]),
                        "endTime": format_clock(row["end_time"]),
                        "slotMinutes": int(row["slot_minutes"]), "active": True,
                    }
                    active_schedule_ids.add(data["id"])
                    HospitalCatalogRecord.objects.update_or_create(
                        source_hospital=hospital, kind="schedule", source_id=data["id"],
                        defaults={"name": doctor_record.name, "source_data": data,
                                  "doctor": doctor_record, "service": service_record})
                    schedule_count += 1

                stale_schedules = HospitalCatalogRecord.objects.filter(
                    source_hospital=hospital, kind="schedule"
                ).exclude(source_id__in=active_schedule_ids)
                deleted_schedules, _ = stale_schedules.delete()
                if deleted_schedules:
                    print(f"{hospital}: removed {deleted_schedules} stale schedule snapshot(s)")

                cur.execute(
                    f"SELECT a.{qi(aid)} id,a.{qi(apid)} patient_id,p.{qi(psubject)} patient_subject,"
                    f"a.{qi(ascode)} service_code,a.{qi(adsubject)} doctor_subject,a.{qi(start_col)} starts_at,"
                    f"a.{qi(end_col)} ends_at,a.{qi(state)} state,a.{qi(apprice)} price,a.{qi(appayment)} payment "
                    f"FROM {qi(db)}.{qi(appointments)} a JOIN {qi(db)}.{qi(patients)} p ON p.{qi(pid)}=a.{qi(apid)}")
                for row in cur.fetchall():
                    source_id = str(row["id"])
                    service_code = str(row["service_code"])
                    doctor_subject = str(row["doctor_subject"])
                    doctor = doctors_by_subject.get(doctor_subject)
                    service = services_by_code.get(service_code)
                    if not doctor or not service or str(row["state"]).upper() != "CONFIRMADA":
                        raise RuntimeError(f"Appointment references nonformal catalog data in {hospital}")
                    start_at = row["starts_at"].isoformat(timespec="seconds")
                    end_at = row["ends_at"].isoformat(timespec="seconds")
                    resource_id = f"appointment-{hospital[-1]}-{source_id}"
                    resource_data = {
                        "resourceType": "Appointment", "id": resource_id, "status": "booked",
                        "serviceType": [{"text": service_code}], "start": start_at + "-05:00",
                        "end": end_at + "-05:00",
                        "participant": [{"actor": {"reference": f"Patient/{row['patient_id']}"}, "status": "accepted"}],
                    }
                    resource = Appointment.model_validate(resource_data).model_dump(mode="json", exclude_none=True)
                    source_data = {"serviceCode": service_code, "doctorSubject": doctor_subject,
                                   "start": start_at, "end": end_at, "status": "CONFIRMADA",
                                   "paymentMode": str(row["payment"]), "price": str(row["price"]), "currency": "PEN"}
                    fingerprint = {"sourceHospital": hospital, "sourceSubject": str(row["patient_subject"]),
                                   "sourcePatientId": str(row["patient_id"]), "sourceRecordId": source_id,
                                   "sourceVersionId": "1", "resource": resource}
                    record, created = ClinicalResource.objects.update_or_create(
                        source_hospital=hospital, resource_type="Appointment", source_record_id=source_id,
                        source_version_id="1",
                        defaults={"source_user_subject": str(row["patient_subject"]),
                                  "source_patient_id": str(row["patient_id"]), "resource_id": resource_id,
                                  "idempotency_key": f"sample-{hospital.lower()}-appointment-{source_id}",
                                  "normalized_resource": resource, "original_source_data": source_data,
                                  "payload_sha256": json_hash(fingerprint)})
                    ClinicalResourceHead.objects.update_or_create(
                        source_hospital=hospital, resource_type="Appointment", source_record_id=source_id,
                        defaults={"record": record})
                    count += 1
                print(f"{hospital}: formal doctors={len(doctors_by_subject)}, services={len(services_by_code)}")
    print(f"CENTRAL_APPOINTMENT_SNAPSHOTS={count}")
    if count != 100:
        raise RuntimeError(f"Expected 100 appointment snapshots; wrote {count}")
    print(f"CENTRAL_ACTIVE_FUTURE_SCHEDULES={schedule_count}")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        sys.exit(1)
