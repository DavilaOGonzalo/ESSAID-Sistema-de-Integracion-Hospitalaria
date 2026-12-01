"""Create fixed weekly availability blocks in the three hospital databases.

Schedules use the existing per-date hospital schema, so each weekly shift is
expanded into dated rows for a 12-week booking horizon. Default mode is a
read-only plan; --execute inserts or safely normalizes rows transactionally.
"""
from __future__ import annotations

import argparse
import os
from collections import defaultdict
from datetime import date, datetime, time, timedelta

import pymysql


HOSPITALS = [
    {
        "label": "HOSPITAL-1", "db": "hospital_nacional_arzobispo_loayza",
        "doctors": ("profesional_medico", "id_profesional", "identidad_profesional", "nombre_profesional", "especialidad_profesional", "habilitado"),
        "services": ("servicio_medico", "id_servicio", "codigo_servicio", "especialidad", "activo"),
        "assignments": ("asignacion_profesional", "id_profesional", "id_servicio"),
        "schedules": ("medico_horario", "id_horario", "doctor_subject", "codigo_servicio", "fecha", "hora_inicio", "hora_fin", "duracion_minutos", "activo"),
        "appointments": ("citas_medicas", "inicio"),
    },
    {
        "label": "HOSPITAL-2", "db": "hospital_nacional_cayetano_heredia",
        "doctors": ("personal_facultativo", "facultativo_id", "sujeto_facultativo", "nombres_facultativo", "rama_medica", "vigente_medico"),
        "services": ("prestaciones", "id_prestacion", "codigo_serv", "area_especialidad", "vigente"),
        "assignments": ("facultativo_prestacion", "facultativo_id", "id_prestacion"),
        "schedules": ("doctor_calendar", "calendar_id", "medico_sub", "prestacion_codigo", "dia", "desde", "hasta", "slot_min", "habilitado"),
        "appointments": ("citas_h2", "inicio_cita"),
    },
    {
        "label": "HOSPITAL-3", "db": "hospital_nacional_dos_de_mayo",
        "doctors": ("medical_practitioners", "practitioner_id", "identity_subject", "full_name", "specialty_name", "is_enabled"),
        "services": ("medical_services", "service_id", "service_code", "specialty_name", "is_active"),
        "assignments": ("practitioner_assignments", "practitioner_id", "service_id"),
        "schedules": ("practitioner_schedules", "schedule_id", "practitioner_subject", "service_code", "schedule_date", "start_at", "end_at", "slot_length", "enabled"),
        "appointments": ("medical_appointments", "starts_at"),
    },
]

PATTERNS = [
    ((0, 2, 4), time(7), time(11), "lunes, miércoles y viernes, 07:00–11:00"),
    ((1, 3, 5), time(7), time(11), "martes, jueves y sábado, 07:00–11:00"),
    ((0, 1, 3), time(7), time(11), "lunes, martes y jueves, 07:00–11:00"),
    ((2, 4, 5), time(7), time(11), "miércoles, viernes y sábado, 07:00–11:00"),
]

# Exact prior patterns created by the first version of this tool. They let the
# normalizer reject unrelated or manually edited schedules before any writes.
LEGACY_PATTERNS = [
    ((0, 1, 2), time(7), time(11)),
    ((1, 3), time(8), time(12)),
    ((0, 2, 4), time(13), time(17)),
    ((1, 3, 5), time(14), time(18)),
]


def qi(value: str) -> str:
    return "`" + value.replace("`", "``") + "`"


def as_clock(value):
    if isinstance(value, timedelta):
        seconds = int(value.total_seconds())
        hours, remainder = divmod(seconds, 3600)
        minutes, seconds = divmod(remainder, 60)
        return time(hours, minutes, seconds)
    return value


def next_monday_after(day: date) -> date:
    days = (7 - day.weekday()) % 7 or 7
    return day + timedelta(days=days)


def select_plan(cur, cfg, weeks):
    db = cfg["db"]
    dt, did, dsubject, dname, dspecialty, dactive = cfg["doctors"]
    st, sid, scode, sspecialty, sactive = cfg["services"]
    at, adoctor, aservice = cfg["assignments"]
    schedule, schedule_id, schedule_doc, schedule_service, schedule_day, schedule_start, schedule_end, schedule_minutes, schedule_active = cfg["schedules"]
    appointments, appointment_start = cfg["appointments"]

    cur.execute(f"SELECT MAX(DATE({qi(appointment_start)})) AS latest FROM {qi(db)}.{qi(appointments)}")
    latest_appointment = cur.fetchone()["latest"]
    anchor = max(date.today(), latest_appointment or date.today())
    start_day = next_monday_after(anchor)
    end_day = start_day + timedelta(weeks=weeks)

    cur.execute(
        f"SELECT d.{qi(dsubject)} AS subject,d.{qi(dname)} AS name,d.{qi(dspecialty)} AS specialty,"
        f"s.{qi(scode)} AS service_code,s.{qi(sspecialty)} AS service_specialty "
        f"FROM {qi(db)}.{qi(at)} a JOIN {qi(db)}.{qi(dt)} d ON d.{qi(did)}=a.{qi(adoctor)} "
        f"JOIN {qi(db)}.{qi(st)} s ON s.{qi(sid)}=a.{qi(aservice)} "
        f"WHERE d.{qi(dactive)}=1 AND s.{qi(sactive)}=1 "
        f"ORDER BY d.{qi(dsubject)},s.{qi(scode)}")
    options = defaultdict(list)
    names = {}
    specialties = {}
    for row in cur.fetchall():
        subject = str(row["subject"])
        names[subject] = str(row["name"])
        specialties[subject] = str(row["specialty"] or "").strip().casefold()
        options[subject].append((str(row["service_code"]), str(row["service_specialty"] or "").strip().casefold()))
    if not names:
        raise RuntimeError(f"No active doctor/service assignments in {db}")

    doctors = []
    for subject in sorted(names):
        assigned = options[subject]
        matching = [code for code, specialty in assigned if specialty and specialty == specialties[subject]]
        service_code = sorted(matching or [code for code, _ in assigned])[0]
        doctors.append((subject, names[subject], service_code))

    plan = []
    for index, (subject, name, service_code) in enumerate(doctors):
        weekdays, start_time, end_time, label = PATTERNS[index % len(PATTERNS)]
        for week in range(weeks):
            monday = start_day + timedelta(weeks=week)
            for weekday in weekdays:
                day = monday + timedelta(days=weekday)
                if day >= end_day:
                    continue
                plan.append((subject, service_code, day, start_time, end_time, 30, name, label))

    # Existing confirmed appointments and schedule rows must never be shifted or overlapped.
    for subject, service_code, day, start_time, end_time, _minutes, name, _label in plan:
        start_at = datetime.combine(day, start_time)
        end_at = datetime.combine(day, end_time)
        cur.execute(
            f"SELECT COUNT(*) AS n FROM {qi(db)}.{qi(appointments)} "
            f"WHERE {qi(appointment_start)} < %s AND DATE_ADD({qi(appointment_start)},INTERVAL 30 MINUTE) > %s",
            (end_at, start_at),
        )
        if cur.fetchone()["n"]:
            raise RuntimeError(f"Generated shift overlaps an appointment in {db}: {name} {day}")
        cur.execute(
            f"SELECT {qi(schedule_id)} AS id,{qi(schedule_service)} AS service_code "
            f"FROM {qi(db)}.{qi(schedule)} WHERE {qi(schedule_doc)}=%s AND {qi(schedule_day)}=%s "
            f"AND {qi(schedule_active)}=1 AND {qi(schedule_start)} < %s AND {qi(schedule_end)} > %s",
            (subject, day, end_time, start_time),
        )
        overlaps = cur.fetchall()
        if any(str(row["service_code"]) != service_code for row in overlaps):
            raise RuntimeError(f"Generated shift overlaps another service schedule in {db}: {name} {day}")
        if len(overlaps) > 1:
            raise RuntimeError(f"Multiple overlapping active schedules already exist in {db}: {name} {day}")
    return doctors, plan, start_day, end_day


def make_plan(doctors, start_day, weeks, patterns):
    plan = []
    for index, (subject, name, service_code) in enumerate(doctors):
        weekdays, start_time, end_time, *label = patterns[index % len(patterns)]
        for week in range(weeks):
            monday = start_day + timedelta(weeks=week)
            for weekday in weekdays:
                plan.append((subject, service_code, monday + timedelta(days=weekday),
                             start_time, end_time, 30, name, label[0] if label else "legacy"))
    return plan


def normalize_existing(cur, cfg, doctors, desired_plan, start_day, end_day, weeks):
    """Convert only the exact active rows created by the previous generator."""
    db = cfg["db"]
    schedule, schedule_id, doc_col, service_col, day_col, start_col, end_col, minutes_col, active_col = cfg["schedules"]
    existing_patterns = make_plan(doctors, start_day, weeks,
                                   [(days, start, end, "legacy") for days, start, end in LEGACY_PATTERNS])
    expected_legacy = {(r[0], r[1], r[2], r[3], r[4], r[5]) for r in existing_patterns}
    expected_desired = {(r[0], r[1], r[2], r[3], r[4], r[5]) for r in desired_plan}
    cur.execute(
        f"SELECT {qi(doc_col)} doctor,{qi(service_col)} service,{qi(day_col)} day,"
        f"{qi(start_col)} start_time,{qi(end_col)} end_time,{qi(minutes_col)} minutes "
        f"FROM {qi(db)}.{qi(schedule)} WHERE {qi(active_col)}=1 AND {qi(day_col)} >= %s AND {qi(day_col)} < %s",
        (start_day, end_day),
    )
    current = {(str(r["doctor"]), str(r["service"]), r["day"], as_clock(r["start_time"]), as_clock(r["end_time"]), int(r["minutes"])) for r in cur.fetchall()}
    if current == expected_desired:
        print(f"  Patrón ya normalizado; sin cambios en {db}.")
        return 0, 0
    if current != expected_legacy:
        raise RuntimeError(f"Se aborta: horarios activos en {db} no coinciden exactamente con los generados previamente (actual={len(current)}, esperado={len(expected_legacy)}).")

    desired_by_doctor_day = {(r[0], r[2]): r for r in desired_plan}
    doctor_subjects = [d[0] for d in doctors]
    cur.execute(
        f"SELECT {qi(schedule_id)} id,{qi(doc_col)} doctor,{qi(service_col)} service,{qi(day_col)} day "
        f"FROM {qi(db)}.{qi(schedule)} WHERE {qi(doc_col)} IN ({','.join(['%s'] * len(doctor_subjects))}) "
        f"AND {qi(day_col)} >= %s AND {qi(day_col)} < %s AND {qi(active_col)}=1",
        (*doctor_subjects, start_day, end_day),
    )
    rows = cur.fetchall()
    changed = inserted = 0
    desired_keys = set(desired_by_doctor_day)
    for row in rows:
        key = (str(row["doctor"]), row["day"])
        if key not in desired_keys:
            cur.execute(f"UPDATE {qi(db)}.{qi(schedule)} SET {qi(active_col)}=0 WHERE {qi(schedule_id)}=%s", (row["id"],))
            changed += 1
    for (subject, day), target in desired_by_doctor_day.items():
        _subject, service_code, _day, start_time, end_time, minutes, _name, _label = target
        cur.execute(
            f"SELECT {qi(schedule_id)} id FROM {qi(db)}.{qi(schedule)} WHERE {qi(doc_col)}=%s AND {qi(day_col)}=%s "
            f"AND {qi(service_col)}=%s AND {qi(active_col)}=1 ORDER BY {qi(schedule_id)} LIMIT 1",
            (subject, day, service_code),
        )
        match = cur.fetchone()
        if match:
            cur.execute(
                f"UPDATE {qi(db)}.{qi(schedule)} SET {qi(start_col)}=%s,{qi(end_col)}=%s,{qi(minutes_col)}=%s,{qi(active_col)}=1 "
                f"WHERE {qi(schedule_id)}=%s",
                (start_time, end_time, minutes, match["id"]),
            )
            changed += 1
        else:
            cur.execute(
                f"INSERT INTO {qi(db)}.{qi(schedule)} "
                f"({qi(doc_col)},{qi(service_col)},{qi(day_col)},{qi(start_col)},{qi(end_col)},{qi(minutes_col)},{qi(active_col)}) "
                "VALUES (%s,%s,%s,%s,%s,%s,1)",
                (subject, service_code, day, start_time, end_time, minutes),
            )
            inserted += 1
    return changed, inserted


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--weeks", type=int, default=12)
    parser.add_argument("--execute", action="store_true", help="Write the dated weekly shifts transactionally.")
    parser.add_argument("--normalize-existing", action="store_true", help="Safely replace the exact previous generated patterns with the selected weekdays, 07:00–11:00.")
    args = parser.parse_args()
    if args.weeks < 1 or args.weeks > 52:
        raise RuntimeError("--weeks must be between 1 and 52")
    password = os.getenv("ESSAID_DB_PASSWORD")
    if password is None:
        raise RuntimeError("Set ESSAID_DB_PASSWORD in the environment")
    conn = pymysql.connect(host=os.getenv("DB_HOST", "127.0.0.1"), port=int(os.getenv("DB_PORT", "3307")),
                           user=os.getenv("DB_USER", "root"), password=password, charset="utf8mb4",
                           autocommit=False, cursorclass=pymysql.cursors.DictCursor)
    try:
        total_doctors = total_rows = 0
        with conn.cursor() as cur:
            for cfg in HOSPITALS:
                doctors, _plan, start_day, end_day = select_plan(cur, cfg, args.weeks)
                plan = make_plan(doctors, start_day, args.weeks, PATTERNS)
                total_doctors += len(doctors)
                total_rows += len(plan)
                print(f"{cfg['label']} {cfg['db']}: doctors={len(doctors)}, shifts={len(plan)}, window={start_day}..{end_day - timedelta(days=1)}")
                for index, (_subject, name, _service) in enumerate(doctors):
                    print(f"  {name}: {PATTERNS[index % len(PATTERNS)][3]}")
                if args.execute and args.normalize_existing:
                    changed, inserted = normalize_existing(cur, cfg, doctors, plan, start_day, end_day, args.weeks)
                    print(f"  {cfg['label']}: filas actualizadas/desactivadas={changed}, insertadas={inserted}")
                elif args.execute:
                    schedule, _id, schedule_doc, schedule_service, schedule_day, schedule_start, schedule_end, schedule_minutes, schedule_active = cfg["schedules"]
                    for subject, service_code, day, start_time, end_time, minutes, _name, _label in plan:
                        cur.execute(
                            f"INSERT IGNORE INTO {qi(cfg['db'])}.{qi(schedule)} "
                            f"({qi(schedule_doc)},{qi(schedule_service)},{qi(schedule_day)},{qi(schedule_start)},{qi(schedule_end)},{qi(schedule_minutes)},{qi(schedule_active)}) "
                            "VALUES (%s,%s,%s,%s,%s,%s,1)",
                            (subject, service_code, day, start_time, end_time, minutes),
                        )
        if args.execute:
            conn.commit()
            print(f"INSERTED_OR_EXISTING_WEEKLY_SHIFTS={total_rows}")
        else:
            conn.rollback()
            print(f"DRY_RUN_ONLY doctors={total_doctors} shifts={total_rows}; use --execute to insert")
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


if __name__ == "__main__":
    main()
