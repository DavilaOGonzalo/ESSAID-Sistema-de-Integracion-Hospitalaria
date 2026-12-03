import base64
from unittest.mock import patch

from django.test import SimpleTestCase, TestCase, override_settings
from django.utils import timezone
from rest_framework.test import APIClient
from django.contrib.auth import get_user_model
from usuarios.models import Usuario, Paciente, PatientHospitalLink, FederatedIdentityBinding

from .hospital_integration import (
    normalize_history,
    normalize_patient,
    normalize_source_observation,
    normalize_visit,
    normalize_appointment,
    normalize_authorization,
    IntegrationError,
    KeycloakTokenBroker,
    _hospital_records,
    fetch_patient_records,
    fetch_hospital_availability,
    cancel_patient_appointment,
    simulate_hospital_payment,
    reserve_patient_appointment,
    fetch_hospital_directory,
    fetch_hospital_services,
    rebind_verified_links_to_active_subject,
)


class RealFHIRR4BNormalizationTests(SimpleTestCase):
    def test_appointment_and_authorization_validate_as_fhir_r4b(self):
        appointment = normalize_appointment("HOSPITAL-2", "p-2-1", {
            "id": 7, "status": "RESERVADA_TEMPORALMENTE", "serviceCode": "CARD-1",
            "serviceName": "Cardiología", "doctorName": "Dra. Ejemplo",
            "start": "2026-12-20T09:00:00", "end": "2026-12-20T09:30:00",
        })
        consent = normalize_authorization("HOSPITAL-3", "p-3-1", {
            "id": 8, "status": "VIGENTE", "operationRef": "auth-ref-0008",
            "issuedAt": "2026-11-24T12:00:00Z", "validUntil": "2026-12-31",
            "serviceCode": "CARD-01", "scope": "SERVICE", "doctorSubject": "doctor-2",
        })
        self.assertEqual(appointment["resourceType"], "Appointment")
        self.assertEqual(appointment["participant"][0]["actor"]["reference"], "Patient/p-2-1")
        self.assertEqual(appointment["serviceType"][0]["text"], "Cardiología")
        self.assertEqual(appointment["participant"][1]["actor"]["display"], "Dra. Ejemplo")
        self.assertEqual(consent["resourceType"], "Consent")
        self.assertEqual(consent["patient"]["reference"], "Patient/p-3-1")
        self.assertIn("CARD-01", consent["provision"]["code"][0]["text"])
        self.assertEqual(consent["provision"]["actor"][0]["reference"]["reference"], "Practitioner/doctor-doctor-2")
        self.assertEqual(consent["provision"]["period"]["end"], "2026-12-31T23:59:59Z")

    def test_hospital_patient_variants_validate_as_fhir_patient(self):
        h1, h1_id = normalize_patient("HOSPITAL-1", {
            "recordId": 1, "firstName": "Ana", "lastName": "Rojas", "document": "12345678",
            "birthDate": "1990-04-12", "phone": "900000000",
        })
        h2, h2_id = normalize_patient("HOSPITAL-2", {
            "recordId": 1, "firstName": "Ana", "lastName": "Rojas", "document": "12345678",
            "birthDate": "1990-04-12", "address": "Lima",
        })
        h3, h3_id = normalize_patient("HOSPITAL-3", {
            "recordId": 1, "firstName": "Ana", "lastName": "Rojas", "document": "12345678",
            "birthDate": "1990-04-12", "bloodGroup": "O+",
        })

        self.assertEqual({h1["resourceType"], h2["resourceType"], h3["resourceType"]}, {"Patient"})
        self.assertNotEqual(h1_id, h2_id)
        self.assertNotEqual(h2_id, h3_id)
        self.assertEqual(h1["telecom"][0]["value"], "900000000")
        self.assertEqual(h2["address"][0]["text"], "Lima")
        observation = normalize_source_observation("HOSPITAL-3", h3_id, {
            "recordId": 1, "bloodGroup": "O+",
        })
        self.assertEqual(observation["resourceType"], "Observation")
        self.assertEqual(observation["valueCodeableConcept"]["text"], "O+")

    def test_history_is_preserved_as_document_reference(self):
        resource = normalize_history("HOSPITAL-2", "p-2-1", {
            "recordId": 4,
            "patientRecordId": 1,
            "description": "Alergia registrada en el hospital",
            "recordedAt": "2026-01-02T10:30:00",
        })
        self.assertEqual(resource["resourceType"], "DocumentReference")
        self.assertEqual(resource["subject"]["reference"], "Patient/p-2-1")
        self.assertEqual(
            base64.b64decode(resource["content"][0]["attachment"]["data"]).decode(),
            "Alergia registrada en el hospital",
        )

    def test_visit_maps_diagnosis_and_treatment_without_codes(self):
        resource = normalize_visit("HOSPITAL-3", "p-3-1", {
            "recordId": 8,
            "patientRecordId": 1,
            "diagnosis": "Diagnóstico fuente",
            "treatment": "Tratamiento fuente",
            "doctorName": "Dr. Fuente",
            "attendedAt": "2026-02-03T14:00:00",
        })
        self.assertEqual(resource["resourceType"], "Encounter")
        self.assertEqual(resource["reasonCode"][0]["text"], "Diagnóstico fuente")
        self.assertIn("Tratamiento fuente", resource["text"]["div"])
        self.assertNotIn("coding", resource["reasonCode"][0])
        self.assertEqual(resource["participant"][0]["individual"]["display"], "Dr. Fuente")


class HospitalRecordsEndpointAuthTests(SimpleTestCase):
    @override_settings(
        KEYCLOAK_ISSUER_URI="https://identity.example.test/realms/essaid",
        KEYCLOAK_JWK_SET_URI="https://identity.example.test/realms/essaid/protocol/openid-connect/certs",
        ESSAID_MOBILE_AUDIENCE="essaid-mobile-api",
        ESSAID_ANDROID_CLIENT_ID="essaid-android",
    )
    def test_local_mobile_jwt_cannot_call_delegated_hospital_endpoint(self):
        client = APIClient()
        response = client.get(
            "/api/paciente/expediente-hospitales/",
            HTTP_AUTHORIZATION="Bearer not-a-keycloak-token",
        )
        self.assertEqual(response.status_code, 401)

    @override_settings(ESSAID_CENTRAL_API_URL="http://central:8000")
    @patch("api.hospital_integration.build_opener")
    def test_internal_central_call_marks_original_https_scheme(self, build_opener):
        class Response:
            def __enter__(self): return self
            def __exit__(self, *_args): pass
            def read(self, _limit): return b"{}"

        build_opener.return_value.open.return_value = Response()
        from .hospital_integration import _json_request

        _json_request("http://central:8000/api/central/audit/me/", "service-token", timeout=1)

        request = build_opener.return_value.open.call_args.args[0]
        self.assertEqual(request.get_header("X-forwarded-proto"), "https")


class PatientAccountProfileApiTests(TestCase):
    def setUp(self):
        from rest_framework.test import APIClient
        self.client = APIClient()
        self.user = get_user_model().objects.create_user('profile@example.test', email='profile@example.test', password='Strong-password-2026!')
        self.profile = Usuario.objects.create(cuenta=self.user, nombre='Ana', apellido='Pérez', correo=self.user.email,
            telefono='987654321', dni='12345678', tipo_documento='DNI', rol='paciente')
        self.patient = Paciente.objects.create(usuario=self.profile, tipo_sangre='O+')
        self.client.force_authenticate(self.user)

    def test_own_account_can_be_updated_but_history_is_read_only(self):
        response = self.client.put('/api/patient/profile/', {'nombre': 'Ana María', 'email': 'ana@example.test',
            'celular': '+51911111111', 'password': 'New-strong-password-2026!'}, format='json')
        self.assertEqual(response.status_code, 200, response.data)
        self.profile.refresh_from_db(); self.user.refresh_from_db()
        self.assertEqual(self.profile.nombre, 'Ana María')
        self.assertEqual(self.user.email, 'ana@example.test')
        self.assertTrue(self.user.check_password('New-strong-password-2026!'))
        denied = self.client.put('/api/patient/profile/', {'celular': '+51911111111', 'alergias': ['Penicilina']}, format='json')
        self.assertEqual(denied.status_code, 403)
        self.patient.refresh_from_db()
        self.assertEqual(self.patient.alergias, [])

    def test_missing_token_is_401(self):
        response = APIClient().get("/api/paciente/expediente-hospitales/")
        self.assertEqual(response.status_code, 401)


class PartialAvailabilityTests(TestCase):
    def setUp(self):
        user = get_user_model().objects.create_user('cache-patient@example.test', password='Strong-password-2026!')
        profile = Usuario.objects.create(cuenta=user, nombre='Ana', apellido='Rojas', correo=user.email,
            telefono='987654321', dni='70000001', tipo_documento='DNI', rol='paciente')
        patient = Paciente.objects.create(usuario=profile)
        PatientHospitalLink.objects.create(patient=patient, hospital='HOSPITAL-1', hospital_patient_id='1',
            federated_subject='user-ana', status='VERIFIED', consent_at=timezone.now(), verified_at=timezone.now())

    @override_settings(HOSPITAL_1_API_URL="https://hospital-1.test", ESSAID_CENTRAL_API_URL="https://central.test")
    def test_hospital_timeout_returns_only_subject_scoped_central_cache(self):
        cached_records = [{"source_hospital": "HOSPITAL-1", "resource_type": "Patient"}]
        with patch.object(KeycloakTokenBroker, "exchange", return_value="delegated-user-token"), patch(
            "api.hospital_integration._json_request", side_effect=IntegrationError("UPSTREAM_TIMEOUT")
        ), patch("api.hospital_integration._read_stored", return_value={"count": 1, "results": cached_records}):
            result = _hospital_records(
                "HOSPITAL-1", "HOSPITAL_1_API_URL", "hospital-1-api", "subject-token", "user-ana",
                KeycloakTokenBroker(), "central-token",
            )
        self.assertEqual(result["status"], "STALE_AVAILABLE")
        self.assertEqual(result["records"], cached_records)
        self.assertTrue(result["fromCentralCache"])

    @override_settings(ESSAID_CENTRAL_API_URL="https://central.test")
    def test_fanout_reports_partial_hospital_availability(self):
        outcomes = {
            "HOSPITAL-1": {"sourceHospital": "HOSPITAL-1", "status": "AVAILABLE", "records": []},
            "HOSPITAL-2": {"sourceHospital": "HOSPITAL-2", "status": "UNAVAILABLE", "records": []},
            "HOSPITAL-3": {"sourceHospital": "HOSPITAL-3", "status": "STALE_AVAILABLE", "records": [{}]},
        }
        with patch.object(KeycloakTokenBroker, "exchange", return_value="central-token"), patch(
            "api.hospital_integration._hospital_records", side_effect=lambda code, *_args: outcomes[code]
        ):
            result = fetch_patient_records("subject-token", {"sub": "user-ana"})
        self.assertEqual(result["status"], "PARTIAL")
        self.assertEqual([item["status"] for item in result["hospitals"]], ["AVAILABLE", "UNAVAILABLE", "STALE_AVAILABLE"])


class LinkSubjectRebindingTests(TestCase):
    def test_only_owned_consented_verified_links_follow_trusted_identity_rotation(self):
        user_model = get_user_model()
        user = user_model.objects.create_user('identity-rotation@example.test', password='Strong-password-2026!')
        other = user_model.objects.create_user('other-identity@example.test', password='Strong-password-2026!')
        profile = Usuario.objects.create(cuenta=user, nombre='Paciente', apellido='Prueba', rol='paciente')
        other_profile = Usuario.objects.create(cuenta=other, nombre='Otra', apellido='Prueba', rol='paciente')
        patient = Paciente.objects.create(usuario=profile)
        other_patient = Paciente.objects.create(usuario=other_profile)
        FederatedIdentityBinding.objects.create(account=user, issuer='https://old.example.test/realms/essaid',
            subject='old-subject', verification_reference='qa-old', verified_by=user)
        FederatedIdentityBinding.objects.create(account=user, issuer='https://new.example.test/realms/essaid',
            subject='active-subject', verification_reference='qa-new', verified_by=user)
        valid = PatientHospitalLink.objects.create(patient=patient, hospital='HOSPITAL-1',
            status='VERIFIED', federated_subject='old-subject', consent_at=timezone.now())
        pending = PatientHospitalLink.objects.create(patient=patient, hospital='HOSPITAL-2',
            status='REQUESTED', federated_subject='old-subject', consent_at=timezone.now())
        revoked = PatientHospitalLink.objects.create(patient=patient, hospital='HOSPITAL-3',
            status='VERIFIED', federated_subject='old-subject', consent_at=timezone.now(), revoked_at=timezone.now())
        other_account = PatientHospitalLink.objects.create(patient=other_patient, hospital='HOSPITAL-1',
            status='VERIFIED', federated_subject='old-subject', consent_at=timezone.now())

        changed = rebind_verified_links_to_active_subject(user, 'active-subject')

        self.assertEqual(changed, 1)
        valid.refresh_from_db(); pending.refresh_from_db(); revoked.refresh_from_db(); other_account.refresh_from_db()
        self.assertEqual(valid.federated_subject, 'active-subject')
        self.assertEqual(pending.federated_subject, 'old-subject')
        self.assertEqual(revoked.federated_subject, 'old-subject')
        self.assertEqual(other_account.federated_subject, 'old-subject')


class HospitalCatalogDelegationTests(SimpleTestCase):
    @override_settings(HOSPITAL_1_API_URL="https://hospital-1.test", HOSPITAL_2_API_URL="", HOSPITAL_3_API_URL="https://hospital-3.test")
    def test_directory_reports_only_configured_codes_and_live_service_availability(self):
        responses = {
            "https://hospital-1.test/api/servicios": [{"sourceHospital": "HOSPITAL-1", "code": "CONS-GEN", "active": True}],
            "https://hospital-3.test/api/servicios": [{"sourceHospital": "HOSPITAL-3", "code": "CARD-01", "active": True}],
        }
        with patch.object(KeycloakTokenBroker, "exchange", return_value="delegated"), patch(
            "api.hospital_integration._json_request", side_effect=lambda url, *_args, **_kwargs: responses[url]
        ):
            result = fetch_hospital_directory("subject-token", {"sub": "user-ana", "roles": ["PACIENTE"]})
        self.assertEqual([item["status"] for item in result["hospitals"]], ["AVAILABLE", "UNCONFIGURED", "AVAILABLE"])
        self.assertEqual(result["hospitals"][0]["servicesCount"], 1)
        self.assertNotIn("address", result["hospitals"][0])

    @override_settings(HOSPITAL_2_API_URL="https://hospital-2.test")
    def test_service_catalog_is_read_from_selected_hospital_using_patient_scope(self):
        claims = {"sub": "user-ana", "realm_access": {"roles": ["PACIENTE"]}}
        services = [{"sourceHospital": "HOSPITAL-2", "code": "CONS-GEN", "name": "Consulta general", "active": True}]
        assignments = [{"sourceHospital": "HOSPITAL-2", "subject": "doctor-2", "name": "Dr. Ana", "serviceCode": "CONS-GEN"}]
        with patch.object(KeycloakTokenBroker, "exchange", return_value="delegated") as exchange, patch(
            "api.hospital_integration._json_request", side_effect=[services, assignments]
        ) as http:
            response = fetch_hospital_services("user-token", claims, "HOSPITAL-2")
        self.assertEqual(response["services"][0]["code"], "CONS-GEN")
        self.assertEqual(response["services"][0]["doctors"][0]["subject"], "doctor-2")
        self.assertEqual(exchange.call_args.args[3], ["patient:read"])
        self.assertEqual(http.call_args_list[0].args[0], "https://hospital-2.test/api/servicios")

    @override_settings(HOSPITAL_1_API_URL="https://hospital-1.test")
    def test_service_catalog_only_returns_doctors_from_active_services_at_selected_hospital(self):
        claims = {"sub": "user-ana", "roles": ["PACIENTE"]}
        services = [{"sourceHospital": "HOSPITAL-1", "code": "CONS-GEN", "name": "Medicina general", "active": True}]
        assignments = [
            {"sourceHospital": "HOSPITAL-1", "subject": "doctor-1", "name": "Dra. Ana Real", "serviceCode": "CONS-GEN", "active": True},
            {"sourceHospital": "HOSPITAL-2", "subject": "doctor-2", "name": "Dr. Otro", "serviceCode": "CONS-GEN", "active": True},
            {"sourceHospital": "HOSPITAL-1", "subject": "doctor-3", "name": "Dr. Inactivo", "serviceCode": "CONS-GEN", "active": False},
            {"sourceHospital": "HOSPITAL-1", "subject": "doctor-4", "name": "Dr. Sin servicio", "serviceCode": "UNKNOWN", "active": True},
        ]
        with patch.object(KeycloakTokenBroker, "exchange", return_value="delegated"), patch(
            "api.hospital_integration._json_request", side_effect=[services, assignments]
        ):
            result = fetch_hospital_services("user-token", claims, "HOSPITAL-1")
        self.assertEqual([doctor["subject"] for doctor in result["services"][0]["doctors"]], ["doctor-1"])

    def test_directory_and_service_catalog_reject_admin_without_clinical_role(self):
        with self.assertRaises(IntegrationError):
            fetch_hospital_directory("admin-token", {"sub": "admin", "roles": ["ADMIN"]})
        with self.assertRaises(IntegrationError):
            fetch_hospital_services("admin-token", {"sub": "admin", "roles": ["ADMIN"]}, "HOSPITAL-1")


class AppointmentDelegationTests(TestCase):
    @override_settings(HOSPITAL_1_API_URL="https://hospital-1.test", ESSAID_CENTRAL_API_URL="https://central.test")
    def test_reservation_uses_rest_delegation_and_syncs_fhir_resources(self):
        payload = {"scheduleId": 3, "serviceCode": "CARD-1", "startAt": "2026-12-20T09:00:00", "operationRef": "booking-0003"}
        appointment = {"id": 8, "sourceHospital": "HOSPITAL-1", "serviceCode": "CARD-1", "start": "2026-12-20T09:00:00", "end": "2026-12-20T09:30:00", "status": "RESERVADA_TEMPORALMENTE", "paymentMode": "UPFRONT", "reservedAt": "2026-11-24T12:00:00Z"}
        patient = {"recordId": 1, "sourceHospital": "HOSPITAL-1", "firstName": "Ana", "lastName": "Rojas", "document": "70000001"}

        def json_request(url, token, **kwargs):
            if url.endswith("/api/citas/reservas"):
                return appointment
            if url.endswith("/api/pacientes/me"):
                return patient
            if url.endswith("/api/central/fhir/resources/"):
                self.assertEqual(kwargs["method"], "POST")
                self.assertTrue(kwargs["body"]["idempotencyKey"])
                return {"duplicate": False}
            raise AssertionError(url)

        with patch.object(KeycloakTokenBroker, "exchange", return_value="delegated"), patch(
            "api.hospital_integration._json_request", side_effect=json_request
        ):
            result = reserve_patient_appointment("subject-token", {"sub": "user-ana", "roles": ["PACIENTE"]}, "HOSPITAL-1", payload)
        self.assertEqual(result["status"], "RESERVED")
        self.assertEqual(result["centralSync"], "STORED")

    @override_settings(HOSPITAL_1_API_URL="https://hospital-1.test", ESSAID_CENTRAL_API_URL="")
    def test_in_person_reservation_is_confirmed_by_hospital_scoped_delegation(self):
        reservation = {"id": 9, "sourceHospital": "HOSPITAL-1", "serviceCode": "CONS-GEN", "status": "RESERVADA_TEMPORALMENTE", "paymentMode": "IN_PERSON"}
        confirmed = {**reservation, "status": "CONFIRMADA"}
        claims = {"sub": "user-ana", "roles": ["PACIENTE"]}
        def json_request(url, token, **kwargs):
            if url.endswith("/api/citas/reservas"):
                return reservation
            if url.endswith("/api/citas/9/confirmar"):
                self.assertEqual(kwargs["method"], "POST")
                self.assertEqual(token, "confirmation-token")
                return confirmed
            raise AssertionError(url)
        with patch.object(KeycloakTokenBroker, "exchange", side_effect=["booking-token", "confirmation-token"]) as exchange, patch(
            "api.hospital_integration._json_request", side_effect=json_request
        ):
            result = reserve_patient_appointment("subject-token", claims, "HOSPITAL-1", {
                "scheduleId": 3, "serviceCode": "CONS-GEN", "startAt": "2026-12-20T09:00:00", "operationRef": "booking-0009",
            })
        self.assertEqual(result["appointment"]["status"], "CONFIRMADA")
        self.assertEqual(exchange.call_args_list[1].args[3], ["booking:confirm"])

    def test_patient_identity_cannot_use_other_patient_role_or_unknown_hospital(self):
        with self.assertRaises(IntegrationError):
            reserve_patient_appointment("subject-token", {"sub": "admin", "roles": ["ADMIN"]}, "HOSPITAL-1", {})

    @override_settings(HOSPITAL_2_API_URL="https://hospital-2.test")
    def test_availability_and_cancellation_are_delegated_over_http(self):
        claims = {"sub": "user-ana", "realm_access": {"roles": ["PACIENTE"]}}
        with patch.object(KeycloakTokenBroker, "exchange", return_value="patient-scoped-token"), patch(
            "api.hospital_integration._json_request", return_value={"sourceHospital": "HOSPITAL-2", "serviceCode": "CONS-GEN", "slots": []}
        ) as http:
            slots = fetch_hospital_availability("user-token", claims, "HOSPITAL-2", "CONS-GEN", "2026-12-20", "2026-12-20")
            self.assertEqual(slots["sourceHospital"], "HOSPITAL-2")
            self.assertIn("desde=2026-12-20", http.call_args.args[0])
        with patch.object(KeycloakTokenBroker, "exchange", return_value="booking-scoped-token"), patch(
            "api.hospital_integration._json_request", return_value={"id": 1, "sourceHospital": "HOSPITAL-2", "status": "CANCELADA"}
        ) as http:
            result = cancel_patient_appointment("user-token", claims, "HOSPITAL-2", "1")
            self.assertEqual(result["status"], "CANCELLED")
            self.assertEqual(http.call_args.kwargs["method"], "POST")

    @override_settings(HOSPITAL_3_API_URL="https://hospital-3.test")
    def test_simulated_payment_uses_hospital_price_and_scoped_rest_call(self):
        claims = {"sub": "user-ana", "roles": ["PACIENTE"]}
        with patch.object(KeycloakTokenBroker, "exchange", return_value="booking-token") as exchange, patch(
            "api.hospital_integration._json_request", return_value={"id": 2, "appointmentId": 5, "sourceHospital": "HOSPITAL-3", "amount": "45.00", "currency": "PEN", "status": "SIMULATED_APPROVED", "simulated": True, "duplicate": False}
        ) as http:
            result = simulate_hospital_payment("user-token", claims, "HOSPITAL-3", "5", "payment-operation-05")
        self.assertTrue(result["simulated"])
        self.assertEqual(http.call_args.kwargs["body"], {"operationRef": "payment-operation-05"})
        self.assertEqual(exchange.call_args.args[3], ["booking:reserve"])
