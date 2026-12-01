from django.db import models


class ClinicalResource(models.Model):
    class Type(models.TextChoices):
        PATIENT = "Patient", "Patient"
        CONDITION = "Condition", "Condition"
        OBSERVATION = "Observation", "Observation"
        ENCOUNTER = "Encounter", "Encounter"
        MEDICATION_REQUEST = "MedicationRequest", "MedicationRequest"
        ALLERGY_INTOLERANCE = "AllergyIntolerance", "AllergyIntolerance"
        DOCUMENT_REFERENCE = "DocumentReference", "DocumentReference"
        APPOINTMENT = "Appointment", "Appointment"
        CONSENT = "Consent", "Consent"
        PRACTITIONER = 'Practitioner', 'Practitioner'
        PRACTITIONER_ROLE = 'PractitionerRole', 'PractitionerRole'
        ORGANIZATION = 'Organization', 'Organization'
        LOCATION = 'Location', 'Location'
        HEALTHCARE_SERVICE = 'HealthcareService', 'HealthcareService'
        IMMUNIZATION = 'Immunization', 'Immunization'
        MEDICATION = 'Medication', 'Medication'
        PROCEDURE = 'Procedure', 'Procedure'
        DIAGNOSTIC_REPORT = 'DiagnosticReport', 'DiagnosticReport'
        SERVICE_REQUEST = 'ServiceRequest', 'ServiceRequest'
        SCHEDULE = 'Schedule', 'Schedule'
        SLOT = 'Slot', 'Slot'

    source_hospital = models.CharField(max_length=32)
    # Null only for legacy central rows ingested before subject binding existed.
    source_user_subject = models.CharField(max_length=160, null=True, blank=True)
    source_patient_id = models.CharField(max_length=120)
    source_record_id = models.CharField(max_length=120)
    resource_type = models.CharField(max_length=40, choices=Type.choices)
    resource_id = models.CharField(max_length=64)
    source_version_id = models.CharField(max_length=120, blank=True)
    idempotency_key = models.CharField(max_length=160, unique=True)
    source_recorded_at = models.DateTimeField(null=True, blank=True)
    normalized_resource = models.JSONField()
    original_source_data = models.JSONField(default=dict)
    payload_sha256 = models.CharField(max_length=64)
    received_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ("-received_at", "-pk")
        permissions = [("view_appointment_operations", "Can view non-clinical appointment operations")]
        constraints = [
            models.UniqueConstraint(
                fields=("source_hospital", "resource_type", "source_record_id", "source_version_id"),
                name="uniq_clinical_source_version",
            )
        ]
        indexes = [
            models.Index(fields=("source_hospital", "source_patient_id", "resource_type"), name="clinical_patient_idx"),
            models.Index(fields=("source_user_subject", "source_hospital"), name="clinical_user_source_idx"),
            models.Index(fields=("resource_type", "received_at"), name="clinical_type_received_idx"),
        ]


class ClinicalAuditEvent(models.Model):
    actor_subject = models.CharField(max_length=160)
    actor_client_id = models.CharField(max_length=160)
    operation = models.CharField(max_length=80)
    source_hospital = models.CharField(max_length=32, blank=True)
    source_patient_id = models.CharField(max_length=120, blank=True)
    resource_type = models.CharField(max_length=40, blank=True)
    resource_id = models.CharField(max_length=120, blank=True)
    result = models.CharField(max_length=24)
    occurred_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ("-occurred_at", "-pk")
        indexes = [models.Index(fields=("source_hospital", "source_patient_id", "occurred_at"), name="clin_audit_patient_idx")]


class ClinicalResourceHead(models.Model):
    """One current pointer per original record; ClinicalResource preserves every revision."""
    source_hospital = models.CharField(max_length=32)
    resource_type = models.CharField(max_length=40)
    source_record_id = models.CharField(max_length=120)
    record = models.ForeignKey(ClinicalResource, on_delete=models.PROTECT, related_name='current_heads')
    synchronized_at = models.DateTimeField(auto_now=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=('source_hospital','resource_type','source_record_id'), name='unique_clinical_current_source')]


class HospitalCatalogSnapshot(models.Model):
    source_hospital=models.CharField(max_length=32)
    catalog=models.CharField(max_length=24)
    source_data=models.JSONField(default=list)
    payload_sha256=models.CharField(max_length=64)
    synced_at=models.DateTimeField(auto_now=True)

    class Meta:
        constraints=[models.UniqueConstraint(fields=('source_hospital','catalog'),name='unique_hospital_catalog_snapshot')]


class HospitalCatalogRecord(models.Model):
    """Read-only materialization; hospital APIs remain the booking authority."""
    source_hospital = models.CharField(max_length=32)
    kind = models.CharField(max_length=24)
    source_id = models.CharField(max_length=120)
    name = models.CharField(max_length=160, blank=True)
    specialty = models.ForeignKey('self', null=True, blank=True, on_delete=models.PROTECT, related_name='specialized_records')
    doctor = models.ForeignKey('self', null=True, blank=True, on_delete=models.PROTECT, related_name='doctor_records')
    service = models.ForeignKey('self', null=True, blank=True, on_delete=models.PROTECT, related_name='service_records')
    site = models.ForeignKey('self', null=True, blank=True, on_delete=models.PROTECT, related_name='site_records')
    account = models.ForeignKey('auth.User', null=True, blank=True, on_delete=models.SET_NULL, related_name='hospital_catalog_profiles')
    source_data = models.JSONField(default=dict)
    synchronized_at = models.DateTimeField(auto_now=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=('source_hospital','kind','source_id'), name='uniq_hospital_catalog_source')]
        indexes = [models.Index(fields=('source_hospital','kind'), name='hospital_catalog_kind_idx')]


class DoctorCredentialState(models.Model):
    """Only a rotation flag is stored; the password lives as Django's hash."""
    account = models.OneToOneField('auth.User', on_delete=models.PROTECT, related_name='doctor_credential_state')
    requires_change = models.BooleanField(default=True)
    issued_at = models.DateTimeField(auto_now=True)
