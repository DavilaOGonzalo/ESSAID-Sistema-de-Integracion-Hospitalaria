from django.contrib.auth import get_user_model
from django.core.management import call_command
from django.test import TestCase
from rest_framework.test import APIClient
from unittest.mock import patch
from types import SimpleNamespace
from django.test import SimpleTestCase, override_settings

from .access import AccessProviderUnavailable, authorized_links

from .fhir import InvalidFHIRResource, validate_fhir_resource
from .models import ClinicalAuditEvent, ClinicalResource, ClinicalResourceHead, HospitalCatalogRecord


class AuthorizedLinksInternalServiceTests(SimpleTestCase):
    @override_settings(ESSAID_IDENTITY_API_URL="http://mobile:8001")
    @patch("central_clinical.access.urlopen")
    def test_trusted_docker_identity_call_forwards_original_https_scheme(self, mock_urlopen):
        response = mock_urlopen.return_value.__enter__.return_value
        response.read.return_value = b'{"subject":"patient-1","links":[]}'
        request = SimpleNamespace(headers={"Authorization": "Bearer opaque"}, auth={"sub": "patient-1"})

        self.assertEqual(authorized_links(request), [])
        sent_request = mock_urlopen.call_args.args[0]
        self.assertEqual(sent_request.get_header("X-forwarded-proto"), "https")
        self.assertEqual(sent_request.full_url, "http://mobile:8001/api/identity/clinical-access/")

    @override_settings(ESSAID_IDENTITY_API_URL="http://untrusted.example:8001")
    def test_rejects_nonlocal_plain_http_identity_url(self):
        request = SimpleNamespace(headers={}, auth={"sub": "patient-1"})
        with self.assertRaises(AccessProviderUnavailable):
            authorized_links(request)


class FHIRIngestTests(TestCase):
    def setUp(self):
        access_patch = patch("central_clinical.views.authorized_links", return_value=[
            {"hospital": "HOSPITAL-1", "patientId": "p-123"},
        ])
        access_patch.start()
        self.addCleanup(access_patch.stop)
        self.client = APIClient()
        self.client.force_authenticate(
            user=type("ServiceUser", (), {"is_authenticated": True, "is_staff": False})(),
            token={"sub": "mobile-service", "azp": "essaid-mobile", "scope": "fhir:write"},
        )
        self.payload = {
            "sourceHospital": "HOSPITAL-1",
            "sourceSubject": "mobile-service",
            "sourcePatientId": "p-123",
            "sourceRecordId": "enc-45",
            "sourceVersionId": "1",
            "resource": {"resourceType": "Encounter", "id": "enc-45", "status": "finished", "class": {"system": "http://terminology.hl7.org/CodeSystem/v3-ActCode", "code": "AMB"}},
        }

    def test_encounter_is_validated_by_real_r4b_model(self):
        resource_type, normalized = validate_fhir_resource(self.payload["resource"])
        self.assertEqual(resource_type, "Encounter")
        self.assertEqual(normalized["id"], "enc-45")

    def test_invalid_fhir_is_rejected_by_real_r4b_model(self):
        with self.assertRaises(InvalidFHIRResource):
            validate_fhir_resource({"resourceType": "Encounter", "id": "broken", "status": "unknown"})

    def test_appointment_and_consent_are_validated_as_r4b_resources(self):
        appointment_type, appointment = validate_fhir_resource({
            "resourceType": "Appointment", "id": "appt-1", "status": "pending",
            "start": "2026-12-20T09:00:00Z", "end": "2026-12-20T09:30:00Z",
            "participant": [{"actor": {"reference": "Patient/p-1"}, "status": "accepted"}],
        })
        consent_type, consent = validate_fhir_resource({
            "resourceType": "Consent", "id": "consent-1", "status": "active",
            "scope": {"coding": [{"system": "http://terminology.hl7.org/CodeSystem/consentscope", "code": "treatment"}]},
            "category": [{"text": "Hospital authorization"}], "patient": {"reference": "Patient/p-1"},
        })
        self.assertEqual((appointment_type, consent_type), ("Appointment", "Consent"))
        self.assertEqual(appointment["status"], "pending")
        self.assertEqual(consent["patient"]["reference"], "Patient/p-1")

    def post_resource(self, body=None, key="mobile:enc-45:v1"):
        return self.client.post(
            "/api/central/fhir/resources/",
            body or self.payload,
            format="json",
            HTTP_IDEMPOTENCY_KEY=key,
        )

    def test_creates_resource_and_audit(self):
        response = self.post_resource()
        self.assertEqual(response.status_code, 201)
        self.assertEqual(ClinicalResource.objects.count(), 1)
        self.assertEqual(ClinicalAuditEvent.objects.filter(result="STORED").count(), 1)

    def test_replay_is_idempotent(self):
        self.assertEqual(self.post_resource().status_code, 201)
        response = self.post_resource()
        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.data["duplicate"])
        self.assertEqual(ClinicalResource.objects.count(), 1)

    def test_verified_historical_subject_replays_same_resource_after_rotation(self):
        self.assertEqual(self.post_resource().status_code, 201)
        user = type("RotatedUser", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub": "active-subject", "azp": "essaid-mobile", "scope": "fhir:write"})

        def authorized_for_same_account(request):
            request.essaid_trusted_subjects={"mobile-service", "active-subject"}
            return [{"hospital": "HOSPITAL-1", "patientId": "p-123"}]

        with patch("central_clinical.views.authorized_links", side_effect=authorized_for_same_account):
            response = self.post_resource({**self.payload, "sourceSubject": "active-subject"})
        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.data["duplicate"])
        self.assertEqual(ClinicalResource.objects.count(), 1)
        self.assertEqual(ClinicalResource.objects.get().source_user_subject, "mobile-service")

    def test_historical_subject_cannot_change_existing_resource(self):
        self.assertEqual(self.post_resource().status_code, 201)
        user = type("RotatedUser", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub": "active-subject", "azp": "essaid-mobile", "scope": "fhir:write"})

        def authorized_for_same_account(request):
            request.essaid_trusted_subjects={"mobile-service", "active-subject"}
            return [{"hospital": "HOSPITAL-1", "patientId": "p-123"}]

        changed = {**self.payload, "sourceSubject": "active-subject", "resource": {**self.payload["resource"], "status": "in-progress"}}
        with patch("central_clinical.views.authorized_links", side_effect=authorized_for_same_account):
            response = self.post_resource(changed)
        self.assertEqual(response.status_code, 409)
        self.assertEqual(ClinicalResource.objects.count(), 1)

    def test_trusted_identity_rotation_can_ingest_a_new_source_revision(self):
        self.assertEqual(self.post_resource().status_code, 201)
        user = type("RotatedUser", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub": "active-subject", "azp": "essaid-mobile", "scope": "fhir:write"})

        def authorized_for_same_account(request):
            request.essaid_trusted_subjects={"mobile-service", "active-subject"}
            return [{"hospital": "HOSPITAL-1", "patientId": "p-123"}]

        revised = {
            **self.payload,
            "sourceSubject": "active-subject",
            "sourceVersionId": "2",
            "resource": {**self.payload["resource"], "status": "in-progress"},
        }
        with patch("central_clinical.views.authorized_links", side_effect=authorized_for_same_account):
            response = self.post_resource(revised, key="active-subject:enc-45:v2")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(ClinicalResource.objects.count(), 2)
        head = ClinicalResourceHead.objects.get(source_hospital="HOSPITAL-1", source_record_id="enc-45")
        self.assertEqual(head.record.source_user_subject, "active-subject")
        self.assertEqual(head.record.source_version_id, "2")
        self.assertEqual(ClinicalAuditEvent.objects.filter(result="REBOUND_REVISION").count(), 1)

    def test_same_key_cannot_cross_patient_or_source(self):
        self.assertEqual(self.post_resource().status_code, 201)
        other = {**self.payload, "sourcePatientId": "other-patient"}
        response = self.post_resource(other)
        # Do not reveal whether the idempotency key exists to an unauthorized patient.
        self.assertEqual(response.status_code, 403)
        self.assertEqual(ClinicalResource.objects.count(), 1)

    def test_source_subject_must_match_signed_token_subject(self):
        response = self.post_resource({**self.payload, "sourceSubject": "someone-else"})
        self.assertEqual(response.status_code, 400)
        self.assertEqual(ClinicalResource.objects.count(), 0)

    def test_invalid_source_date_is_rejected(self):
        response = self.post_resource({**self.payload, "sourceRecordedAt": "yesterday"})
        self.assertEqual(response.status_code, 400)

    def test_invalid_idempotency_key_is_rejected(self):
        response = self.post_resource(key="short")
        self.assertEqual(response.status_code, 400)


class ClinicalResourceReadTests(TestCase):
    def setUp(self):
        self.client = APIClient()
        self.admin = type("AdminUser", (), {
            "is_authenticated": True,
            "has_perm": lambda _self, permission: permission == "central_clinical.view_clinicalresource",
        })()
        self.client.force_authenticate(user=self.admin)
        self.record = ClinicalResource.objects.create(
            source_hospital="HOSPITAL-2", source_user_subject="patient-subject", source_patient_id="pt-2", source_record_id="cond-1",
            resource_type="Condition", resource_id="cond-1", idempotency_key="read:test:key",
            normalized_resource={"resourceType": "Condition", "id": "cond-1"},
            original_source_data={}, payload_sha256="a" * 64,
        )
        ClinicalResourceHead.objects.create(source_hospital="HOSPITAL-2", resource_type="Condition",
            source_record_id="cond-1", record=self.record)

    def test_admin_can_read_patient_resources(self):
        response = self.client.get("/api/central/fhir/patients/HOSPITAL-2/pt-2/")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)

    def test_bad_pagination_returns_400(self):
        response = self.client.get("/api/central/fhir/patients/HOSPITAL-2/pt-2/?page=abc")
        self.assertEqual(response.status_code, 400)

    def test_staff_without_clinical_permission_is_forbidden(self):
        user = type("AdminWithoutClinicalAccess", (), {
            "is_authenticated": True,
            "is_staff": True,
            "has_perm": lambda _self, permission: False,
        })()
        self.client.force_authenticate(user=user)
        response = self.client.get("/api/central/fhir/patients/HOSPITAL-2/pt-2/")
        self.assertEqual(response.status_code, 403)

    def test_unknown_resource_returns_404(self):
        response = self.client.get("/api/central/fhir/resources/99999/")
        self.assertEqual(response.status_code, 404)

    def test_user_scope_is_limited_to_matching_subject(self):
        access_patch = patch("central_clinical.access.authorized_links", return_value=[
            {"hospital": "HOSPITAL-2", "patientId": "pt-2"},
        ])
        access_patch.start()
        self.addCleanup(access_patch.stop)
        user = type("DelegatedUser", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub": "patient-subject", "azp": "essaid-mobile", "scope": "clinical:read"})
        own = self.client.get("/api/central/fhir/patients/HOSPITAL-2/pt-2/")
        foreign = self.client.get("/api/central/fhir/patients/HOSPITAL-2/someone-else/")
        self.assertEqual(own.status_code, 200)
        self.assertEqual(own.data["count"], 1)
        self.assertEqual(foreign.data["count"], 0)
        self.client.force_authenticate(user=user, token={"sub": "someone-else", "azp": "essaid-mobile", "scope": "clinical:read"})
        foreign_detail = self.client.get(f"/api/central/fhir/resources/{self.record.pk}/")
        self.assertEqual(foreign_detail.status_code, 404)

    def test_doctor_can_read_granted_patient_subject_only_through_active_access_links(self):
        access_patch = patch("central_clinical.access.authorized_links", return_value=[
            {"hospital": "HOSPITAL-2", "patientId": "pt-2"},
        ])
        access_patch.start()
        self.addCleanup(access_patch.stop)
        user = type("DelegatedDoctor", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub": "doctor-subject", "azp": "essaid-mobile",
            "scope": "clinical:read", "realm_access": {"roles": ["MEDICO"]}})
        response = self.client.get("/api/central/fhir/patients/HOSPITAL-2/pt-2/")
        denied_patient = self.client.get("/api/central/fhir/patients/HOSPITAL-2/unlinked-patient/")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)
        self.assertEqual(denied_patient.data["count"], 0)

    def test_my_resources_endpoint_filters_to_authenticated_subject(self):
        access_patch = patch("central_clinical.access.authorized_links", return_value=[
            {"hospital": "HOSPITAL-2", "patientId": "pt-2"},
        ])
        access_patch.start()
        self.addCleanup(access_patch.stop)
        other = ClinicalResource.objects.create(
            source_hospital="HOSPITAL-1", source_user_subject="other-subject", source_patient_id="pt-99",
            source_record_id="private-1", resource_type="Patient", resource_id="p-99",
            idempotency_key="private:test:key", normalized_resource={"resourceType": "Patient", "id": "p-99"},
            original_source_data={}, payload_sha256="b" * 64,
        )
        ClinicalResourceHead.objects.create(source_hospital="HOSPITAL-1", resource_type="Patient",
            source_record_id="private-1", record=other)
        user = type("DelegatedUser", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub": "patient-subject", "azp": "essaid-mobile", "scope": "clinical:read"})
        response = self.client.get("/api/central/fhir/me/?hospital=HOSPITAL-2")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)
        self.assertEqual(response.data["results"][0]["source_user_subject"], "patient-subject")

    def test_my_resources_includes_verified_historical_subject_only_for_linked_hospital(self):
        access_patch = patch("central_clinical.access.authorized_links", side_effect=lambda request: (
            setattr(request,"essaid_trusted_subjects",{"patient-subject","active-subject"}) or
            [{"hospital":"HOSPITAL-2","patientId":"pt-2"}]
        ))
        access_patch.start()
        self.addCleanup(access_patch.stop)
        user = type("DelegatedUser", (), {"is_authenticated": True, "has_perm": lambda _self, permission: False})()
        self.client.force_authenticate(user=user, token={"sub":"active-subject","azp":"essaid-mobile","scope":"clinical:read"})
        response = self.client.get("/api/central/fhir/me/?hospital=HOSPITAL-2")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)
        self.assertEqual(response.data["results"][0]["source_user_subject"], "patient-subject")


class AppointmentOperationsReadTests(TestCase):
    def setUp(self):
        self.client = APIClient()
        self.record = ClinicalResource.objects.create(
            source_hospital="HOSPITAL-1", source_user_subject="patient-subject", source_patient_id="patient-7",
            source_record_id="appointment-12", resource_type="Appointment", resource_id="appt-12",
            idempotency_key="ops:appt:version1", normalized_resource={
                "resourceType": "Appointment", "id": "appt-12", "status": "booked",
                "start": "2026-12-20T09:00:00-05:00", "end": "2026-12-20T09:30:00-05:00",
                "serviceType": [{"text": "CONS-GEN"}],
            }, original_source_data={
                "diagnosis": "private diagnosis", "justification": "clinical justification",
                "doctorSubject": "doctor-1", "paymentMode": "IN_PERSON", "price": "45.00", "currency": "PEN",
            }, payload_sha256="c" * 64,
        )

    def test_operational_permission_returns_whitelisted_fields_and_latest_snapshot(self):
        user = type("OperationsAdmin", (), {
            "is_authenticated": True,
            "username": "operations-admin",
            "has_perm": lambda _self, permission: permission == "central_clinical.view_appointment_operations",
        })()
        self.client.force_authenticate(user=user)
        response = self.client.get("/api/central/operations/appointments/?hospital=HOSPITAL-1&status=CONFIRMADA")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["consistency"], "CENTRAL_SNAPSHOT_READ_ONLY")
        self.assertEqual(response.data["appointments"][0]["patientReference"], "HOSPITAL-1:patient-7")
        self.assertEqual(response.data["appointments"][0]["paymentMode"], "IN_PERSON")
        self.assertNotIn("diagnosis", response.data["appointments"][0])
        self.assertNotIn("justification", response.data["appointments"][0])

    def test_clinical_read_permission_does_not_grant_operations_permission_implicitly(self):
        user = type("ClinicalOnlyAdmin", (), {
            "is_authenticated": True,
            "has_perm": lambda _self, permission: permission == "central_clinical.view_clinicalresource",
        })()
        self.client.force_authenticate(user=user, token={"sub": "admin-1", "azp": "essaid-mobile", "scope": "clinical:read"})
        response = self.client.get("/api/central/operations/appointments/")
        self.assertEqual(response.status_code, 403)

    def test_invalid_operational_filter_is_rejected(self):
        user = type("OperationsAdmin", (), {
            "is_authenticated": True,
            "has_perm": lambda _self, permission: permission == "central_clinical.view_appointment_operations",
        })()
        self.client.force_authenticate(user=user)
        self.assertEqual(self.client.get("/api/central/operations/appointments/?hospital=UNKNOWN").status_code, 400)
        self.assertEqual(self.client.get("/api/central/operations/appointments/?dateFrom=2026-12-31&dateTo=2026-12-20").status_code, 400)


class HospitalDoctorProvisioningTests(TestCase):
    def setUp(self):
        self.specialty = HospitalCatalogRecord.objects.create(
            source_hospital="HOSPITAL-1", kind="specialty", source_id="Cardiología",
            name="Cardiología", source_data={"name": "Cardiología"},
        )
        self.doctor = HospitalCatalogRecord.objects.create(
            source_hospital="HOSPITAL-1", kind="doctor", source_id="clinician-subject-1",
            name="Elena Marisol Valdivia Ponce", specialty=self.specialty,
            source_data={"subject": "clinician-subject-1", "specialty": "Cardiología"},
        )

    def test_creates_disabled_passwordless_account_and_specialty_profile_idempotently(self):
        call_command("provision_hospital_doctor_accounts", "--apply", verbosity=0)
        call_command("provision_hospital_doctor_accounts", "--apply", verbosity=0)
        self.doctor.refresh_from_db()
        account = self.doctor.account
        profile = account.perfil_hospital
        self.assertFalse(account.is_active)
        self.assertFalse(account.has_usable_password())
        self.assertEqual(profile.rol, "medico")
        self.assertEqual(profile.perfil_medico.especialidad, "Cardiología")
        self.assertEqual(HospitalCatalogRecord.objects.filter(kind="doctor").count(), 1)
        self.assertEqual(get_user_model().objects.filter(username__startswith="hospital-doctor-").count(), 1)

    def test_does_not_provision_catalog_rows_marked_as_demo(self):
        HospitalCatalogRecord.objects.create(
            source_hospital="HOSPITAL-2", kind="doctor", source_id="DEMO-DOCTOR-2",
            name="Médico de demostración", source_data={"specialty": "Medicina general"},
        )
        call_command("provision_hospital_doctor_accounts", "--apply", verbosity=0)
        self.assertEqual(get_user_model().objects.filter(username__startswith="hospital-doctor-").count(), 1)
