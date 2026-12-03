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


class AdminPatientHospitalLinks(AdminIdentityMe):
    """Global administrators verify a patient's identity before creating hospital access."""

    def get(self, request):
        links = PatientHospitalLink.objects.select_related('patient__usuario').filter(
            status='REQUESTED', consent_at__isnull=False, revoked_at__isnull=True
        ).order_by('consent_at', 'pk')
        return Response({'requests': [{
            'id': link.pk,
            'hospital': link.hospital,
            'requestedAt': link.consent_at,
            'name': f'{link.patient.usuario.nombre} {link.patient.usuario.apellido}'.strip(),
            'document': link.patient.usuario.dni,
            'documentType': link.patient.usuario.tipo_documento,
            'birthDate': link.patient.fecha_nacimiento,
            'email': link.patient.usuario.correo,
            'phone': link.patient.usuario.telefono,
        } for link in links]})

    def post(self, request, link_id=None):
        class VerificationInput(serializers.Serializer):
            verification_reference = serializers.CharField(min_length=3, max_length=160, trim_whitespace=True)

        if link_id is None:
            return Response({'error': 'Indica la solicitud que se va a verificar.'}, status=400)
        serializer = VerificationInput(data=request.data)
        serializer.is_valid(raise_exception=True)

        from .federation_bridge import federated_token
        from .sync_queue import enqueue
        from .hospital_integration import KeycloakTokenBroker, HOSPITALS, _json_request, IntegrationError
        from django.conf import settings
        import hashlib
        import unicodedata

        with transaction.atomic():
            link = PatientHospitalLink.objects.select_for_update().select_related(
                'patient__usuario__cuenta'
            ).filter(pk=link_id, status='REQUESTED', consent_at__isnull=False,
                      revoked_at__isnull=True).first()
            if not link:
                return Response({'error': 'La solicitud ya fue atendida o no existe.'}, status=409)
            profile = link.patient.usuario
            patient_account = profile.cuenta
            if not patient_account or not patient_account.is_active or not profile.dni:
                return Response({'error': 'La cuenta o el documento del paciente no están disponibles.'}, status=409)
            config = next((item for item in HOSPITALS if item[0] == link.hospital), None)
            if not config:
                return Response({'error': 'El hospital de la solicitud no está configurado.'}, status=409)
            try:
                _, patient_claims = federated_token(patient_account)
                admin_token, admin_claims = federated_token(request.user)
                broker = KeycloakTokenBroker()
                admin_hospital_token = broker.exchange(
                    admin_token, admin_claims['sub'], config[2], ['patient:read']
                )
                hospital_url = getattr(settings, config[1]).rstrip('/')
                existing_patients = _json_request(f'{hospital_url}/api/admin/pacientes', admin_hospital_token, timeout=5)
                if not isinstance(existing_patients, list):
                    raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
                def normalized(value):
                    value = unicodedata.normalize('NFKD', str(value or '').casefold())
                    return ' '.join(''.join(ch for ch in value if not unicodedata.combining(ch)).split())

                matches = [row for row in existing_patients if isinstance(row, dict)
                           and str(row.get('document', '')).strip().casefold() == profile.dni.strip().casefold()]
                patient_subject = patient_claims['sub']
                if len(matches) > 1:
                    return Response({'error': 'El hospital tiene registros duplicados para ese documento; requiere revisión manual.'}, status=409)
                if matches:
                    row = matches[0]
                    same_demographics = (
                        normalized(row.get('firstName')) == normalized(profile.nombre)
                        and normalized(row.get('lastName')) == normalized(profile.apellido)
                        and (not row.get('birthDate') or str(row.get('birthDate')) == str(link.patient.fecha_nacimiento))
                    )
                    if not same_demographics:
                        return Response({'error': 'Los datos no coinciden con la ficha del hospital; no se vinculó.'}, status=409)
                    if str(row.get('subjectId', '')) != patient_subject:
                        return Response({'error': 'El documento ya pertenece a otra identidad del hospital; requiere conciliación manual.'}, status=409)
                    hospital_patient_id = str(row.get('recordId', ''))
                    if not hospital_patient_id:
                        raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
                else:
                    payload = {
                        'firstName': profile.nombre,
                        'lastName': profile.apellido,
                        'document': profile.dni,
                        'birthDate': link.patient.fecha_nacimiento.isoformat() if link.patient.fecha_nacimiento else None,
                        'contact': profile.telefono,
                        'subjectId': patient_subject,
                    }
                    created = _json_request(f'{hospital_url}/api/admin/pacientes', admin_hospital_token,
                                            method='POST', body=payload, timeout=5)
                    hospital_patient_id = str(created.get('recordId', '')) if isinstance(created, dict) else ''
                    if not hospital_patient_id:
                        raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
            except IntegrationError as error:
                return Response({'error': 'No se pudo verificar o provisionar la ficha en el hospital; la solicitud sigue pendiente.',
                                 'errorCode': error.code}, status=503)
            except Exception:
                return Response({'error': 'No se pudo completar la verificación; la solicitud sigue pendiente.'}, status=503)

            link.status = 'VERIFIED'
            link.hospital_patient_id = hospital_patient_id
            link.federated_subject = patient_subject
            link.document_sha256 = hashlib.sha256(profile.dni.strip().casefold().encode()).hexdigest()
            link.verification_reference = f"admin:{request.user.pk}:{serializer.validated_data['verification_reference']}"
            link.verified_at = timezone.now()
            link.revoked_at = None
            link.save(update_fields=('status', 'hospital_patient_id', 'federated_subject', 'document_sha256',
                                     'verification_reference', 'verified_at', 'revoked_at'))

        enqueue(link.hospital, subject=link.federated_subject)
        return Response({'id': link.pk, 'hospital': link.hospital, 'status': link.status,
                         'hospitalPatientId': link.hospital_patient_id,
                         'message': 'Vínculo verificado y ficha hospitalaria disponible.'})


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
