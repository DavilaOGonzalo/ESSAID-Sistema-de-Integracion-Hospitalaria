"""Fill empty fields for provisioned hospital doctor accounts with safe sample data.

Values generated here are synthetic. The .invalid email domain and PENDING CMP
value prevent the samples from being mistaken for verified contact/licensure data.
Accounts remain disabled and their unusable passwords are not modified.
"""
from datetime import date
import hashlib
import unicodedata

from django.contrib.auth import get_user_model
from django.core.management.base import BaseCommand, CommandError
from django.db import transaction

from central_clinical.models import HospitalCatalogRecord
from usuarios.models import Medico, Usuario


HOSPITALS = {
    "HOSPITAL-1": (1, "Hospital Nacional Arzobispo Loayza", "Av. Alfonso Ugarte 848, Cercado de Lima"),
    "HOSPITAL-2": (2, "Hospital Nacional Cayetano Heredia", "Av. Honorio Delgado 262, San Martín de Porres"),
    "HOSPITAL-3": (3, "Hospital Nacional Dos de Mayo", "Av. Miguel Grau cuadra 13, Cercado de Lima"),
}
FEMININE_NAMES = {"elena", "lucia", "paola", "camila", "valeria", "mariana"}


def sample_values(record, account_id):
    hospital_number, _hospital_name, work_address = HOSPITALS[record.source_hospital]
    digest = hashlib.sha256(f"{record.source_hospital}:{record.source_id}".encode()).hexdigest()
    number = int(digest[:8], 16)
    birth_year = 1965 + number % 30
    birth_month = 1 + (number >> 8) % 12
    birth_day = 1 + (number >> 16) % 28
    parts = unicodedata.normalize("NFKD", record.name.casefold()).encode("ascii", "ignore").decode().split()
    email_name = ".".join(parts)
    given_name = parts[0]
    return {
        # Plausible-looking but synthetic Peruvian-format values, unique by hospital record.
        "dni": f"{40_000_000 + number % 40_000_000:08d}",
        "email": f"{email_name}.h{hospital_number}.{account_id}@example.com",
        "phone": str(900_000_000 + number % 99_999_999),
        "birth_date": date(birth_year, birth_month, birth_day),
        "sex": "femenino" if given_name in FEMININE_NAMES else "masculino",
        "cmp": f"PENDIENTE-H{hospital_number}-{record.source_id[-2:]}",
        "address": f"Dirección laboral: {work_address}",
    }


class Command(BaseCommand):
    help = "Completa campos vacíos de los 29 perfiles médicos con datos sintéticos no verificables."

    def add_arguments(self, parser):
        parser.add_argument("--apply", action="store_true", help="Guardar los datos sintéticos en MariaDB.")

    def handle(self, *args, **options):
        User = get_user_model()
        records = list(
            HospitalCatalogRecord.objects.filter(
                kind="doctor", source_hospital__in=HOSPITALS, account__username__startswith="hospital-doctor-"
            ).select_related("account", "specialty").order_by("source_hospital", "source_id")
        )
        if not records:
            raise CommandError("No hay cuentas médicas hospitalarias provisionadas para completar.")

        planned = []
        seen_dnis = set()
        seen_emails = set()
        seen_cmps = set()
        for record in records:
            profile = Usuario.objects.filter(cuenta=record.account, rol="medico").first()
            medical = Medico.objects.filter(usuario=profile).first() if profile else None
            if not profile or not medical:
                raise CommandError(f"La cuenta vinculada a {record.source_hospital}/{record.source_id} carece de perfil médico.")
            values = sample_values(record, record.account_id)
            old_email = f"medico.h{HOSPITALS[record.source_hospital][0]}.{record.account_id}@example.invalid"
            old_phone = f"9{record.account_id:08d}"
            old_dni = f"90{record.account_id:06d}"
            for field, value, seen in (
                ("DNI", values["dni"], seen_dnis), ("correo", values["email"], seen_emails),
                ("CMP", values["cmp"], seen_cmps),
            ):
                if value in seen:
                    raise CommandError(f"El generador produjo un valor duplicado de {field}: {value}")
                seen.add(value)
            if Usuario.objects.exclude(pk=profile.pk).filter(dni=values["dni"]).exists():
                raise CommandError(f"El DNI sintético {values['dni']} ya está ocupado.")
            if Usuario.objects.exclude(pk=profile.pk).filter(correo__iexact=values["email"]).exists() or User.objects.exclude(pk=record.account_id).filter(email__iexact=values["email"]).exists():
                raise CommandError(f"El correo sintético {values['email']} ya está ocupado.")
            if Medico.objects.exclude(pk=medical.pk).filter(cmp=values["cmp"]).exists():
                raise CommandError(f"El marcador CMP {values['cmp']} ya está ocupado.")
            specialty = record.specialty.name if record.specialty_id else str((record.source_data or {}).get("specialty", "")).strip()
            planned.append((record, profile, medical, values, specialty))

        if not options["apply"]:
            counts = {hospital: sum(record.source_hospital == hospital for record, *_ in planned) for hospital in HOSPITALS}
            self.stdout.write(f"DRY_RUN hospital_accounts={len(planned)} by_hospital={counts}")
            self.stdout.write("Se completarán los campos vacíos y se actualizarán únicamente los placeholders anteriores del generador.")
            self.stdout.write("Los CMP permanecen pendientes de verificar y las cuentas siguen inactivas; respalda bd_essaid_central antes de --apply.")
            return

        account_fields = medical_fields = filled = 0
        with transaction.atomic():
            for record, profile, medical, values, specialty in planned:
                hospital_number = HOSPITALS[record.source_hospital][0]
                old_email = f"medico.h{hospital_number}.{record.account_id}@example.invalid"
                old_phone = f"9{record.account_id:08d}"
                old_dni = f"90{record.account_id:06d}"
                changed_profile = []
                changed_account = []
                changed_medical = []
                old_values = {"dni": old_dni, "correo": old_email, "telefono": old_phone}
                for field, value in (("dni", values["dni"]), ("correo", values["email"]), ("telefono", values["phone"])):
                    if not getattr(profile, field) or getattr(profile, field) == old_values[field]:
                        setattr(profile, field, value)
                        changed_profile.append(field)
                if not record.account.email or record.account.email == old_email:
                    record.account.email = values["email"]
                    changed_account.append("email")
                for field, value in (
                    ("fecha_nacimiento", values["birth_date"]), ("sexo", values["sex"]),
                    ("cmp", values["cmp"]), ("direccion", values["address"]),
                    ("especialidad", specialty),
                ):
                    if not getattr(medical, field):
                        setattr(medical, field, value)
                        changed_medical.append(field)
                if changed_profile:
                    profile.save(update_fields=changed_profile)
                    account_fields += len(changed_profile)
                if changed_account:
                    record.account.save(update_fields=changed_account)
                    account_fields += len(changed_account)
                if changed_medical:
                    medical.save(update_fields=changed_medical)
                    medical_fields += len(changed_medical)
                if changed_profile or changed_account or changed_medical:
                    filled += 1

        self.stdout.write(self.style.SUCCESS(
            f"PROFILES_COMPLETED={filled} ACCOUNT_FIELDS_FILLED={account_fields} MEDICAL_FIELDS_FILLED={medical_fields}"
        ))
        self.stdout.write("Datos sintéticos; los CMP indican pendiente de validación. Las cuentas y contraseñas permanecen desactivadas.")
