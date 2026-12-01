"""Create exactly 100 future confirmed appointments across official hospitals.

Appointments are assigned round-robin to every patient in each hospital and
only to active doctor/service assignments. Every appointment has a matching
availability schedule row and a unique operation reference.
"""
from __future__ import annotations

import os
import sys
import uuid
from datetime import date, datetime, time, timedelta

import pymysql

HOSPITALS = [
    {
        "db": "hospital_nacional_arzobispo_loayza", "count": 34,
        "patients": ("pacientes", "id_paciente"),
        "services": ("servicio_medico", "id_servicio", "codigo_servicio", "activo", "precio", "modalidad_pago"),
        "doctors": ("profesional_medico", "id_profesional", "identidad_profesional", "habilitado"),
        "assignments": ("asignacion_profesional", "id_profesional", "id_servicio"),
        "schedules": ("medico_horario", "id_horario", "doctor_subject", "codigo_servicio", "fecha", "hora_inicio", "hora_fin", "duracion_minutos", "activo"),
        "appointments": ("citas_medicas", "id_paciente", "codigo_servicio", "id_horario", "doctor_subject", "inicio", "fin", "tarifa_aplicada", "modalidad_pago", "estado", "reservada_en", "vence_reserva", "referencia_operacion"),
    },
    {
        "db": "hospital_nacional_cayetano_heredia", "count": 33,
        "patients": ("pacientes_h2", "paciente_id"),
        "services": ("prestaciones", "id_prestacion", "codigo_serv", "vigente", "tarifa", "forma_pago"),
        "doctors": ("personal_facultativo", "facultativo_id", "sujeto_facultativo", "vigente_medico"),
        "assignments": ("facultativo_prestacion", "facultativo_id", "id_prestacion"),
        "schedules": ("doctor_calendar", "calendar_id", "medico_sub", "prestacion_codigo", "dia", "desde", "hasta", "slot_min", "habilitado"),
        "appointments": ("citas_h2", "paciente_id", "prestacion_codigo", "calendar_id", "medico_sub", "inicio_cita", "fin_cita", "tarifa_cobrada", "forma_pago", "situacion", "reservada", "vence_reserva", "operation_uuid"),
    },
    {
        "db": "hospital_nacional_dos_de_mayo", "count": 33,
        "patients": ("registro_paciente", "codigo"),
        "services": ("medical_services", "service_id", "service_code", "is_active", "price", "payment_mode"),
        "doctors": ("medical_practitioners", "practitioner_id", "identity_subject", "is_enabled"),
        "assignments": ("practitioner_assignments", "practitioner_id", "service_id"),
        "schedules": ("practitioner_schedules", "schedule_id", "practitioner_subject", "service_code", "schedule_date", "start_at", "end_at", "slot_length", "enabled"),
        "appointments": ("medical_appointments", "patient_code", "service_code", "schedule_id", "practitioner_subject", "starts_at", "ends_at", "price_snapshot", "payment_option", "appointment_state", "reserved_at", "hold_until", "operation_ref"),
    },
]


def qi(text):
    return "`" + text.replace("`", "``") + "`"


def add_for_hospital(cur, cfg):
    db = cfg["db"]
    pt, patient_id = cfg["patients"]
    st, sid, scode, sactive, price, payment = cfg["services"]
    dt, did, dsubject, dactive = cfg["doctors"]
    at, adid, asid = cfg["assignments"]
    schedule, schedule_id, schedule_doc, schedule_service, day, start, end, minutes, sched_active = cfg["schedules"]
    appointment, ap_patient, ap_service, ap_schedule, ap_doc, ap_start, ap_end, ap_price, ap_payment, state, reserved, hold, opref = cfg["appointments"]

    cur.execute(f"SELECT `{patient_id}` FROM {qi(db)}.{qi(pt)} ORDER BY `{patient_id}`")
    patients = [row[0] for row in cur.fetchall()]
    if not patients:
        raise RuntimeError(f"No patients exist in {db}; refusing to fabricate patient records")
    cur.execute(f"SELECT COUNT(*) FROM {qi(db)}.{qi(appointment)}")
    if cur.fetchone()[0]:
        raise RuntimeError(f"Appointments already exist in {db}; refusing to append duplicates")

    cur.execute(
        f"SELECT d.`{dsubject}`,s.`{scode}`,s.`{price}`,s.`{payment}` "
        f"FROM {qi(db)}.{qi(at)} a "
        f"JOIN {qi(db)}.{qi(dt)} d ON d.`{did}`=a.`{adid}` "
        f"JOIN {qi(db)}.{qi(st)} s ON s.`{sid}`=a.`{asid}` "
        f"WHERE d.`{dactive}`=1 AND s.`{sactive}`=1 "
        f"AND s.`{payment}` IN ('IN_PERSON','POST_SERVICE','INSURANCE') "
        f"ORDER BY s.`{scode}`,d.`{dsubject}`")
    pairs = cur.fetchall()
    if not pairs:
        raise RuntimeError(f"No enabled formal doctor/service assignments in {db}")
    if len(pairs) > cfg["count"]:
        pairs = pairs[:cfg["count"]]

    base_day = date(2027, 1, 4)
    slot_duration = 30
    inserted_schedules = []
    for index, pair in enumerate(pairs):
        doctor, service_code, fee, payment_mode = pair
        schedule_day = base_day + timedelta(days=index * 3)
        cur.execute(
            f"INSERT INTO {qi(db)}.{qi(schedule)} "
            f"(`{schedule_doc}`,`{schedule_service}`,`{day}`,`{start}`,`{end}`,`{minutes}`,`{sched_active}`) "
            "VALUES (%s,%s,%s,%s,%s,%s,1)",
            (doctor, service_code, schedule_day, time(8, 0), time(18, 0), slot_duration))
        inserted_schedules.append((cur.lastrowid, doctor, service_code, fee, payment_mode, schedule_day))

    rows = []
    for index in range(cfg["count"]):
        schedule_index = index % len(inserted_schedules)
        slot_index = index // len(inserted_schedules)
        schedule_row = inserted_schedules[schedule_index]
        schedule_key, doctor, service_code, fee, payment_mode, schedule_day = schedule_row
        if slot_index >= (10 * 60 // slot_duration):
            raise RuntimeError(f"Schedule capacity exceeded in {db}")
        start_at = datetime.combine(schedule_day, time(8, 0)) + timedelta(minutes=slot_index * slot_duration)
        end_at = start_at + timedelta(minutes=slot_duration)
        patient = patients[index % len(patients)]
        ref = f"ESSAID-{db[-1].upper()}-{uuid.uuid4()}"
        rows.append((patient, service_code, schedule_key, doctor, start_at, end_at, fee,
                     payment_mode, "CONFIRMADA", datetime.now(), start_at, ref))

    cols = (ap_patient, ap_service, ap_schedule, ap_doc, ap_start, ap_end, ap_price,
            ap_payment, state, reserved, hold, opref)
    cur.executemany(
        f"INSERT INTO {qi(db)}.{qi(appointment)} ({','.join(qi(c) for c in cols)}) "
        f"VALUES ({','.join(['%s'] * len(cols))})", rows)
    if cur.rowcount != cfg["count"]:
        raise RuntimeError(f"Inserted {cur.rowcount} instead of {cfg['count']} in {db}")
    return len(patients), len(pairs), len(inserted_schedules), cur.rowcount


def main():
    password = os.environ.get("ESSAID_DB_PASSWORD")
    if password is None:
        raise RuntimeError("Set ESSAID_DB_PASSWORD in the environment")
    conn = pymysql.connect(host=os.getenv("DB_HOST", "127.0.0.1"), port=int(os.getenv("DB_PORT", "3307")),
                           user=os.getenv("DB_USER", "root"), password=password, charset="utf8mb4",
                           autocommit=False)
    try:
        summary = []
        with conn.cursor() as cur:
            for cfg in HOSPITALS:
                result = add_for_hospital(cur, cfg)
                summary.append((cfg["db"], *result))
        conn.commit()
        total = sum(row[-1] for row in summary)
        if total < 100:
            raise RuntimeError(f"Only {total} appointments generated; requested at least 100")
        for db, patients, doctor_services, schedules, appts in summary:
            print(f"{db}: patients={patients}; doctor/service pairs={doctor_services}; schedules={schedules}; appointments={appts}")
        print(f"TOTAL_APPOINTMENTS={total}")
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        sys.exit(1)
