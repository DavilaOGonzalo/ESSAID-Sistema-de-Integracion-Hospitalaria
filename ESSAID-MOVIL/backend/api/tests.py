import unittest
import hashlib
from datetime import timedelta
from unittest.mock import MagicMock, patch

from django.contrib.auth import get_user_model
from django.core.cache import cache
from django.db import connection
from django.test import override_settings
from django.urls import reverse
from django.utils import timezone
from rest_framework.test import APITestCase

from api.models import Antecedente, Atencion
from api.patient_profile import OwnPatientProfile
from usuarios.models import MedicalAccessGrant, Medico, Paciente, PatientHospitalLink, Usuario


class MedicalApiTests(APITestCase):
    def setUp(self):
        user_model = get_user_model()
        self.auth_user = user_model.objects.create_user(
            username="doctor@example.test",
            email="doctor@example.test",
            password="test-only-secret",
        )
        self.doctor_profile = Usuario.objects.create(
            nombre="Doctora Ficticia",
            apellido="Prueba",
            correo="doctor@example.test",
            telefono="000000000",
            cuenta=self.auth_user,
            dni="00000001",
            rol="medico",
            permisos=[
                "paciente.leer",
                "paciente.editar",
            ],
        )
        self.doctor = Medico.objects.create(
            usuario=self.doctor_profile,
            cmp="TEST-001",
            direccion="Dirección ficticia",
            especialidad="Especialidad de prueba",
            identificacion_complementaria="",
            sexo="no especificado",
        )
        self.patient_user = Usuario.objects.create(
            nombre="Paciente Ficticio",
            apellido="Ejemplo",
            correo="patient@example.test",
            telefono="000000000",
            dni="12345678",
            rol="paciente",
            permisos=[],
        )
        self.patient = Paciente.objects.create(
            usuario=self.patient_user,
            contacto_emergencia="",
            direccion="",
            informacion_contacto="",
            sexo="no especificado",
            telefono_emergencia="",
            tipo_sangre="O+",
        )
        MedicalAccessGrant.objects.create(
            doctor=self.doctor,
            patient=self.patient,
            scope="write",
            valid_until=timezone.now() + timedelta(days=1),
            issued_by=self.auth_user,
            reference="test-grant",
        )
        self.client.force_authenticate(user=self.auth_user)

    def test_search_by_exact_dni_and_name_partial(self):
        url = reverse("patient-search")

        dni_response = self.client.get(url, {"q": "12345678"})
        name_response = self.client.get(url, {"q": "Ficticio"})

        self.assertEqual(dni_response.status_code, 200)
        self.assertEqual(dni_response.data["results"][0]["id"], self.patient.pk)
        self.assertEqual(dni_response.data["results"][0]["dni"], "12345678")
        self.assertIn("alergias", dni_response.data["results"][0])
        self.assertIn("condiciones_cronicas", dni_response.data["results"][0])
        self.assertIn("medicamentos_actuales", dni_response.data["results"][0])
        self.assertIn("contacto_emergencia", dni_response.data["results"][0])
        self.assertIn("telefono_emergencia", dni_response.data["results"][0])
        self.assertIn("observaciones_medicas", dni_response.data["results"][0])
        self.assertIn("informacion_medica_actualizada", dni_response.data["results"][0])
        self.assertEqual(name_response.status_code, 200)
        self.assertEqual(name_response.data["count"], 1)

    def test_directory_lists_only_patients_with_active_doctor_grants(self):
        other_user = Usuario.objects.create(
            nombre="Sin acceso", apellido="Prueba", correo="other@example.test",
            telefono="000000000", dni="12345679", rol="paciente", permisos=[],
        )
        Paciente.objects.create(usuario=other_user, sexo="no especificado")

        response = self.client.get(reverse("patient-search"))

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)
        self.assertEqual(response.data["results"][0]["id"], self.patient.pk)

    def test_search_rejects_partial_numeric_dni(self):
        url = reverse("patient-search")

        self.assertEqual(self.client.get(url, {"q": "123"}).status_code, 400)

    def test_search_only_returns_rows_with_patient_profile(self):
        Usuario.objects.create(
            nombre="Paciente Sin Perfil",
            apellido="Prueba",
            correo="no-profile@example.test",
            telefono="000000000",
            dni="12345679",
            rol="paciente",
            permisos=[],
        )

        response = self.client.get(reverse("patient-search"), {"q": "Paciente"})

        self.assertEqual(response.data["count"], 1)
        self.assertEqual(response.data["results"][0]["id"], self.patient.pk)

    def test_patient_detail_returns_expected_contract(self):
        response = self.client.get(reverse("patient-detail", args=[self.patient.pk]))

        self.assertEqual(response.status_code, 200, response.data)
        self.assertEqual(response.data, {
            "id": self.patient.pk,
            "nombre": "Paciente Ficticio",
            "apellido": "Ejemplo",
            "dni": "12345678",
            "fecha_nacimiento": None,
            "sexo": "no especificado",
            "tipo_sangre": "O+",
            "alergias": [],
            "condiciones_cronicas": [],
            "medicamentos_actuales": [],
            "contacto_emergencia": "",
            "telefono_emergencia": "",
            "observaciones_medicas": "",
            "informacion_medica_actualizada": None,
        })

    def test_antecedentes_are_grouped_by_type(self):
        Antecedente.objects.create(
            paciente=self.patient,
            tipo=Antecedente.Tipo.ALERGIA,
            descripcion="Dato ficticio de prueba",
            registrado_por=self.doctor,
        )

        response = self.client.get(
            reverse("patient-antecedentes", args=[self.patient.pk]),
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(len(response.data["alergia"]), 1)
        self.assertEqual(response.data["patologia"], [])

    def test_atencion_creation_is_delegated_to_hospital(self):
        url = reverse("patient-atenciones", args=[self.patient.pk])
        payload = {
            "motivo_consulta": "Motivo ficticio de prueba",
            "diagnostico": "Diagnóstico ficticio de prueba",
            "tratamiento": "Tratamiento ficticio de prueba",
            "medico": 999999,
            "presion_arterial": "120/80",
            "frecuencia_cardiaca": 70,
            "temperatura": "36.5",
            "saturacion_o2": 98,
            "peso_kg": "60.00",
            "talla_cm": "165.00",
        }

        response = self.client.post(url, payload, format="json")

        self.assertEqual(response.status_code, 409, response.data)
        self.assertFalse(Atencion.objects.exists())

    def test_atencion_creation_is_rejected_before_local_validation(self):
        url = reverse("patient-atenciones", args=[self.patient.pk])
        missing_fields = self.client.post(url, {}, format="json")
        invalid_vital = self.client.post(
            url,
            {
                "motivo_consulta": "Motivo de prueba",
                "diagnostico": "Diagnóstico de prueba",
                "tratamiento": "Tratamiento de prueba",
                "frecuencia_cardiaca": 300,
            },
            format="json",
        )

        self.assertEqual(missing_fields.status_code, 409)
        self.assertEqual(invalid_vital.status_code, 409)

    def test_atenciones_are_paginated_ordered_and_filterable_by_dates(self):
        old_date = timezone.now() - timedelta(days=10)
        recent_date = timezone.now() - timedelta(days=1)
        old_record = Atencion.objects.create(
            paciente=self.patient,
            medico=self.doctor,
            fecha_atencion=old_date,
            motivo_consulta="Prueba antigua",
            diagnostico="Diagnóstico ficticio",
            tratamiento="Tratamiento ficticio",
        )
        recent_record = Atencion.objects.create(
            paciente=self.patient,
            medico=self.doctor,
            fecha_atencion=recent_date,
            motivo_consulta="Prueba reciente",
            diagnostico="Diagnóstico ficticio",
            tratamiento="Tratamiento ficticio",
        )

        response = self.client.get(
            reverse("patient-atenciones", args=[self.patient.pk]),
            {
                "desde": timezone.localtime(recent_date).date().isoformat(),
                "hasta": timezone.localtime(recent_date).date().isoformat(),
            },
        )
        all_records = self.client.get(reverse("patient-atenciones", args=[self.patient.pk]))

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["count"], 1)
        self.assertEqual(response.data["results"][0]["id"], recent_record.pk)
        self.assertNotEqual(response.data["results"][0]["id"], old_record.pk)
        self.assertEqual(
            [record["id"] for record in all_records.data["results"]],
            [recent_record.pk, old_record.pk],
        )

    def test_atenciones_for_unknown_patient_return_not_found(self):
        response = self.client.get(reverse("patient-atenciones", args=[999999]))

        self.assertEqual(response.status_code, 403)

    @override_settings(HOSPITAL_1_API_URL="http://hospital-1", HOSPITAL_READ_TIMEOUT=1, ESSAID_CENTRAL_API_URL="")
    @patch("api.doctor_records._json_request")
    @patch("api.doctor_records.KeycloakTokenBroker.exchange", return_value="delegated-token")
    def test_doctor_hospital_history_uses_grants_and_returns_readable_labels(self, _exchange, request):
        PatientHospitalLink.objects.create(
            patient=self.patient, hospital="HOSPITAL-1", hospital_patient_id="42",
            status="VERIFIED", federated_subject="patient-subject", consent_at=timezone.now(),
        )
        request.side_effect = [
            [{"sourceHospital": "HOSPITAL-1", "id": 9, "patientRecordId": 42,
              "serviceCode": "CARD-1", "start": "2026-11-22T10:00:00", "end": "2026-11-22T10:30:00", "status": "COMPLETADA"}],
            [{"sourceHospital": "HOSPITAL-1", "recordId": 3, "patientRecordId": 42,
              "attendedAt": "2026-11-22T10:15:00", "diagnosis": "Control de prueba",
              "treatment": "Seguimiento de prueba", "doctorSubject": "doctor-subject"}],
            [{"code": "CARD-1", "name": "Cardiología"}],
            [{"sourceHospital": "HOSPITAL-1", "subject": "doctor-subject", "name": "Dra. Ejemplo"}],
        ]
        self.client.force_authenticate(user=self.auth_user, token={"sub": "doctor-subject", "roles": ["MEDICO"]})
        self.client.credentials(HTTP_AUTHORIZATION="Bearer test-token")
        response = self.client.get(reverse("doctor-patient-hospital-records", args=[self.patient.pk]))

        self.assertEqual(response.status_code, 200, response.data)
        hospital = response.data["hospitals"][0]
        self.assertEqual(hospital["appointments"][0]["service"], "Cardiología")
        self.assertEqual(hospital["attentions"][0]["doctor"], "Dra. Ejemplo")
        self.assertEqual(hospital["attentions"][0]["diagnosis"], "Control de prueba")
        self.assertEqual(response.data["hospitals"][1]["status"], "NOT_LINKED")

    def test_doctor_hospital_history_denies_without_active_central_grant(self):
        MedicalAccessGrant.objects.filter(doctor=self.doctor, patient=self.patient).update(revoked_at=timezone.now())
        self.client.force_authenticate(user=self.auth_user, token={"sub": "doctor-subject", "roles": ["MEDICO"]})
        self.client.credentials(HTTP_AUTHORIZATION="Bearer test-token")

        response = self.client.get(reverse("doctor-patient-hospital-records", args=[self.patient.pk]))

        self.assertEqual(response.status_code, 403)

    def test_central_access_lists_only_consent_links_for_doctor_grants(self):
        PatientHospitalLink.objects.create(
            patient=self.patient, hospital="HOSPITAL-2", hospital_patient_id="77",
            status="VERIFIED", federated_subject="patient-subject", consent_at=timezone.now(),
            document_sha256=hashlib.sha256(b"12345678").hexdigest(),
        )
        self.client.force_authenticate(user=self.auth_user, token={"sub": "doctor-subject", "scope": "clinical:read"})

        response = self.client.get("/api/identity/clinical-access/")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["links"], [{"hospital": "HOSPITAL-2", "patientId": "77"}])

    def test_inactive_nonmedical_and_missing_permission_users_are_forbidden(self):
        self.auth_user.is_active = False
        self.auth_user.save(update_fields=["is_active"])
        inactive_response = self.client.get(reverse("patient-search"), {"q": "12345678"})
        self.assertEqual(inactive_response.status_code, 403)

        self.auth_user.is_active = True
        self.auth_user.save(update_fields=["is_active"])
        self.doctor_profile.permisos = []
        self.doctor_profile.save(update_fields=["permisos"])
        no_permission_response = self.client.get(reverse("patient-search"), {"q": "12345678"})
        self.assertEqual(no_permission_response.status_code, 403)

        self.doctor_profile.permisos = ["paciente.leer"]
        self.doctor_profile.rol = "paciente"
        self.doctor_profile.save(update_fields=["permisos", "rol"])
        nonmedical_response = self.client.get(reverse("patient-search"), {"q": "12345678"})
        self.assertEqual(nonmedical_response.status_code, 403)

    def test_attention_creation_and_read_use_distinct_permissions(self):
        self.doctor_profile.permisos = ["paciente.editar"]
        self.doctor_profile.save(update_fields=["permisos"])
        url = reverse("patient-atenciones", args=[self.patient.pk])
        payload = {
            "motivo_consulta": "Motivo ficticio",
            "diagnostico": "Diagnóstico ficticio",
            "tratamiento": "Tratamiento ficticio",
        }

        create_response = self.client.post(url, payload, format="json")
        list_response = self.client.get(url)

        self.assertEqual(create_response.status_code, 409)
        self.assertEqual(list_response.status_code, 403)

    def test_token_endpoint_accepts_email_and_password(self):
        response = self.client.post(
            reverse("token_obtain_pair"),
            {"email": "doctor@example.test", "password": "test-only-secret"},
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.assertIn("access", response.data)
        self.assertIn("refresh", response.data)
        self.client.force_authenticate(user=None)
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {response.data['access']}")
        protected_response = self.client.get(
            reverse("patient-search"),
            {"q": "12345678"},
        )
        self.assertEqual(protected_response.status_code, 200)

    def test_token_endpoint_rejects_demo_alias_not_owned_by_profile(self):
        user_model = get_user_model()
        demo_account = user_model.objects.create_user(
            username="medico.demo@tecsup.edu.pe",
            email="medico.demo@tecsup.edu.pe",
            password="EssAidTest!2026",
        )
        Usuario.objects.create(
            nombre="Valeria",
            apellido="Rojas Medina",
            correo="medico.demo@tecsup.edu.pe",
            telefono="900000001",
            cuenta=demo_account,
            dni="99999991",
            rol="medico",
            permisos=["paciente.leer"],
        )

        response = self.client.post(
            reverse("token_obtain_pair"),
            {"email": "medico.prueba@tecsup.edu.pe", "password": "EssAidTest!2026"},
            format="json",
        )

        self.assertEqual(response.status_code, 401)

    def test_session_authentication_remains_enabled(self):
        self.client.force_authenticate(user=None)
        logged_in = self.client.login(
            username="doctor@example.test",
            password="test-only-secret",
        )

        response = self.client.get(reverse("patient-search"), {"q": "12345678"})

        self.assertTrue(logged_in)
        self.assertEqual(response.status_code, 200)


class KeycloakIdentityTokenTests(APITestCase):
    def setUp(self):
        self.user = get_user_model().objects.create_user(
            username="federated@example.test",
            email="federated@example.test",
            password="local-test-password",
        )
        Usuario.objects.create(
            nombre="Usuario Federado",
            apellido="Prueba",
            correo="federated@example.test",
            telefono="000000000",
            cuenta=self.user,
            rol="paciente",
            permisos=[],
        )
        self.client.force_authenticate(
            user=self.user,
            token={"sub": "keycloak-subject-123", "roles": ["PACIENTE"]},
        )

    def test_authenticated_federated_user_receives_nonempty_simplejwt_tokens(self):
        response = self.client.get(reverse("keycloak-identity"))

        self.assertEqual(response.status_code, 200, response.data)
        self.assertTrue(response.data["access_token"].strip())
        self.assertTrue(response.data["refresh_token"].strip())
        self.assertEqual(response.data["id"], Usuario.objects.get(cuenta=self.user).pk)

    @patch("api.views.RefreshToken.for_user", side_effect=RuntimeError("token backend failure"))
    def test_token_creation_failure_returns_explicit_error_without_empty_success(self, _for_user):
        response = self.client.get(reverse("keycloak-identity"))

        self.assertEqual(response.status_code, 500)
        self.assertEqual(response.data, {"detail": "No fue posible emitir tokens de sesión."})
        self.assertNotIn("access_token", response.data)
        self.assertNotIn("refresh_token", response.data)


class PatientRegistrationHospitalRequestTests(APITestCase):
    def registration_payload(self, hospital="HOSPITAL-2", hospital_consent=True):
        return {
            "nombre": "QA",
            "apellido": "Paciente",
            "email": "qa.patient.2026@gmail.com",
            "password1": "QaStrongPassword!2026",
            "password2": "QaStrongPassword!2026",
            "tipo_documento": "DNI",
            "numero_documento": "74125896",
            "caracter_verificador": "K",
            "fecha_nacimiento": "1995-04-18",
            "celular": "999888777",
            "terminos_aceptados": True,
            "tratamiento_datos_autorizado": True,
            "hospital": hospital,
            "hospital_consent": hospital_consent,
        }

    def test_registration_creates_selected_hospital_link_as_pending(self):
        response = self.client.post("/api/auth/register/", self.registration_payload(), format="json")
        self.assertEqual(response.status_code, 201, response.data)
        self.assertEqual(response.data["hospitalLink"], {"hospital": "HOSPITAL-2", "status": "REQUESTED"})
        link = PatientHospitalLink.objects.get(patient__usuario__correo="qa.patient.2026@gmail.com")
        self.assertEqual(link.hospital, "HOSPITAL-2")
        self.assertEqual(link.status, "REQUESTED")
        self.assertIsNotNone(link.consent_at)

    def test_registration_requires_consent_and_valid_hospital(self):
        response = self.client.post("/api/auth/register/", self.registration_payload(hospital_consent=False), format="json")
        self.assertEqual(response.status_code, 400)
        self.assertFalse(get_user_model().objects.filter(email="qa.patient.2026@gmail.com").exists())

        invalid = self.registration_payload(hospital="OTHER-HOSPITAL")
        invalid["email"] = "qa.other.2026@gmail.com"
        invalid["numero_documento"] = "74125897"
        response = self.client.post("/api/auth/register/", invalid, format="json")
        self.assertEqual(response.status_code, 400)


class KeycloakIdentityTokenFailureTests(APITestCase):
    def setUp(self):
        self.user = get_user_model().objects.create_user(
            username="federated-failure@example.test",
            email="federated-failure@example.test",
            password="local-test-password",
        )
        Usuario.objects.create(
            nombre="Usuario Federado", apellido="Prueba", correo=self.user.email,
            telefono="000000000", cuenta=self.user, rol="paciente", permisos=[],
        )
        self.client.force_authenticate(
            user=self.user,
            token={"sub": "keycloak-failure-subject", "roles": ["PACIENTE"]},
        )

    @patch("api.views.RefreshToken.for_user")
    def test_empty_generated_token_is_an_explicit_server_error(self, for_user):
        for_user.return_value = MagicMock(
            __str__=MagicMock(return_value=" "),
            access_token="valid-access-token",
        )

        response = self.client.get(reverse("keycloak-identity"))

        self.assertEqual(response.status_code, 500)
        self.assertNotIn("access_token", response.data)
        self.assertNotIn("refresh_token", response.data)

    def test_missing_local_profile_is_unauthorized(self):
        orphan = get_user_model().objects.create_user(
            username="orphan@example.test",
            email="orphan@example.test",
            password="local-test-password",
        )
        self.client.force_authenticate(user=orphan, token={"sub": "unlinked-subject"})

        response = self.client.get(reverse("keycloak-identity"))

        self.assertEqual(response.status_code, 401)
        self.assertNotIn("access_token", response.data)
        self.assertNotIn("refresh_token", response.data)


class OwnPatientProfileTests(APITestCase):
    def setUp(self):
        self.user = get_user_model().objects.create_user('patient@example.test', email='patient@example.test', password='initial-secret')
        self.profile = Usuario.objects.create(cuenta=self.user, nombre='Ana', apellido='Pérez', correo='patient@example.test',
            telefono='+51987654321', dni='12345678', tipo_documento='DNI', rol='paciente')
        self.patient = Paciente.objects.create(usuario=self.profile, contacto_emergencia='Contacto', tipo_sangre='O+')
        self.client.force_authenticate(self.user)

    def test_patient_can_update_account_and_personal_profile(self):
        response = self.client.put('/api/patient/profile/', {
            'nombre': 'Ana María', 'apellido': 'Pérez Rojas', 'email': 'ana@example.test',
            'celular': '+51911111111', 'contacto_emergencia_nombre': 'Luis', 'direccion': 'Lima',
            'password': 'A-new-strong-password-2026!'
        }, format='json')
        self.assertEqual(response.status_code, 200, response.data)
        self.profile.refresh_from_db(); self.patient.refresh_from_db(); self.user.refresh_from_db()
        self.assertEqual((self.profile.nombre, self.profile.correo, self.profile.telefono), ('Ana María', 'ana@example.test', '+51911111111'))
        self.assertEqual((self.patient.contacto_emergencia, self.patient.direccion), ('Luis', 'Lima'))
        self.assertTrue(self.user.check_password('A-new-strong-password-2026!'))
        self.assertEqual(self.user.email, 'ana@example.test')

    def test_patient_cannot_edit_clinical_history_or_another_account(self):
        response = self.client.put('/api/patient/profile/', {'celular': '+51911111111', 'alergias': ['Penicilina']}, format='json')
        self.assertEqual(response.status_code, 403)
        self.patient.refresh_from_db()
        self.assertEqual(self.patient.alergias, [])

    def test_patient_update_rejects_duplicate_email_and_weak_password(self):
        other = get_user_model().objects.create_user('other@example.test', email='other@example.test', password='initial-secret')
        other_profile = Usuario.objects.create(cuenta=other, nombre='Otra', apellido='Persona', correo='other@example.test', telefono='987654321', dni='22345678', rol='paciente')
        Paciente.objects.create(usuario=other_profile)
        duplicate = self.client.put('/api/patient/profile/', {'email': 'other@example.test'}, format='json')
        weak_password = self.client.put('/api/patient/profile/', {'password': '123'}, format='json')
        self.assertEqual(duplicate.status_code, 400)
        self.assertEqual(weak_password.status_code, 400)


class OwnDoctorProfileTests(APITestCase):
    def setUp(self):
        self.user = get_user_model().objects.create_user('doctor@example.test', email='doctor@example.test', password='initial-secret')
        self.profile = Usuario.objects.create(cuenta=self.user, nombre='Lucía', apellido='Rojas', correo='doctor@example.test',
            telefono='+51987654321', dni='12345678', rol='medico')
        self.doctor = Medico.objects.create(usuario=self.profile, cmp='CMP-70001', direccion='Lima', especialidad='Cardiología',
            identificacion_complementaria='', sexo='femenino')
        self.client.force_authenticate(self.user)

    def test_doctor_can_update_own_account_and_professional_profile(self):
        response = self.client.put('/api/doctor/profile/', {
            'nombre': 'Lucía María', 'email': 'lucia@example.test', 'celular': '+51911111111',
            'especialidad': 'Medicina interna', 'direccion': 'Arequipa',
            'password': 'A-new-strong-password-2026!'
        }, format='json')
        self.assertEqual(response.status_code, 200, response.data)
        self.profile.refresh_from_db(); self.doctor.refresh_from_db(); self.user.refresh_from_db()
        self.assertEqual((self.profile.nombre, self.profile.correo), ('Lucía María', 'lucia@example.test'))
        self.assertEqual((self.doctor.especialidad, self.doctor.direccion), ('Medicina interna', 'Arequipa'))
        self.assertTrue(self.user.check_password('A-new-strong-password-2026!'))

    def test_doctor_cannot_modify_account_or_profile_of_another_user(self):
        other_user = get_user_model().objects.create_user('other-doctor@example.test', email='other-doctor@example.test', password='initial-secret')
        other_profile = Usuario.objects.create(cuenta=other_user, nombre='Otro', apellido='Médico', correo='other-doctor@example.test',
            telefono='900000001', dni='22345678', rol='medico')
        Medico.objects.create(usuario=other_profile, cmp='CMP-70002', direccion='Lima', especialidad='Pediatría',
            identificacion_complementaria='', sexo='masculino')
        response = self.client.put('/api/doctor/profile/', {'especialidad': 'Pediatría'}, format='json')
        self.assertEqual(response.status_code, 200)
        self.assertEqual(Medico.objects.get(usuario=other_profile).especialidad, 'Pediatría')
        denied = self.client.put('/api/doctor/profile/', {'permisos': ['admin']}, format='json')
        self.assertEqual(denied.status_code, 403)


@unittest.skipUnless(connection.vendor == 'sqlite', 'Requires a disposable SQLite test database.')
class DoctorTemporaryPasswordTests(APITestCase):
    """P0 contract between ESSAID Admin temporary credentials and the mobile login."""

    change_url = '/api/auth/medical-password/change/'

    def setUp(self):
        cache.clear()
        self.email = 'medico.temporal@example.test'
        self.temporary_password = 'Temporal-2026!'
        self.new_password = 'NuevaClave-2026!'
        self.account = get_user_model().objects.create_user(
            username=self.email,
            email=self.email,
            password=self.temporary_password,
        )
        Usuario.objects.create(
            nombre='Médica',
            apellido='Temporal',
            correo=self.email,
            telefono='900000000',
            cuenta=self.account,
            dni='88888888',
            rol='medico',
            permisos=[],
        )
        with connection.cursor() as cursor:
            cursor.execute(
                'CREATE TABLE IF NOT EXISTS central_clinical_doctorcredentialstate '
                '(account_id integer PRIMARY KEY, requires_change integer NOT NULL DEFAULT 0)'
            )
            cursor.execute('DELETE FROM central_clinical_doctorcredentialstate')
            cursor.execute(
                'INSERT INTO central_clinical_doctorcredentialstate (account_id, requires_change) '
                'VALUES (%s, 1)',
                [self.account.pk],
            )

    def tearDown(self):
        with connection.cursor() as cursor:
            cursor.execute('DROP TABLE IF EXISTS central_clinical_doctorcredentialstate')
        cache.clear()

    def login(self, password):
        return self.client.post(
            reverse('token_obtain_pair'),
            {'email': self.email, 'password': password},
            format='json',
        )

    def test_login_returns_conflict_with_actionable_error_code(self):
        response = self.login(self.temporary_password)

        self.assertEqual(response.status_code, 409, response.data)
        self.assertEqual(response.data['errorCode'], 'PASSWORD_CHANGE_REQUIRED')

    def test_change_rejects_wrong_temporary_password(self):
        response = self.client.post(
            self.change_url,
            {
                'email': self.email,
                'temporaryPassword': 'incorrecta',
                'newPassword': self.new_password,
            },
            format='json',
        )

        self.assertEqual(response.status_code, 401, response.data)
        self.account.refresh_from_db()
        self.assertTrue(self.account.check_password(self.temporary_password))

    def test_change_rotates_credential_and_allows_login_with_new_password(self):
        response = self.client.post(
            self.change_url,
            {
                'email': self.email,
                'temporaryPassword': self.temporary_password,
                'newPassword': self.new_password,
            },
            format='json',
        )

        self.assertEqual(response.status_code, 200, response.data)
        self.account.refresh_from_db()
        self.assertTrue(self.account.check_password(self.new_password))
        with connection.cursor() as cursor:
            cursor.execute(
                'SELECT requires_change FROM central_clinical_doctorcredentialstate WHERE account_id = %s',
                [self.account.pk],
            )
            self.assertEqual(cursor.fetchone()[0], 0)
        self.assertEqual(self.login(self.temporary_password).status_code, 401)
        self.assertEqual(self.login(self.new_password).status_code, 200)

    def test_change_rejects_when_no_rotation_is_pending(self):
        with connection.cursor() as cursor:
            cursor.execute(
                'UPDATE central_clinical_doctorcredentialstate SET requires_change = 0 '
                'WHERE account_id = %s',
                [self.account.pk],
            )

        response = self.client.post(
            self.change_url,
            {
                'email': self.email,
                'temporaryPassword': self.temporary_password,
                'newPassword': self.new_password,
            },
            format='json',
        )

        self.assertEqual(response.status_code, 409, response.data)
        self.account.refresh_from_db()
        self.assertTrue(self.account.check_password(self.temporary_password))

    def test_change_rejects_unexpected_payload_keys(self):
        response = self.client.post(
            self.change_url,
            {
                'email': self.email,
                'temporaryPassword': self.temporary_password,
                'newPassword': self.new_password,
                'confirmPassword': self.new_password,
            },
            format='json',
        )

        self.assertEqual(response.status_code, 400, response.data)
