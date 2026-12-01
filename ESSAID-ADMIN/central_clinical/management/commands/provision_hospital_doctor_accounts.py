"""Create passwordless, disabled ESSAID accounts for formal synced doctors."""
import hashlib

from django.contrib.auth import get_user_model
from django.core.management.base import BaseCommand, CommandError
from django.db import transaction

from central_clinical.models import HospitalCatalogRecord
from usuarios.models import Medico, Usuario


class Command(BaseCommand):
    help = "Provision disabled accounts and medical profiles for formal hospital doctors."

    def add_arguments(self, parser):
        parser.add_argument("--apply", action="store_true", help="Persist the account/profile links.")

    @staticmethod
    def account_username(record):
        digest = hashlib.sha256(f"{record.source_hospital}:{record.source_id}".encode()).hexdigest()[:24]
        return "hospital-doctor-" + digest

    def handle(self, *args, **options):
        records = list(HospitalCatalogRecord.objects.filter(kind="doctor").select_related("specialty").order_by("source_hospital", "source_id"))
        planned = []
        for record in records:
            data = record.source_data if isinstance(record.source_data, dict) else {}
            marker = " ".join((record.name, record.source_id, str(data.get("license", "")))).casefold()
            if any(word in marker for word in ("demo", "demostraci", "fictici", "ejemplo", "prueba", "dummy", "test")):
                continue
            planned.append(record)

        if not options["apply"]:
            self.stdout.write(f"DRY_RUN formal_doctors={len(planned)} without creating users")
            for record in planned:
                self.stdout.write(f"{record.source_hospital}: {record.name} | {record.specialty.name if record.specialty_id else 'especialidad sin asignar'}")
            self.stdout.write("Usa --apply para crear cuentas inactivas con contraseña inutilizable.")
            return

        User = get_user_model()
        created_accounts = created_profiles = linked_records = 0
        with transaction.atomic():
            for record in planned:
                data = record.source_data if isinstance(record.source_data, dict) else {}
                username = self.account_username(record)
                account = record.account or User.objects.filter(username=username).first()
                if account is not None:
                    profile = Usuario.objects.filter(cuenta=account).first()
                    if profile and profile.rol != "medico":
                        raise CommandError(f"La cuenta determinística ya pertenece a otro rol: {username}")
                else:
                    parts = record.name.strip().split()
                    first_count = 2 if len(parts) >= 4 else 1
                    first_name = " ".join(parts[:first_count])[:150]
                    last_name = " ".join(parts[first_count:])[:150]
                    account = User(username=username, first_name=first_name, last_name=last_name, is_active=False)
                    account.set_unusable_password()
                    account.save()
                    created_accounts += 1

                profile = Usuario.objects.filter(cuenta=account).first()
                if profile is None:
                    parts = record.name.strip().split()
                    first_count = 2 if len(parts) >= 4 else 1
                    profile = Usuario.objects.create(
                        cuenta=account, nombre=" ".join(parts[:first_count])[:100],
                        apellido=" ".join(parts[first_count:])[:100], rol="medico", permisos=[], telefono="",
                    )
                    created_profiles += 1

                specialty = record.specialty.name if record.specialty_id else str(data.get("specialty") or "")
                medical_profile, _ = Medico.objects.get_or_create(
                    usuario=profile,
                    defaults={"direccion": "", "especialidad": specialty,
                              "identificacion_complementaria": "", "sexo": ""},
                )
                update_fields = []
                if specialty and medical_profile.especialidad != specialty:
                    medical_profile.especialidad = specialty
                    update_fields.append("especialidad")
                license_number = str(data.get("license") or "").strip()[:20]
                if license_number and not Medico.objects.filter(cmp=license_number).exclude(pk=medical_profile.pk).exists() and medical_profile.cmp != license_number:
                    medical_profile.cmp = license_number
                    update_fields.append("cmp")
                if update_fields:
                    medical_profile.save(update_fields=update_fields)
                if record.account_id != account.pk:
                    record.account = account
                    record.save(update_fields=("account", "synchronized_at"))
                    linked_records += 1

        self.stdout.write(self.style.SUCCESS(
            f"CREATED_ACCOUNTS={created_accounts} CREATED_PROFILES={created_profiles} LINKED_HOSPITAL_RECORDS={linked_records}"
        ))
        self.stdout.write("Todas las cuentas quedan inactivas y sin contraseña utilizable hasta verificar correo y aprobar acceso.")
