import hashlib
from rest_framework import serializers
from django.db import transaction
from django.utils import timezone
from rest_framework.exceptions import ValidationError, PermissionDenied
from rest_framework.response import Response
from rest_framework.views import APIView
from usuarios.models import Paciente, PatientHospitalLink, FederatedIdentityBinding, MedicalAccessGrant
from .keycloak_authentication import KeycloakUserAuthentication
from .federation_bridge import IntegratedUserAuthentication
from .hospital_integration import HOSPITALS, KeycloakTokenBroker, _json_request, IntegrationError
from django.conf import settings
from .admin_identity import AdminIdentityMe


def own_patient(user):
    patient = Paciente.objects.filter(usuario__cuenta=user, usuario__rol='paciente').first()
    if not patient:
        raise PermissionDenied('Se requiere un perfil paciente propio.')
    return patient


def link_data(link):
    return {'hospital': link.hospital, 'status': link.status, 'hospitalPatientId': link.hospital_patient_id or None,
            'consentAt': link.consent_at, 'verifiedAt': link.verified_at, 'revokedAt': link.revoked_at}


class OwnHospitalLinks(APIView):
    def get(self, request):
        return Response({'links': [link_data(x) for x in own_patient(request.user).hospital_links.all()]})

    def post(self, request):
        hospital = request.data.get('hospital')
        if hospital not in {x[0] for x in HOSPITALS} or request.data.get('consent') is not True:
            raise ValidationError('Selecciona un hospital y expresa tu consentimiento.')
        if set(request.data) - {'hospital', 'consent'}:
            raise ValidationError('El identificador hospitalario se verifica en el servidor.')
        with transaction.atomic():
            link, _ = PatientHospitalLink.objects.get_or_create(patient=own_patient(request.user), hospital=hospital)
            if link.status != 'VERIFIED':
                link.status='REQUESTED'; link.consent_at=timezone.now(); link.revoked_at=None
                link.save()
        return Response(link_data(link), status=201)


class ConfirmOwnHospitalLink(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def post(self, request, hospital):
        patient = own_patient(request.user)
        link = patient.hospital_links.filter(hospital=hospital, status='REQUESTED', consent_at__isnull=False).first()
        if not link:
            raise ValidationError('Solicita primero la vinculación y expresa tu consentimiento.')
        config = next((x for x in HOSPITALS if x[0] == hospital), None)
        if not config:
            raise ValidationError('Hospital inválido.')
        try:
            token = KeycloakTokenBroker().exchange(request.headers['Authorization'][7:], request.auth['sub'], config[2], ['patient:read'])
            dto = _json_request(getattr(settings, config[1]).rstrip('/')+'/api/pacientes/me', token, timeout=5)
        except IntegrationError:
            return Response({'error': 'No se pudo obtener la verificación hospitalaria; la vinculación no concede acceso.'}, status=503)
        # Both the subject-authorized /me endpoint and the document must match. Never bind by DNI alone.
        if dto.get('sourceHospital') != hospital or str(dto.get('document','')).casefold() != (patient.usuario.dni or '').casefold():
            raise PermissionDenied('La identidad verificada por el hospital no corresponde a tu perfil.')
        link.status='VERIFIED'; link.hospital_patient_id=str(dto['recordId']); link.federated_subject=request.auth['sub']
        link.document_sha256=hashlib.sha256((patient.usuario.dni or '').encode()).hexdigest()
        link.verification_reference='hospital-subject-me'; link.verified_at=timezone.now(); link.revoked_at=None; link.save()
        return Response(link_data(link))


class RevokeOwnHospitalLink(APIView):
    def post(self, request, hospital):
        link=own_patient(request.user).hospital_links.filter(hospital=hospital).first()
        if not link:
            raise ValidationError('Vinculación inexistente.')
        link.status='REVOKED';link.revoked_at=timezone.now();link.save(update_fields=['status','revoked_at'])
        return Response(link_data(link))


class BindFederatedIdentity(AdminIdentityMe):
    def post(self, request):
        from django.contrib.auth import get_user_model
        from urllib.parse import urlsplit
        if not isinstance(request.data,dict) or set(request.data) != {'account_id','issuer','subject','verification_reference'}:
            raise ValidationError('Se requiere cuenta, emisor, sujeto y referencia de verificación presencial/OIDC.')
        class BindingInput(serializers.Serializer):
            account_id=serializers.IntegerField(min_value=1)
            issuer=serializers.URLField(max_length=300)
            subject=serializers.CharField(max_length=160)
            verification_reference=serializers.CharField(max_length=160)
        serializer=BindingInput(data=request.data);serializer.is_valid(raise_exception=True)
        data=serializer.validated_data
        if data['issuer'] != settings.KEYCLOAK_ISSUER_URI or not urlsplit(data['issuer']).netloc:
            raise ValidationError('El emisor debe ser el proveedor configurado.')
        account=get_user_model().objects.filter(pk=data['account_id'],is_active=True).first()
        if not account:
            raise ValidationError('Cuenta activa inexistente.')
        from django.db import IntegrityError
        try:
            binding=FederatedIdentityBinding.objects.create(account=account, issuer=data['issuer'],
                subject=data['subject'], verified_by=request.user, verification_reference=data['verification_reference'])
        except IntegrityError:
            return Response({'error':'La identidad o cuenta ya tienen una vinculación. Revisión administrativa necesaria.'},status=409)
        return Response({'id':binding.pk,'account_id':account.pk,'verified_at':binding.verified_at},status=201)


class GrantMedicalAccess(AdminIdentityMe):
    def post(self, request):
        from usuarios.models import Medico
        from django.utils.dateparse import parse_datetime
        if not isinstance(request.data,dict) or set(request.data) != {'doctor_id','patient_id','scope','valid_until','reference'}:
            raise ValidationError('Indica médico, paciente, alcance, vencimiento y referencia asistencial.')
        class GrantInput(serializers.Serializer):
            doctor_id=serializers.IntegerField(min_value=1)
            patient_id=serializers.IntegerField(min_value=1)
            scope=serializers.ChoiceField(choices=('read','write'))
            valid_until=serializers.DateTimeField()
            reference=serializers.CharField(max_length=160)
        serializer=GrantInput(data=request.data);serializer.is_valid(raise_exception=True)
        data=serializer.validated_data;until=data['valid_until']
        original_until=parse_datetime(str(request.data['valid_until']))
        if not original_until or timezone.is_naive(original_until) or until<=timezone.now():
            raise ValidationError('Indica alcance, vencimiento con zona horaria y referencia asistencial.')
        doctor=Medico.objects.filter(pk=data.get('doctor_id'),usuario__rol='medico',usuario__cuenta__is_active=True).first()
        patient=Paciente.objects.filter(pk=data.get('patient_id')).first()
        if not doctor or not patient:
            raise ValidationError('Médico o paciente inválidos.')
        grant=MedicalAccessGrant.objects.create(doctor=doctor,patient=patient,scope=data['scope'],valid_until=until,
            issued_by=request.user,reference=data['reference'])
        return Response({'id':grant.pk,'valid_until':grant.valid_until},status=201)
