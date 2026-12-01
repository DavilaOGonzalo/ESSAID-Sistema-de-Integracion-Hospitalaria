"""Inventory and remove rows whose text explicitly marks them as demo/test data.

Default mode is read-only and writes a row-key inventory under .local-runtime.
--execute applies the same plan after the operator has a verified database dump.
FK dependents are included recursively so cleanup does not leave broken links.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import sys
from collections import defaultdict
from pathlib import Path

import pymysql

ROOT = Path(__file__).resolve().parents[1]
DBS = ("bd_essaid_central", "hospital_nacional_arzobispo_loayza",
       "hospital_nacional_cayetano_heredia", "hospital_nacional_dos_de_mayo")
PATTERN = re.compile(r"demo|demostraci[oó]n|prueba|fictici|dummy|\btest\b", re.I)
OFFICIAL_SITES = {
    "hospital_nacional_arzobispo_loayza": (
        ("sede_hospitalaria", "id_sede", 1, {"codigo_sede": "HNL-SEDE-01", "nombre_sede": "Hospital Nacional Arzobispo Loayza", "direccion_sede": "Av. Alfonso Ugarte 848, Cercado de Lima"}),
        ("consultorio", "id_consultorio", 1, {"codigo_consultorio": "HNL-CONS-01", "nombre_consultorio": "Consultorio de medicina especializada"}),
    ),
    "hospital_nacional_cayetano_heredia": (
        ("sucursales", "sucursal_id", 1, {"clave_sucursal": "HCH-SEDE-01", "rotulo_sucursal": "Hospital Nacional Cayetano Heredia", "ubicacion_sucursal": "Av. Honorio Delgado 262, San Martín de Porres, Lima"}),
        ("ambientes_atencion", "ambiente_id", 1, {"clave_ambiente": "HCH-CONS-01", "rotulo_ambiente": "Consultorio de medicina especializada"}),
    ),
    "hospital_nacional_dos_de_mayo": (
        ("hospital_sites", "site_id", 1, {"site_code": "HDM-SEDE-01", "site_name": "Hospital Nacional Dos de Mayo", "site_address": "Av. Miguel Grau cuadra 13, Cercado de Lima"}),
        ("consulting_rooms", "room_id", 1, {"room_code": "HDM-CONS-01", "room_name": "Consultorio de medicina especializada"}),
    ),
}


def qi(value):
    return "`" + value.replace("`", "``") + "`"


def plan_schema(cur, db):
    cur.execute("SELECT TABLE_NAME,COLUMN_NAME,DATA_TYPE FROM information_schema.COLUMNS "
                "WHERE TABLE_SCHEMA=%s ORDER BY TABLE_NAME,ORDINAL_POSITION", (db,))
    columns = defaultdict(list)
    for row in cur.fetchall():
        columns[row["TABLE_NAME"]].append((row["COLUMN_NAME"], row["DATA_TYPE"]))
    cur.execute("SELECT TABLE_NAME,COLUMN_NAME,ORDINAL_POSITION FROM information_schema.KEY_COLUMN_USAGE "
                "WHERE TABLE_SCHEMA=%s AND CONSTRAINT_NAME='PRIMARY' ORDER BY TABLE_NAME,ORDINAL_POSITION", (db,))
    pks = defaultdict(list)
    for row in cur.fetchall():
        pks[row["TABLE_NAME"]].append(row["COLUMN_NAME"])
    cur.execute("SELECT TABLE_NAME,COLUMN_NAME,REFERENCED_TABLE_NAME,REFERENCED_COLUMN_NAME,CONSTRAINT_NAME "
                "FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=%s AND REFERENCED_TABLE_SCHEMA=%s "
                "AND REFERENCED_TABLE_NAME IS NOT NULL ORDER BY CONSTRAINT_NAME,ORDINAL_POSITION", (db, db))
    grouped = defaultdict(list)
    for row in cur.fetchall():
        grouped[(row["TABLE_NAME"], row["CONSTRAINT_NAME"], row["REFERENCED_TABLE_NAME"])].append(
            (row["COLUMN_NAME"], row["REFERENCED_COLUMN_NAME"]))
    fks = [(child, tuple(pair[0] for pair in pairs), parent, tuple(pair[1] for pair in pairs))
           for (child, _name, parent), pairs in grouped.items()]
    selected = defaultdict(set)
    for table, cols in columns.items():
        text_cols = [name for name, typ in cols if typ in {
            "char", "varchar", "tinytext", "text", "mediumtext", "longtext", "enum", "set"}]
        if not text_cols or not pks[table]:
            continue
        # These demo-labeled rooms/sites are shared by formal catalog assignments.
        # They are normalized to the official hospital location during --execute,
        # so their references must not be recursively deleted.
        if db in OFFICIAL_SITES and table in {item[0] for item in OFFICIAL_SITES[db]}:
            continue
        pk_sql = ",".join(qi(c) for c in pks[table])
        where = " OR ".join(f"LOWER(CAST({qi(c)} AS CHAR)) REGEXP %s" for c in text_cols)
        cur.execute(f"SELECT {pk_sql} FROM {qi(db)}.{qi(table)} WHERE {where}", [PATTERN.pattern] * len(text_cols))
        selected[table].update(tuple(row[c] for c in pks[table]) for row in cur.fetchall())

    # Add every row that references an already selected row, transitively.
    changed = True
    while changed:
        changed = False
        for child, child_cols, parent, parent_cols in fks:
            if not selected[parent] or not pks[child]:
                continue
            cur.execute(f"SELECT {','.join(qi(c) for c in pks[child] + list(child_cols))} FROM {qi(db)}.{qi(child)}")
            for row in cur.fetchall():
                fkval = tuple(row[c] for c in child_cols)
                if fkval in selected[parent]:
                    pkval = tuple(row[c] for c in pks[child])
                    if pkval not in selected[child]:
                        selected[child].add(pkval)
                        changed = True
    return columns, pks, fks, selected


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--execute", action="store_true")
    args = parser.parse_args()
    password = os.environ.get("ESSAID_DB_PASSWORD")
    if password is None:
        raise RuntimeError("Set ESSAID_DB_PASSWORD in the environment.")
    conn = pymysql.connect(host=os.getenv("DB_HOST", "127.0.0.1"), port=int(os.getenv("DB_PORT", "3307")),
                           user=os.getenv("DB_USER", "root"), password=password, charset="utf8mb4",
                           autocommit=True, cursorclass=pymysql.cursors.DictCursor)
    all_plans = {}
    try:
        with conn.cursor() as cur:
            for db in DBS:
                if args.execute and db in OFFICIAL_SITES:
                    for table, pk, value, updates in OFFICIAL_SITES[db]:
                        assignments = ",".join(f"{qi(col)}=%s" for col in updates)
                        cur.execute(f"UPDATE {qi(db)}.{qi(table)} SET {assignments} WHERE {qi(pk)}=%s",
                                    [*updates.values(), value])
                columns, pks, fks, selected = plan_schema(cur, db)
                all_plans[db] = {t: sorted(rows, key=repr) for t, rows in selected.items() if rows}
                total = sum(len(rows) for rows in selected.values())
                print(f"{db}: {total} rows across {len(all_plans[db])} tables")
                for table, rows in sorted(all_plans[db].items()):
                    print(f"  {table}: {len(rows)}")
                if args.execute and total:
                    cur.execute("SET FOREIGN_KEY_CHECKS=0")
                    try:
                        cur.execute("START TRANSACTION")
                        for table, rows in sorted(all_plans[db].items()):
                            keycols = pks[table]
                            where = " AND ".join(f"{qi(c)}=%s" for c in keycols)
                            cur.executemany(f"DELETE FROM {qi(db)}.{qi(table)} WHERE {where}", rows)
                            if cur.rowcount != len(rows):
                                raise RuntimeError(f"Concurrent changes detected in {db}.{table}; rollback required")
                        cur.execute("COMMIT")
                    except Exception:
                        cur.execute("ROLLBACK")
                        raise
                    finally:
                        cur.execute("SET FOREIGN_KEY_CHECKS=1")
            out = ROOT / ".local-runtime" / "cleanup-execution-plan.json"
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_text(json.dumps(all_plans, default=str, indent=2), encoding="utf-8")
            print(("Deleted planned rows; " if args.execute else "Read-only plan saved to ") + str(out))
    finally:
        conn.close()


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        sys.exit(1)
