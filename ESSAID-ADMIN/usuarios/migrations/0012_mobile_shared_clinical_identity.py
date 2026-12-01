import django.db.models.deletion
import django.utils.timezone
from django.conf import settings
from django.db import migrations, models
from django.db.migrations.exceptions import IrreversibleError


class AddFieldIfMissing(migrations.AddField):
    """Allow upgrade from schemas where the mobile service added these columns first."""

    def database_forwards(self, app_label, schema_editor, from_state, to_state):
        model = to_state.apps.get_model(app_label, self.model_name)
        field = model._meta.get_field(self.name)
        with schema_editor.connection.cursor() as cursor:
            columns = {
                column.name
                for column in schema_editor.connection.introspection.get_table_description(cursor, model._meta.db_table)
            }
        if field.column not in columns:
            super().database_forwards(app_label, schema_editor, from_state, to_state)

    def database_backwards(self, app_label, schema_editor, from_state, to_state):
        raise IrreversibleError('La migración compartida no elimina columnas de perfiles clínicos.')


class CreateModelIfMissing(migrations.CreateModel):
    """Preserve an existing shared table while recording it in Admin's schema history."""

    def database_forwards(self, app_label, schema_editor, from_state, to_state):
        model = to_state.apps.get_model(app_label, self.name)
        if model._meta.db_table not in schema_editor.connection.introspection.table_names():
            super().database_forwards(app_label, schema_editor, from_state, to_state)

    def database_backwards(self, app_label, schema_editor, from_state, to_state):
        raise IrreversibleError('La migración compartida no elimina tablas ni datos clínicos.')


def validate_shared_schema(apps, schema_editor):
    required = {
        'usuarios_usuario': {
            'id', 'nombre', 'apellido', 'correo', 'telefono', 'cuenta_id', 'dni',
            'tipo_documento', 'caracter_verificador', 'terminos_aceptados_en',
            'datos_personales_autorizados_en', 'rol', 'permisos',
        },
        'usuarios_medico': {
            'id', 'usuario_id', 'fecha_nacimiento', 'identificacion_complementaria',
            'sexo', 'especialidad', 'cmp', 'direccion',
        },
        'usuarios_paciente': {
            'id', 'usuario_id', 'contacto_emergencia', 'direccion', 'fecha_nacimiento',
            'informacion_contacto', 'sexo', 'telefono_emergencia', 'tipo_sangre',
            'alergias', 'condiciones_cronicas', 'medicamentos_actuales',
            'observaciones_medicas', 'informacion_medica_actualizada',
        },
        'usuarios_patientdeclaration': {'id', 'patient_id', 'blood_group', 'allergies', 'history', 'conditions', 'medications', 'declared_at'},
        'usuarios_federatedidentitybinding': {'id', 'account_id', 'issuer', 'subject', 'verification_reference', 'verified_at', 'verified_by_id'},
        'usuarios_patienthospitallink': {'id', 'patient_id', 'hospital', 'hospital_patient_id', 'status', 'verification_reference', 'document_sha256', 'federated_subject', 'consent_at', 'verified_at', 'revoked_at'},
        'usuarios_medicalaccessgrant': {'id', 'doctor_id', 'patient_id', 'scope', 'valid_until', 'revoked_at', 'issued_by_id', 'reference'},
    }
    with schema_editor.connection.cursor() as cursor:
        existing_tables = set(schema_editor.connection.introspection.table_names(cursor))
        for table, expected_columns in required.items():
            if table not in existing_tables:
                raise RuntimeError(f'El esquema compartido está incompleto: falta la tabla {table}.')
            columns = {
                column.name
                for column in schema_editor.connection.introspection.get_table_description(cursor, table)
            }
            missing = expected_columns - columns
            if missing:
                raise RuntimeError(f'El esquema compartido {table} no tiene las columnas requeridas: {sorted(missing)}.')


class Migration(migrations.Migration):
    dependencies = [
        ('usuarios', '0011_usuario_caracter_verificador_and_more'),
        migrations.swappable_dependency(settings.AUTH_USER_MODEL),
    ]

    operations = [
        AddFieldIfMissing('paciente', 'alergias', models.JSONField(default=list)),
        AddFieldIfMissing('paciente', 'condiciones_cronicas', models.JSONField(default=list)),
        AddFieldIfMissing('paciente', 'informacion_medica_actualizada', models.DateField(blank=True, null=True)),
        AddFieldIfMissing('paciente', 'medicamentos_actuales', models.JSONField(default=list)),
        AddFieldIfMissing('paciente', 'observaciones_medicas', models.TextField(blank=True)),
        CreateModelIfMissing(
            name='PatientDeclaration',
            fields=[
                ('id', models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name='ID')),
                ('blood_group', models.CharField(blank=True, max_length=3)),
                ('allergies', models.JSONField(default=list)),
                ('history', models.JSONField(default=list)),
                ('conditions', models.JSONField(default=list)),
                ('medications', models.JSONField(default=list)),
                ('declared_at', models.DateTimeField(default=django.utils.timezone.now)),
                ('patient', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='declarations', to='usuarios.paciente')),
            ],
            options={'ordering': ('-declared_at', '-pk')},
        ),
        CreateModelIfMissing(
            name='FederatedIdentityBinding',
            fields=[
                ('id', models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name='ID')),
                ('issuer', models.URLField(max_length=300)),
                ('subject', models.CharField(max_length=160)),
                ('verification_reference', models.CharField(max_length=160)),
                ('verified_at', models.DateTimeField(default=django.utils.timezone.now)),
                ('account', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, to=settings.AUTH_USER_MODEL)),
                ('verified_by', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='verified_federated_identities', to=settings.AUTH_USER_MODEL)),
            ],
            options={'constraints': [
                models.UniqueConstraint(fields=('issuer', 'subject'), name='unique_federated_subject'),
                models.UniqueConstraint(fields=('account', 'issuer'), name='unique_account_issuer'),
            ]},
        ),
        CreateModelIfMissing(
            name='MedicalAccessGrant',
            fields=[
                ('id', models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name='ID')),
                ('scope', models.CharField(choices=[('read', 'read'), ('write', 'write')], max_length=20)),
                ('valid_until', models.DateTimeField()),
                ('revoked_at', models.DateTimeField(blank=True, null=True)),
                ('reference', models.CharField(max_length=160)),
                ('doctor', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, to='usuarios.medico')),
                ('issued_by', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, to=settings.AUTH_USER_MODEL)),
                ('patient', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, to='usuarios.paciente')),
            ],
            options={'indexes': [models.Index(fields=['doctor', 'patient', 'valid_until'], name='care_grant_access_idx')]},
        ),
        CreateModelIfMissing(
            name='PatientHospitalLink',
            fields=[
                ('id', models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name='ID')),
                ('hospital', models.CharField(max_length=32)),
                ('hospital_patient_id', models.CharField(blank=True, max_length=120)),
                ('status', models.CharField(choices=[('REQUESTED', 'REQUESTED'), ('VERIFIED', 'VERIFIED'), ('REVOKED', 'REVOKED')], default='REQUESTED', max_length=16)),
                ('verification_reference', models.CharField(blank=True, max_length=160)),
                ('document_sha256', models.CharField(blank=True, max_length=64)),
                ('federated_subject', models.CharField(blank=True, max_length=160)),
                ('consent_at', models.DateTimeField(blank=True, null=True)),
                ('verified_at', models.DateTimeField(blank=True, null=True)),
                ('revoked_at', models.DateTimeField(blank=True, null=True)),
                ('patient', models.ForeignKey(on_delete=django.db.models.deletion.PROTECT, related_name='hospital_links', to='usuarios.paciente')),
            ],
            options={'constraints': [models.UniqueConstraint(fields=('patient', 'hospital'), name='unique_patient_hospital_link')]},
        ),
        migrations.RunPython(validate_shared_schema, migrations.RunPython.noop),
    ]
