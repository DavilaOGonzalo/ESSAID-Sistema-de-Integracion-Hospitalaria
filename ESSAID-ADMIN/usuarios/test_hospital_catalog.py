from unittest.mock import patch

from django.contrib.auth import get_user_model
from django.test import TestCase


class HospitalScheduleGenerationProxyTests(TestCase):
    def setUp(self):
        self.admin = get_user_model().objects.create_superuser(
            username="qa-admin", email="qa-admin@example.test", password="QA-only-secret-2026!"
        )
        self.client.force_login(self.admin)
        session = self.client.session
        session["identity_admin_token"] = "qa-admin-token"
        session.save()

    @patch("usuarios.identity_gateway.identity_call")
    @patch("usuarios.hospital_catalog.identity_call")
    def test_only_forwards_schedule_generation_post_to_hospital_service(self, identity_call, identity_me_call):
        identity_me_call.return_value = (200, {"id": "qa-admin", "usuario": "qa-admin", "permissions": ["*"]})
        identity_call.return_value = (201, {"generated": 20, "skippedExisting": 0})
        response = self.client.post(
            "/api/admin/hospital-catalog/HOSPITAL-2/horarios-generar/",
            data={"daysOfWeek": ["MONDAY"], "startTime": "09:00:00"},
            content_type="application/json",
        )

        self.assertEqual(response.status_code, 201, response.content)
        identity_call.assert_any_call(
            "hospital-catalog/HOSPITAL-2/horarios-generar/",
            "POST",
            {"daysOfWeek": ["MONDAY"], "startTime": "09:00:00"},
            "qa-admin-token",
        )

    def test_rejects_mutating_an_existing_hospital_schedule_from_central_route(self):
        response = self.client.put(
            "/api/admin/hospital-catalog/HOSPITAL-2/horarios/1/",
            data={},
            content_type="application/json",
        )

        self.assertEqual(response.status_code, 405)

    @patch("usuarios.identity_gateway.identity_call")
    def test_global_admin_can_read_patient_link_requests_through_identity_service(self, identity_call):
        identity_call.side_effect = [
            (200, {"id": self.admin.pk, "usuario": self.admin.username, "permissions": []}),
            (200, {"requests": [{"id": 12, "hospital": "HOSPITAL-2", "document": "74125896"}]}),
        ]

        response = self.client.get("/api/admin/vinculos-pacientes/")

        self.assertEqual(response.status_code, 200, response.content)
        self.assertEqual(response.json()["requests"][0]["id"], 12)
        identity_call.assert_any_call("patient-links/", "GET", None, "qa-admin-token")
