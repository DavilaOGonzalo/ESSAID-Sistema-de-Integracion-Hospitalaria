import json
import os
from datetime import date

from django.conf import settings
from django.contrib.auth import get_user_model, password_validation
from django.core.management.base import BaseCommand, CommandError
from django.db import connection, transaction
from django.utils import timezone

from usuarios.models import Medico, Paciente, PatientDeclaration, Usuario


class Command(BaseCommand):
    help = "Create or refresh clearly marked local patient and doctor demo accounts."

    accounts = (
        {
            "email": "camila.vargas.qa@tecsup.edu.pe",
            "previous_email": "camila.vargas.demo@tecsup.edu.pe",
            "password_env": "DEMO_PATIENT_PASSWORD",
            "name": "Camila Andrea",
            "surname": "Vargas Salcedo",
            "dni": "88888881",
            "phone": "900000001",
            "role": "paciente",
        },
        {
            "email": "javier.mendoza.qa@tecsup.edu.pe",
            "previous_email": "javier.mendoza.demo@tecsup.edu.pe",
            "password_env": "DEMO_DOCTOR_PASSWORD",
            "name": "Javier Alonso",
            "surname": "Mendoza Rojas",
            "dni": "88888882",
            "phone": "900000002",
            "role": "medico",
        },
    )

    def handle(self, *args, **options):
        if not settings.DEBUG or os.environ.get("ESSAID_ALLOW_DEMO_SEED") != "1":
            raise CommandError(
                "Este comando requiere DEBUG=True y ESSAID_ALLOW_DEMO_SEED=1 en entorno local."
            )
        for item in self.accounts:
            if not os.environ.get(item["password_env"]):
                raise CommandError(f"Configura la variable {item['password_env']} con una contraseña temporal segura.")

        User = get_user_model()
        created = []
        with transaction.atomic():
            for item in self.accounts:
                email, role = item["email"], item["role"]
                profile = Usuario.objects.select_related("cuenta").filter(correo__iexact=email).first()
                if profile is None:
                    profile = Usuario.objects.select_related("cuenta").filter(
                        correo__iexact=item["previous_email"]
                    ).first()
                if profile and (
                    profile.nombre != item["name"]
                    or profile.apellido != item["surname"]
                    or profile.rol != role
                ):
                    raise CommandError(f"Ya existe una cuenta no demo para {email}; no se modificó.")

                if profile is None:
                    if (
                        Usuario.objects.filter(dni=item["dni"]).exists()
                        or User.objects.filter(username__iexact=email).exists()
                        or User.objects.filter(email__iexact=email).exists()
                    ):
                        raise CommandError(f"Conflicto de datos al crear {email}; no se modificó ninguna cuenta.")
                    account = User(
                        username=email,
                        email=email,
                        first_name=item["name"],
                        last_name=item["surname"],
                        is_active=True,
                    )
                    profile = Usuario(
                        nombre=item["name"],
                        apellido=item["surname"],
                        correo=email,
                        telefono=item["phone"],
                        cuenta=account,
                        dni=item["dni"],
                        tipo_documento="DNI",
                        caracter_verificador="0",
                        rol=role,
                        permisos=[],
                    )
                else:
                    account = profile.cuenta
                    if account is None or not account.is_active:
                        raise CommandError(f"La cuenta demo {email} no está activa o no tiene acceso; no se modificó.")
                    account.first_name = item["name"]
                    account.last_name = item["surname"]
                    account.email = email
                    account.username = email

                password = os.environ[item["password_env"]]
                password_validation.validate_password(password, user=account)
                account.set_password(password)
                account.save()

                profile.nombre = item["name"]
                profile.apellido = item["surname"]
                profile.correo = email
                profile.telefono = item["phone"]
                profile.dni = item["dni"]
                profile.tipo_documento = "DNI"
                profile.caracter_verificador = "0"
                profile.rol = role
                profile.permisos = (
                    ["paciente.leer_propio", "paciente.editar_propio", "medico.leer"]
                    if role == "paciente"
                    else ["paciente.leer", "paciente.editar", "medico.leer_propio", "medico.editar_propio"]
                )
                profile.terminos_aceptados_en = timezone.now()
                profile.datos_personales_autorizados_en = timezone.now()
                profile.save()

                if role == "paciente":
                    patient, _ = Paciente.objects.get_or_create(usuario=profile)
                    patient.fecha_nacimiento = date(1992, 4, 12)
                    patient.informacion_contacto = item["phone"]
                    patient.sexo = "femenino"
                    patient.direccion = "Dirección ficticia de demostración, Lima"
                    patient.contacto_emergencia = "Contacto Demo"
                    patient.telefono_emergencia = "900000003"
                    patient.tipo_sangre = "O+"
                    patient.alergias = ["Penicilina"]
                    patient.condiciones_cronicas = ["Hipertensión arterial controlada"]
                    patient.medicamentos_actuales = ["Losartán 50 mg cada 24 horas"]
                    patient.observaciones_medicas = (
                        "Control periódico de presión arterial."
                    )
                    patient.informacion_medica_actualizada = timezone.localdate()
                    patient.save()
                    declaration = PatientDeclaration.objects.filter(patient=patient).order_by("pk").first()
                    values = {
                        "blood_group": "O+",
                        "allergies": patient.alergias,
                        "history": ["Control anual de presión arterial"],
                        "conditions": patient.condiciones_cronicas,
                        "medications": patient.medicamentos_actuales,
                    }
                    if declaration:
                        for key, value in values.items():
                            setattr(declaration, key, value)
                        declaration.save()
                    else:
                        PatientDeclaration.objects.create(patient=patient, **values)
                else:
                    Medico.objects.update_or_create(
                        usuario=profile,
                        defaults={
                            "cmp": "CMP-QA-2026",
                            "direccion": "Dirección ficticia de demostración, Lima",
                            "especialidad": "Medicina general",
                            "fecha_nacimiento": date(1985, 7, 21),
                            "identificacion_complementaria": "Validación profesional pendiente",
                            "sexo": "masculino",
                        },
                    )
                    table = "central_clinical_doctorcredentialstate"
                    if table in connection.introspection.table_names():
                        with connection.cursor() as cursor:
                            cursor.execute(
                                "SELECT 1 FROM central_clinical_doctorcredentialstate WHERE account_id = %s",
                                [account.pk],
                            )
                            if cursor.fetchone():
                                cursor.execute(
                                    "UPDATE central_clinical_doctorcredentialstate SET requires_change = 0, issued_at = %s WHERE account_id = %s",
                                    [timezone.now(), account.pk],
                                )
                            else:
                                cursor.execute(
                                    "INSERT INTO central_clinical_doctorcredentialstate (account_id, requires_change, issued_at) VALUES (%s, 0, %s)",
                                    [account.pk, timezone.now()],
                                )
                created.append({"email": email, "role": role, "profileComplete": True})

        self.stdout.write(json.dumps({"createdOrUpdated": created}, ensure_ascii=True))
