from django.urls import path
from rest_framework_simplejwt.views import TokenRefreshView

from .views import (
    EmailTokenObtainPairView,
    PatientAntecedentesView,
    PatientAtencionesView,
    PatientDetailView,
    PatientSearchView,
    PatientHospitalRecordsView,
    PatientHospitalAppointmentReservationView,
    PatientHospitalAvailabilityView,
    PatientHospitalAppointmentCancelView,
    PatientHospitalPaymentSimulationView,
    PatientHospitalDirectoryView,
    PatientHospitalServicesView,
    KeycloakIdentityView,
    AllPatientsDirectoryView,
)
from .registration import PatientRegistrationView
from .appointment_list import OwnHospitalAppointments
from .patient_profile import OwnDoctorProfile, OwnPatientProfile
from .session_views import LogoutView
from .medical_password import ChangeTemporaryDoctorPassword
from .federation_bridge import AssertionJWKS
from .doctor_integration import HospitalDoctorProxy
from .doctor_records import DoctorPatientHospitalRecordsView
from .clinical_access import ClinicalAccessCheck
from .admin_hospital_catalog import AdminHospitalCatalog
from .linking import OwnHospitalLinks, ConfirmOwnHospitalLink, RevokeOwnHospitalLink, BindFederatedIdentity, GrantMedicalAccess, AdminPatientHospitalLinks
from .admin_identity import AdminIdentityLogin, AdminIdentityMe, AdminAccounts, AdminProvisionDoctorIdentity
from .activity import OwnActivityView

urlpatterns = [
    path('actividad/mia/', OwnActivityView.as_view(), name='own-activity'),
    path('paciente/citas/',OwnHospitalAppointments.as_view(),name='own-hospital-appointments'),
    path('identity/admin/hospital-catalog/<str:hospital>/<str:resource>/', AdminHospitalCatalog.as_view()),
    path('identity/admin/hospital-catalog/<str:hospital>/<str:resource>/<int:record_id>/', AdminHospitalCatalog.as_view()),
    path('identity/clinical-access/', ClinicalAccessCheck.as_view()),
    path('medico/hospitales/<str:hospital>/<str:resource>/', HospitalDoctorProxy.as_view()),
    path('medico/hospitales/<str:hospital>/<str:resource>/<int:record_id>/', HospitalDoctorProxy.as_view()),
    path('medico/pacientes/<int:paciente_id>/expediente-hospitales/', DoctorPatientHospitalRecordsView.as_view(), name='doctor-patient-hospital-records'),
    path('identity/jwks/', AssertionJWKS.as_view()),
    path('auth/logout/', LogoutView.as_view()),
    path('auth/medical-password/change/', ChangeTemporaryDoctorPassword.as_view()),
    path('paciente/vinculaciones/', OwnHospitalLinks.as_view()),
    path('paciente/vinculaciones/<str:hospital>/confirmar/', ConfirmOwnHospitalLink.as_view()),
    path('paciente/vinculaciones/<str:hospital>/revocar/', RevokeOwnHospitalLink.as_view()),
    path('identity/admin/federated-bindings/', BindFederatedIdentity.as_view()),
    path('identity/admin/medical-provision/', AdminProvisionDoctorIdentity.as_view()),
    path('identity/admin/medical-grants/', GrantMedicalAccess.as_view()),
    path('identity/admin/patient-links/', AdminPatientHospitalLinks.as_view()),
    path('identity/admin/patient-links/<int:link_id>/approve/', AdminPatientHospitalLinks.as_view()),
    path('patient/profile/', OwnPatientProfile.as_view()),
    path('doctor/profile/', OwnDoctorProfile.as_view()),
    path('identity/admin/login/', AdminIdentityLogin.as_view()),
    path('identity/admin/me/', AdminIdentityMe.as_view()),
    path('identity/admin/accounts/', AdminAccounts.as_view()),
    path('identity/admin/accounts/<int:account_id>/', AdminAccounts.as_view()),
    path("auth/register/", PatientRegistrationView.as_view(), name="patient-registration"),
    path("auth/token/", EmailTokenObtainPairView.as_view(), name="token_obtain_pair"),
    path("auth/token/refresh/", TokenRefreshView.as_view(), name="token_refresh"),
    path("auth/identity/", KeycloakIdentityView.as_view(), name="keycloak-identity"),
    path("paciente/expediente-hospitales/", PatientHospitalRecordsView.as_view(), name="patient-hospital-records"),
    path("paciente/hospitales/", PatientHospitalDirectoryView.as_view(), name="patient-hospital-directory"),
    path("paciente/hospitales/<str:hospital_code>/servicios/", PatientHospitalServicesView.as_view(), name="patient-hospital-services"),
    path("paciente/hospitales/<str:hospital_code>/citas/reservas/", PatientHospitalAppointmentReservationView.as_view(), name="patient-hospital-appointment-reservation"),
    path("paciente/hospitales/<str:hospital_code>/servicios/<str:service_code>/disponibilidad/", PatientHospitalAvailabilityView.as_view(), name="patient-hospital-availability"),
    path("paciente/hospitales/<str:hospital_code>/citas/<str:appointment_id>/cancelar/", PatientHospitalAppointmentCancelView.as_view(), name="patient-hospital-appointment-cancel"),
    path("paciente/hospitales/<str:hospital_code>/citas/<str:appointment_id>/pagos/simular/", PatientHospitalPaymentSimulationView.as_view(), name="patient-hospital-payment-simulation"),
    path("medico/pacientes/", PatientSearchView.as_view(), name="patient-search"),
    path("medico/pacientes/<int:pk>/", PatientDetailView.as_view(), name="patient-detail"),
    path("medico/pacientes/todos/", AllPatientsDirectoryView.as_view(), name="all-patients-directory"),
    path(
        "medico/pacientes/<int:paciente_id>/antecedentes/",
        PatientAntecedentesView.as_view(),
        name="patient-antecedentes",
    ),
    path(
        "medico/pacientes/<int:paciente_id>/atenciones/",
        PatientAtencionesView.as_view(),
        name="patient-atenciones",
    ),
]
