"""Read-only backchannel used by the central API to enforce consent and clinician grants."""
import hashlib
import jwt
from django.conf import settings
from django.utils import timezone
from rest_framework.authentication import BaseAuthentication
from rest_framework.exceptions import AuthenticationFailed
from rest_framework.response import Response
from rest_framework.views import APIView
from usuarios.models import FederatedIdentityBinding,MedicalAccessGrant,PatientHospitalLink,Usuario
from .keycloak_authentication import _jwks_client


class CentralAccessAuthentication(BaseAuthentication):
    def authenticate(self,request):
        header=request.headers.get('Authorization','')
        if not header.startswith('Bearer '):return None
        try:
            key=_jwks_client(settings.KEYCLOAK_JWK_SET_URI).get_signing_key_from_jwt(header[7:])
            claims=jwt.decode(header[7:],key.key,algorithms=['RS256'],issuer=settings.KEYCLOAK_ISSUER_URI,
                audience=settings.ESSAID_CENTRAL_AUDIENCE,options={'require':['sub','exp','aud','iss']})
            if claims.get('azp')!=settings.ESSAID_MOBILE_CLIENT_ID or not set(str(claims.get('scope','')).split()).intersection({'clinical:read','fhir:write'}):raise ValueError()
            binding=FederatedIdentityBinding.objects.select_related('account').get(issuer=settings.KEYCLOAK_ISSUER_URI,subject=claims['sub'],account__is_active=True)
        except (jwt.PyJWTError,ValueError,FederatedIdentityBinding.DoesNotExist) as e:
            raise AuthenticationFailed('Token de verificación de acceso inválido.') from e
        return binding.account,claims

    def authenticate_header(self,request):return 'Bearer'


class ClinicalAccessCheck(APIView):
    authentication_classes=(CentralAccessAuthentication,)
    def get(self,request):
        profile=Usuario.objects.filter(cuenta=request.user).select_related('medico').first()
        if profile and profile.rol=='medico' and hasattr(profile,'medico'):
            granted_patients=MedicalAccessGrant.objects.filter(doctor=profile.medico,scope__in=('read','write'),
                revoked_at__isnull=True,valid_until__gt=timezone.now()).values('patient_id')
            links=PatientHospitalLink.objects.select_related('patient__usuario').filter(patient_id__in=granted_patients,
                status='VERIFIED',revoked_at__isnull=True,consent_at__isnull=False)
        else:
            links=PatientHospitalLink.objects.select_related('patient__usuario').filter(patient__usuario__cuenta=request.user,
                federated_subject=request.auth['sub'],status='VERIFIED',revoked_at__isnull=True,consent_at__isnull=False)
        active=[]
        for link in links:
            digest=hashlib.sha256((link.patient.usuario.dni or '').encode()).hexdigest()
            if digest==link.document_sha256:
                active.append({'hospital':link.hospital,'patientId':link.hospital_patient_id})
        trusted_subjects=list(FederatedIdentityBinding.objects.filter(
            account=request.user,
        ).values_list('subject',flat=True).distinct())
        if request.auth['sub'] not in trusted_subjects:
            trusted_subjects.append(request.auth['sub'])
        return Response({'subject':request.auth['sub'],'links':active,'trustedSubjects':trusted_subjects})
