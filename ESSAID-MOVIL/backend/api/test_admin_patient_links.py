from datetime import date
from unittest.mock import patch

from django.contrib.auth import get_user_model
from rest_framework.test import APITestCase
from rest_framework_simplejwt.tokens import Token

from api.admin_identity import AdminToken
from usuarios.models import Paciente, PatientHospitalLink, Usuario


class AdminPatientHospitalLinkTests(APITestCase):
    def setUp(self):
        user_model = get_user_model()
        self.admin = user_model.objects.create_superuser('global-admin', 'admin@example.test', 'Qa-only-Password!2026')
        self.account = user_model.objects.create_user('new-patient@example.test', 'new-patient@example.test', 'Qa-only-Password!2026')
        self.profile = Usuario.objects.create(
            nombre='Ana', apellido='Paciente', correo=self.account.email, telefono='999111222',
            cuenta=self.account, dni='74125896', tipo_documento='DNI', rol='paciente', permisos=[],
        )
        self.patient = Paciente.objects.create(usuario=self.profile, fecha_nacimiento=date(1995, 4, 18))
        self.link = PatientHospitalLink.objects.create(
            patient=self.patient, hospital='HOSPITAL-2', status='REQUESTED', consent_at='2026-12-01T12:00:00Z'
        )
        token = AdminToken.for_user(self.admin)
        token['aud'] = 'essaid-admin-identity'
        token['iss'] = 'essaid-local-identity'
        self.client.credentials(HTTP_AUTHORIZATION=f'Bearer {token}')

    def test_global_admin_can_list_pending_request_with_only_verification_data(self):
        response = self.client.get('/api/identity/admin/patient-links/')
        self.assertEqual(response.status_code, 200, response.data)
        self.assertEqual(response.data['requests'][0]['id'], self.link.pk)
        self.assertEqual(response.data['requests'][0]['document'], '74125896')
        self.assertNotIn('allergies', response.data['requests'][0])

    @patch('api.sync_queue.enqueue')
    @patch('api.hospital_integration._json_request')
    @patch('api.hospital_integration.KeycloakTokenBroker.exchange', return_value='hospital-admin-token')
    @patch('api.federation_bridge.federated_token')
    def test_admin_verification_creates_hospital_demographic_record_and_queues_sync(
        self, federated_token, _exchange, json_request, enqueue
    ):
        federated_token.side_effect = [
            ('patient-token', {'sub': 'patient-sub'}),
            ('admin-token', {'sub': 'admin-sub'}),
        ]
        json_request.side_effect = [[], {
            'sourceHospital': 'HOSPITAL-2', 'recordId': 321,
            'firstName': 'Ana', 'lastName': 'Paciente', 'document': '74125896',
        }]

        response = self.client.post(
            f'/api/identity/admin/patient-links/{self.link.pk}/approve/',
            {'verification_reference': 'DNI cotejado en admisión'}, format='json',
        )

        self.assertEqual(response.status_code, 200, response.data)
        self.link.refresh_from_db()
        self.assertEqual(self.link.status, 'VERIFIED')
        self.assertEqual(self.link.hospital_patient_id, '321')
        self.assertEqual(self.link.federated_subject, 'patient-sub')
        self.assertTrue(self.link.verification_reference.startswith(f'admin:{self.admin.pk}:'))
        self.assertEqual(json_request.call_count, 2)
        self.assertEqual(json_request.call_args_list[1].kwargs['body']['subjectId'], 'patient-sub')
        enqueue.assert_called_once_with('HOSPITAL-2', subject='patient-sub')

    def test_non_admin_cannot_read_pending_patient_requests(self):
        self.client.credentials()
        response = self.client.get('/api/identity/admin/patient-links/')
        self.assertEqual(response.status_code, 401)
