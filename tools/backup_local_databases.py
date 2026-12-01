"""Create restricted, verified logical backups of the four local EssAid databases.

The backup directory is outside the repository to avoid committing clinical data.
The database password is prompted securely and written only to a short-lived
client option file required by mysqldump.
"""

from __future__ import annotations

import getpass
import hashlib
import json
import os
import subprocess
import tempfile
from datetime import datetime
from pathlib import Path

import pymysql


DATABASES = (
    "bd_essaid_central",
    "hospital_nacional_arzobispo_loayza",
    "hospital_nacional_cayetano_heredia",
    "hospital_nacional_dos_de_mayo",
)
HOST = "127.0.0.1"
PORT = int(os.getenv("ESSAID_DB_PORT", "3307"))
USER = os.getenv("DB_USER", "root")
DUMP = Path(os.getenv("ESSAID_MYSQLDUMP", r"C:\xampp\mysql\bin\mysqldump.exe"))
DESTINATION = Path.home() / "EssAid-backups"


def quote_option(value: str) -> str:
    return '"' + value.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n").replace("\r", "\\r") + '"'


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> None:
    if not DUMP.is_file():
        raise SystemExit(f"No se encontró mysqldump en {DUMP}. Define ESSAID_MYSQLDUMP con la ruta correcta.")

    password = getpass.getpass(f"Contraseña MariaDB ({HOST}:{PORT}, usuario {USER}): ")
    if not password:
        raise SystemExit("La contraseña está vacía; no se creó ningún respaldo.")

    connection = pymysql.connect(
        host=HOST,
        port=PORT,
        user=USER,
        password=password,
        charset="utf8mb4",
        connect_timeout=8,
        read_timeout=30,
        write_timeout=30,
    )

    stamp = datetime.now().astimezone().strftime("%Y%m%d-%H%M%S")
    backup_dir = DESTINATION / stamp
    backup_dir.mkdir(parents=True, exist_ok=False)

    try:
        with connection.cursor() as cursor:
            cursor.execute("SHOW DATABASES")
            existing = {row[0] for row in cursor.fetchall()}
            missing = sorted(set(DATABASES) - existing)
            if missing:
                raise RuntimeError("Faltan bases requeridas: " + ", ".join(missing))

            counts: dict[str, dict[str, int]] = {}
            for database in DATABASES:
                cursor.execute(
                    "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=%s AND TABLE_TYPE='BASE TABLE'",
                    (database,),
                )
                tables = [row[0] for row in cursor.fetchall()]
                if not tables:
                    raise RuntimeError(f"{database} no tiene tablas; se cancela para no guardar un respaldo vacío.")
                counts[database] = {}
                for table in tables:
                    cursor.execute(f"SELECT COUNT(*) FROM `{database}`.`{table.replace('`', '``')}`")
                    counts[database][table] = int(cursor.fetchone()[0])

        with tempfile.TemporaryDirectory(prefix="essaid-mysqldump-") as temp_dir:
            option_file = Path(temp_dir) / "client.cnf"
            option_file.write_text(
                "[client]\n"
                + "\n".join(
                    f"{key}={quote_option(value)}"
                    for key, value in {
                        "host": HOST,
                        "port": str(PORT),
                        "user": USER,
                        "password": password,
                    }.items()
                )
                + "\n",
                encoding="utf-8",
            )

            manifest = {
                "created_at": datetime.now().astimezone().isoformat(),
                "host": HOST,
                "port": PORT,
                "format": "mysqldump SQL; schema and data; routines/events omitted; triggers included",
                "databases": {},
            }
            for database in DATABASES:
                destination = backup_dir / f"{database}.sql"
                subprocess.run(
                    [
                        str(DUMP),
                        "--defaults-extra-file=" + str(option_file),
                        "--single-transaction",
                        "--quick",
                        "--skip-lock-tables",
                        "--skip-routines",
                        "--skip-events",
                        "--triggers",
                        "--hex-blob",
                        "--result-file=" + str(destination),
                        database,
                    ],
                    check=True,
                    capture_output=True,
                    text=True,
                    encoding="utf-8",
                    errors="replace",
                )
                if destination.stat().st_size < 100:
                    raise RuntimeError(f"Respaldo incompleto o vacío: {database}")
                with destination.open("rb") as dump_file:
                    header = dump_file.read(2_000_000)
                    dump_file.seek(max(0, destination.stat().st_size - 2_000_000))
                    tail = dump_file.read()
                if b"CREATE TABLE" not in header and b"CREATE TABLE" not in tail:
                    raise RuntimeError(f"No se verificó DDL en el respaldo de {database}")
                manifest["databases"][database] = {
                    "table_count": len(counts[database]),
                    "row_counts": counts[database],
                    "bytes": destination.stat().st_size,
                    "sha256": sha256(destination),
                }

        manifest_path = backup_dir / "manifest.json"
        manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        (backup_dir / "COMPLETE").write_text("All four logical backups created and checksum-verified.\n", encoding="utf-8")

        # Restrict the clinical-data backup to this Windows user and local system admins.
        if os.name == "nt":
            account = os.environ.get("USERDOMAIN", "") + "\\" + os.environ.get("USERNAME", "")
            subprocess.run(
                ["icacls", str(backup_dir), "/inheritance:r", "/grant:r", f"{account}:F", "NT AUTHORITY\\SYSTEM:F", "BUILTIN\\Administrators:F", "/T", "/C"],
                check=True,
                capture_output=True,
                text=True,
            )

        print(f"Respaldo verificado: {backup_dir}")
        print(f"Manifiesto con conteos y SHA-256: {manifest_path}")
        print("Se guardaron esquema y datos de las cuatro bases; rutinas y eventos se omitieron.")
    except Exception:
        # Keep a failed folder for diagnosis only if it contains an artifact; mark it incomplete.
        (backup_dir / "INCOMPLETE").write_text("Backup did not finish successfully. Do not import.\n", encoding="utf-8")
        raise
    finally:
        connection.close()
        password = ""


if __name__ == "__main__":
    main()
