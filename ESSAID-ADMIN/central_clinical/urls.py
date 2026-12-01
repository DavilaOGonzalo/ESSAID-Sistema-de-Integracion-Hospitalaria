from django.urls import path

from .views import ClinicalResourceDetailView, ClinicalResourceListView, FHIRIngestView, MyClinicalResourceListView, MyAuditEventsView
from .operations_views import AppointmentOperationsView

urlpatterns = [
    path("fhir/resources/", FHIRIngestView.as_view(), name="fhir-ingest-list"),
    path("fhir/me/", MyClinicalResourceListView.as_view(), name="fhir-my-resources"),
    path("audit/me/", MyAuditEventsView.as_view(), name="audit-my-events"),
    path("fhir/resources/<int:pk>/", ClinicalResourceDetailView.as_view(), name="fhir-resource-detail"),
    path("fhir/patients/<str:source_hospital>/<str:source_patient_id>/", ClinicalResourceListView.as_view(), name="fhir-patient-resources"),
    path("operations/appointments/", AppointmentOperationsView.as_view(), name="appointment-operations"),
]
