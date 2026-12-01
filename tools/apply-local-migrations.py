"""Back up the four active databases and apply only the reviewed pending changes.

Run with the mobile virtualenv Python. Never creates databases, imports fixtures,
fakes migration history, or changes MariaDB's internal tables.
"""
import json
import os
import subprocess
import sys
import tempfile
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / '.local-runtime'
DATABASES = ('bd_essaid_central', 'hospital_nacional_arzobispo_loayza',
             'hospital_nacional_cayetano_heredia', 'hospital_nacional_dos_de_mayo')
PROJECTS = (
    ('mobile', ROOT / 'ESSAID-MOVIL/backend', 'bd_essaid_central'),
    ('central', ROOT / 'ESSAID-ADMIN', 'bd_essaid_central'),
)
REVIEWED = {('central_clinical', '0008_source_owned_catalog_snapshots')}


def environment(name, database):
    values = os.environ.copy()
    config = RUNTIME / 'federation-env.json'
    if config.exists():
        values.update({key: str(value) for key, value in json.loads(config.read_text()).items()})
    values.update(DB_ENGINE='mysql', DB_HOST=os.getenv('DB_HOST', '127.0.0.1'),
                  DB_PORT=os.getenv('DB_PORT', '3307'), DB_USER=os.getenv('DB_USER', 'root'),
                  DB_NAME=database, SECRET_KEY=(RUNTIME / (name + '-secret')).read_text())
    return values


def run_django(name, folder, database, *arguments, capture=False):
    python = ROOT / '.venv-qa314' / 'Scripts' / 'python.exe'
    if not python.is_file():
        raise RuntimeError('Ejecute tools/setup-python-environment.ps1 antes de migrar.')
    return subprocess.run([str(python), 'manage.py', *arguments],
                          cwd=folder, env=environment(name, database), check=True,
                          text=True, encoding='utf-8', capture_output=capture)


def quote_option(value):
    return '"' + str(value).replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n').replace('\r', '\\r') + '"'


def main():
    import pymysql
    dump = Path(os.getenv('ESSAID_MYSQLDUMP', r'C:\xampp\mysql\bin\mysqldump.exe'))
    if not dump.is_file():
        raise RuntimeError('No se encontró mysqldump de XAMPP; configura ESSAID_MYSQLDUMP.')
    for name, folder, database in PROJECTS:
        code = (
            'import json; from django.db import connection; '
            'from django.db.migrations.executor import MigrationExecutor; '
            'e=MigrationExecutor(connection); e.loader.check_consistent_history(connection); '
            'print(json.dumps([(m.app_label,m.name) for m,backwards in '
            'e.migration_plan(e.loader.graph.leaf_nodes())]))'
        )
        output = run_django(name, folder, database, 'shell', '-c', code, capture=True).stdout
        pending = {tuple(item) for item in json.loads(output.strip().splitlines()[-1])}
        if pending - (REVIEWED if name == 'central' else set()):
            raise RuntimeError(f'{name}: migraciones no revisadas: {sorted(pending)}. No se modificó el historial.')
        print(f'{name}: historial compatible; pendientes revisadas: {sorted(pending)}')

    connection = pymysql.connect(host=os.getenv('DB_HOST', '127.0.0.1'),
                                 port=int(os.getenv('DB_PORT', '3307')),
                                 user=os.getenv('DB_USER', 'root'), password=os.getenv('DB_PASSWORD', ''),
                                 charset='utf8mb4', autocommit=True)
    backup = ROOT / 'recovery-points' / ('local-update-' + datetime.now().strftime('%Y%m%d-%H%M%S'))
    backup.mkdir(parents=True, exist_ok=False)
    try:
        with connection.cursor() as cursor:
            cursor.execute('SHOW DATABASES')
            existing = {row[0] for row in cursor.fetchall()}
            if not set(DATABASES).issubset(existing):
                raise RuntimeError('Faltan bases existentes; no se crearán otras: ' + str(set(DATABASES) - existing))
        with tempfile.TemporaryDirectory(prefix='mysql-backup-', dir=RUNTIME) as temporary:
            options = Path(temporary) / 'client.cnf'
            options.write_text('[client]\n' + '\n'.join(key + '=' + quote_option(value) for key, value in {
                'host': os.getenv('DB_HOST', '127.0.0.1'), 'port': os.getenv('DB_PORT', '3307'),
                'user': os.getenv('DB_USER', 'root'), 'password': os.getenv('DB_PASSWORD', ''),
            }.items()), encoding='utf-8')
            for database in DATABASES:
                target = backup / (database + '.sql')
                subprocess.run([str(dump), '--defaults-extra-file=' + str(options), '--single-transaction',
                                '--quick', '--skip-lock-tables', '--skip-routines', '--skip-events',
                                '--triggers', '--hex-blob', '--result-file=' + str(target), database], check=True)
                if target.stat().st_size < 100:
                    raise RuntimeError('Respaldo vacío: ' + database)
                print('Respaldo guardado:', target)
        (backup / 'COMPLETE').write_text('Tables, data and triggers of all four active databases.\n')
        # These are the only outstanding hospital changes reviewed in this iteration.
        columns = ((1, 'atenciones', 'cita_origen_id', 'citas_medicas', 'id_cita'),
                   (2, 'consultas_medicas', 'turno_origen_id', 'citas_h2', 'cita_id'),
                   (3, 'registro_atencion', 'source_appointment_id', 'medical_appointments', 'appointment_id'))
        with connection.cursor() as cursor:
            for number, table, column, appointment_table, appointment_key in columns:
                database = DATABASES[number]
                cursor.execute('SELECT COUNT(*) FROM information_schema.COLUMNS '
                               'WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s AND COLUMN_NAME=%s',
                               (database, table, column))
                if cursor.fetchone()[0]:
                    print(database, ': vínculo de atención/cita ya existe; se conserva.')
                else:
                    source = ROOT / f'ESSAID-HOSPITALES/hospital-{number}/migration-20261126-visit-appointment.sql'
                    statements = [part.strip() for part in source.read_text().split(';') if part.strip()]
                    if len(statements) != 2 or statements[0] != 'USE ' + database or not statements[1].startswith('ALTER TABLE ' + table + ' '):
                        raise RuntimeError('La migración hospitalaria no coincide con el cambio revisado.')
                    connection.select_db(database)
                    cursor.execute(statements[1])
                    print(database, ': vínculo de atención/cita aplicado.')
                cursor.execute('SELECT DATA_TYPE, IS_NULLABLE FROM information_schema.COLUMNS '
                               'WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s AND COLUMN_NAME=%s',
                               (database, table, column))
                if cursor.fetchone() != ('bigint', 'YES'):
                    raise RuntimeError(database + ': el vínculo de atención/cita tiene un tipo inesperado.')
                cursor.execute('SELECT REFERENCED_TABLE_SCHEMA, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME '
                               'FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s '
                               'AND COLUMN_NAME=%s AND REFERENCED_TABLE_NAME IS NOT NULL', (database, table, column))
                if set(cursor.fetchall()) != {(database, appointment_table, appointment_key)}:
                    raise RuntimeError(database + ': no se verificó la referencia exclusivamente a su propia agenda.')
        for name, folder, database in PROJECTS:
            run_django(name, folder, database, 'migrate', '--noinput')
    finally:
        connection.close()
    print('Respaldo y migraciones finalizados. No se eliminaron datos ni se falseó el historial.')


if __name__ == '__main__':
    main()
