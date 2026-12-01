"""Read-only inventory of demo-like values in the four ESSAID MariaDB schemas."""
import getpass
import json
import re
from pathlib import Path

import pymysql

ROOT = Path(__file__).resolve().parents[1]
TERMS = re.compile(r"demo|demostraci[oó]n|prueba|fictici|dummy|\btest\b", re.I)
DATABASES = ("bd_essaid_central", "hospital_nacional_arzobispo_loayza",
             "hospital_nacional_cayetano_heredia", "hospital_nacional_dos_de_mayo")


def ident(value):
    return "`" + value.replace("`", "``") + "`"


def main():
    password = getpass.getpass("Contraseña de MariaDBEssaid (3307): ")
    conn = pymysql.connect(host="127.0.0.1", port=3307, user="root", password=password,
                           charset="utf8mb4", cursorclass=pymysql.cursors.DictCursor,
                           read_timeout=10, write_timeout=10)
    results = []
    with conn:
        with conn.cursor() as cur:
            cur.execute("SELECT TABLE_SCHEMA,TABLE_NAME,COLUMN_NAME FROM information_schema.COLUMNS "
                        "WHERE TABLE_SCHEMA IN (%s,%s,%s,%s) AND DATA_TYPE IN "
                        "('char','varchar','tinytext','text','mediumtext','longtext')",
                        DATABASES)
            cols = cur.fetchall()
            for item in cols:
                schema, table, column = item["TABLE_SCHEMA"], item["TABLE_NAME"], item["COLUMN_NAME"]
                cur.execute("SELECT COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE "
                            "WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s AND CONSTRAINT_NAME='PRIMARY' "
                            "ORDER BY ORDINAL_POSITION", (schema, table))
                pks = [r["COLUMN_NAME"] for r in cur.fetchall()]
                pk_expr = ("CONCAT_WS('|'," + ",".join(ident(k) for k in pks) + ")") if pks else "'<sin PK>'"
                sql = (f"SELECT {pk_expr} AS row_key,{ident(column)} AS matched_value FROM "
                       f"{ident(schema)}.{ident(table)} WHERE LOWER(CAST({ident(column)} AS CHAR)) "
                       "REGEXP 'demo|demostraci|prueba|fictici|dummy|test' LIMIT 500")
                cur.execute(sql)
                for row in cur.fetchall():
                    value = str(row["matched_value"])
                    results.append({"database": schema, "table": table, "key": row["row_key"],
                                    "column": column, "matched_value": value[:180]})
    out = ROOT / ".local-runtime" / "cleanup-inventory.json"
    out.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Coincidencias: {len(results)}; inventario guardado en {out}")
    for row in results:
        print(f"{row['database']}.{row['table']} PK={row['key']} {row['column']}={row['matched_value']}")


if __name__ == "__main__":
    main()
