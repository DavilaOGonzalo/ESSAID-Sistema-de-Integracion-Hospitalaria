"""Insert 20 synthetic identity-only patients into the local presentation DB."""
from datetime import date

from django.conf import settings
from django.core.management.base import BaseCommand, CommandError
from django.db import transaction

from usuarios.models import Paciente, Usuario


PATIENTS = (
    ("Valeria", "Quispe Rojas", "femenino", date(1989, 4, 12)),
    ("Andrés", "Huamán Castillo", "masculino", date(1976, 9, 23)),
    ("Lucía", "Flores Medina", "femenino", date(1995, 1, 7)),
    ("Diego", "Vásquez Paredes", "masculino", date(1982, 6, 18)),
    ("Mariana", "Chávez Salazar", "femenino", date(2001, 11, 4)),
    ("Renato", "Gutiérrez León", "masculino", date(1968, 2, 15)),
    ("Sofía", "Ramos Cárdenas", "femenino", date(1992, 8, 30)),
    ("Jorge", "Mendoza Silva", "masculino", date(1971, 12, 9)),
    ("Camila", "Torres Poma", "femenino", date(1986, 3, 25)),
    ("Alonso", "Reyes Navarro", "masculino", date(1998, 5, 2)),
    ("Daniela", "Vega Huerta", "femenino", date(1979, 7, 14)),
    ("Martín", "Cruz Espinoza", "masculino", date(1990, 10, 21)),
    ("Paola", "Ríos Cabrera", "femenino", date(1965, 1, 29)),
    ("Gabriel", "Díaz Valdivia", "masculino", date(2003, 4, 6)),
    ("Natalia", "Paredes Lozano", "femenino", date(1984, 9, 17)),
    ("Felipe", "Aguilar Núñez", "masculino", date(1973, 6, 11)),
    ("Elena", "Soto Benavides", "femenino", date(1996, 12, 3)),
    ("Marco", "Cáceres Palomino", "masculino", date(1988, 2, 26)),
    ("Alejandra", "Campos Luján", "femenino", date(1962, 8, 8)),
    ("Piero", "Salinas Romero", "masculino", date(2000, 5, 19)),
)


class Command(BaseCommand):
    help = "Add 20 synthetic patient identities to the localhost central database."

    def add_arguments(self, parser):
        parser.add_argument("--allow-local-synthetic", action="store_true")

    def handle(self, *args, **options):
        db = settings.DATABASES["default"]
        if not options["allow_local_synthetic"]:
            raise CommandError("Usa --allow-local-synthetic para confirmar la carga local.")
        if db.get("HOST") not in {"127.0.0.1", "localhost", ""} or db.get("NAME") != "bd_essaid_central":
            raise CommandError("La carga está limitada a bd_essaid_central en localhost.")

        created = 0
        with transaction.atomic():
            for index, (name, surname, sex, birth_date) in enumerate(PATIENTS, start=1):
                dni = f"9900{index:04d}"
                existing = Usuario.objects.filter(dni=dni).first()
                if existing:
                    if existing.nombre != name or existing.apellido != surname or existing.rol != "paciente":
                        raise CommandError(f"El identificador reservado {dni} ya pertenece a otro perfil.")
                    if not Paciente.objects.filter(usuario=existing).exists():
                        raise CommandError(f"El perfil reservado {dni} no tiene ficha de paciente.")
                    continue
                profile = Usuario.objects.create(
                    nombre=name,
                    apellido=surname,
                    telefono="",
                    dni=dni,
                    tipo_documento="DNI",
                    rol="paciente",
                    permisos=[],
                )
                Paciente.objects.create(usuario=profile, fecha_nacimiento=birth_date, sexo=sex)
                created += 1

        total = Paciente.objects.filter(usuario__rol="paciente").count()
        self.stdout.write(self.style.SUCCESS(f"Pacientes agregados: {created}; total central: {total}."))
