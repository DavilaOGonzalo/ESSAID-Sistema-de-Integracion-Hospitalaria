"""Create three unmistakably synthetic timeline entries for local patients without history."""
from datetime import timedelta

from django.conf import settings
from django.contrib.auth import get_user_model
from django.core.management.base import BaseCommand, CommandError
from django.db import transaction
from django.utils import timezone

from api.models import Atencion
from usuarios.models import MedicalAccessGrant, Medico, Paciente, Usuario


SYNTHETIC_NOTICE = "REGISTRO FICTICIO DE PRESENTACIÓN; no corresponde a una atención clínica real."
VISITS = (
    (270, "Control preventivo de bienestar", "Sin diagnóstico clínico registrado.", "Sin tratamiento indicado."),
    (150, "Consulta general de orientación", "Sin diagnóstico clínico registrado.", "Sin tratamiento indicado."),
    (35, "Seguimiento de bienestar", "Sin diagnóstico clínico registrado.", "Sin tratamiento indicado."),
)


class Command(BaseCommand):
    help = "Create three explicitly synthetic attention entries for local patients without history."

    def add_arguments(self, parser):
        parser.add_argument("--allow-local-synthetic", action="store_true")

    def handle(self, *args, **options):
        db = settings.DATABASES["default"]
        if not options["allow_local_synthetic"]:
            raise CommandError("Usa --allow-local-synthetic para confirmar la carga local.")
        if db.get("HOST") not in {"127.0.0.1", "localhost", ""} or db.get("NAME") != "bd_essaid_central":
            raise CommandError("La carga está limitada a bd_essaid_central en localhost.")

        User = get_user_model()
        issuer = User.objects.filter(is_superuser=True, is_active=True).order_by("pk").first()
        if issuer is None:
            raise CommandError("Se necesita un administrador local activo para dejar constancia de los accesos.")

        active_doctors = []
        for doctor in Medico.objects.select_related("usuario", "usuario__cuenta").all():
            user = doctor.usuario.cuenta
            permissions = doctor.usuario.permisos
            if user and user.is_active and isinstance(permissions, list) and "paciente.leer" in permissions:
                active_doctors.append(doctor)
        if not active_doctors:
            raise CommandError("No hay médicos locales activos con permiso paciente.leer.")

        now = timezone.now()
        synthetic_doctor_profile, _ = Usuario.objects.get_or_create(
            dni="99009999",
            defaults={
                "nombre": "Registro ficticio",
                "apellido": "de presentación",
                "telefono": "",
                "tipo_documento": "DNI",
                "rol": "medico",
                "permisos": [],
            },
        )
        if synthetic_doctor_profile.nombre != "Registro ficticio" or synthetic_doctor_profile.rol != "medico":
            raise CommandError("El identificador reservado para el profesional sintético está ocupado.")
        synthetic_doctor, _ = Medico.objects.get_or_create(
            usuario=synthetic_doctor_profile,
            defaults={
                "cmp": None,
                "direccion": "",
                "especialidad": "Registro de presentación",
                "identificacion_complementaria": "Registro no clínico",
                "sexo": "no especificado",
            },
        )

        created_attentions = 0
        created_grants = 0
        processed_patients = 0
        with transaction.atomic():
            patients = Paciente.objects.select_related("usuario").all()
            for patient in patients:
                existing_count = Atencion.objects.filter(paciente=patient).count()
                if existing_count:
                    continue
                processed_patients += 1
                for days_ago, reason, diagnosis, treatment in VISITS:
                    Atencion.objects.create(
                        paciente=patient,
                        medico=synthetic_doctor,
                        fecha_atencion=now - timedelta(days=days_ago),
                        motivo_consulta=reason,
                        diagnostico=diagnosis,
                        tratamiento=treatment,
                        notas=SYNTHETIC_NOTICE,
                        es_sintetica=True,
                    )
                    created_attentions += 1
                for doctor in active_doctors:
                    grant = MedicalAccessGrant.objects.filter(doctor=doctor, patient=patient).order_by("-pk").first()
                    if grant:
                        # Never restore an expired or revoked grant automatically.
                        continue
                    MedicalAccessGrant.objects.create(
                        doctor=doctor,
                        patient=patient,
                        scope="read",
                        valid_until=now + timedelta(days=30),
                        issued_by=issuer,
                        reference=f"LOCAL-SYNTHETIC-PRESENTATION-{patient.pk}",
                    )
                    created_grants += 1

        self.stdout.write(self.style.SUCCESS(
            f"Pacientes sintéticos procesados: {processed_patients}; "
            f"atenciones ficticias creadas: {created_attentions}; "
            f"permisos de lectura locales: {created_grants}."
        ))
