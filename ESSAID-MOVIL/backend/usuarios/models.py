from django.conf import settings
from django.db import models
from django.utils import timezone


class Usuario(models.Model):
    nombre = models.CharField(max_length=100)
    apellido = models.CharField(max_length=100)
    correo = models.EmailField(max_length=254, null=True, blank=True, unique=True)
    telefono = models.CharField(max_length=20)
    cuenta = models.OneToOneField(
        settings.AUTH_USER_MODEL,
        db_column="cuenta_id",
        null=True,
        blank=True,
        on_delete=models.SET_NULL,
        related_name="perfil_essaid",
    )
    dni = models.CharField(max_length=20, null=True, blank=True, unique=True)
    tipo_documento = models.CharField(max_length=3, blank=True, default="")
    caracter_verificador = models.CharField(max_length=2, blank=True, default="")
    terminos_aceptados_en = models.DateTimeField(null=True, blank=True)
    datos_personales_autorizados_en = models.DateTimeField(null=True, blank=True)
    rol = models.CharField(max_length=20, blank=True)
    permisos = models.JSONField(default=list)

    class Meta:
        db_table = "usuarios_usuario"
        verbose_name = "usuario EssAid"
        verbose_name_plural = "usuarios EssAid"

    def __str__(self):
        return f"{self.nombre} {self.apellido}"


class Medico(models.Model):
    usuario = models.OneToOneField(
        Usuario,
        on_delete=models.CASCADE,
        related_name="medico",
    )
    cmp = models.CharField(max_length=20, null=True, blank=True, unique=True)
    direccion = models.TextField()
    especialidad = models.CharField(max_length=100)
    fecha_nacimiento = models.DateField(null=True, blank=True)
    identificacion_complementaria = models.CharField(max_length=100)
    sexo = models.CharField(max_length=20)

    class Meta:
        db_table = "usuarios_medico"

    def __str__(self):
        return f"Dr(a). {self.usuario}"


class Paciente(models.Model):
    usuario = models.OneToOneField(
        Usuario,
        on_delete=models.CASCADE,
        related_name="paciente",
    )
    contacto_emergencia = models.CharField(max_length=120, blank=True)
    direccion = models.TextField(blank=True)
    fecha_nacimiento = models.DateField(null=True, blank=True)
    informacion_contacto = models.TextField(blank=True)
    sexo = models.CharField(max_length=20, blank=True)
    telefono_emergencia = models.CharField(max_length=20, blank=True)
    tipo_sangre = models.CharField(max_length=3, blank=True)
    alergias = models.JSONField(default=list)
    condiciones_cronicas = models.JSONField(default=list)
    medicamentos_actuales = models.JSONField(default=list)
    observaciones_medicas = models.TextField(blank=True)
    informacion_medica_actualizada = models.DateField(null=True, blank=True)

    class Meta:
        db_table = "usuarios_paciente"

    def __str__(self):
        return f"Paciente {self.usuario}"


class PatientDeclaration(models.Model):
    """Append-only patient statements; never confused with professional records."""
    patient = models.ForeignKey(Paciente, on_delete=models.PROTECT, related_name='declarations')
    blood_group = models.CharField(max_length=3, blank=True)
    allergies = models.JSONField(default=list)
    history = models.JSONField(default=list)
    conditions = models.JSONField(default=list)
    medications = models.JSONField(default=list)
    declared_at = models.DateTimeField(default=timezone.now)

    class Meta:
        ordering = ('-declared_at', '-pk')


class FederatedIdentityBinding(models.Model):
    account = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT)
    issuer = models.URLField(max_length=300)
    subject = models.CharField(max_length=160)
    verification_reference = models.CharField(max_length=160)
    verified_at = models.DateTimeField(default=timezone.now)
    verified_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT, related_name='verified_federated_identities')

    class Meta:
        constraints = [models.UniqueConstraint(fields=('issuer', 'subject'), name='unique_federated_subject'),
                       models.UniqueConstraint(fields=('account', 'issuer'), name='unique_account_issuer')]


class PatientHospitalLink(models.Model):
    patient = models.ForeignKey(Paciente, on_delete=models.PROTECT, related_name='hospital_links')
    hospital = models.CharField(max_length=32)
    hospital_patient_id = models.CharField(max_length=120, blank=True)
    status = models.CharField(max_length=16, default='REQUESTED', choices=[(v,v) for v in ('REQUESTED','VERIFIED','REVOKED')])
    verification_reference = models.CharField(max_length=160, blank=True)
    document_sha256 = models.CharField(max_length=64, blank=True)
    federated_subject = models.CharField(max_length=160, blank=True)
    consent_at = models.DateTimeField(null=True, blank=True)
    verified_at = models.DateTimeField(null=True, blank=True)
    revoked_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=('patient', 'hospital'), name='unique_patient_hospital_link')]


class MedicalAccessGrant(models.Model):
    doctor = models.ForeignKey(Medico, on_delete=models.PROTECT)
    patient = models.ForeignKey(Paciente, on_delete=models.PROTECT)
    scope = models.CharField(max_length=20, choices=[('read','read'),('write','write')])
    valid_until = models.DateTimeField()
    revoked_at = models.DateTimeField(null=True, blank=True)
    issued_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT)
    reference = models.CharField(max_length=160)

    class Meta:
        indexes = [models.Index(fields=('doctor','patient','valid_until'), name='care_grant_access_idx')]
