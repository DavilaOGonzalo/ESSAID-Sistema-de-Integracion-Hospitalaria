from django.db import transaction
from django.contrib.auth import get_user_model, password_validation
from django.core.exceptions import ValidationError as DjangoValidationError
from django.utils import timezone
from rest_framework import serializers
from rest_framework.exceptions import PermissionDenied, NotFound, ValidationError
from rest_framework.response import Response
from rest_framework.views import APIView
from usuarios.models import Medico, Paciente


class PatientAccountUpdate(serializers.Serializer):
    nombre = serializers.CharField(max_length=100, required=False, trim_whitespace=True)
    apellido = serializers.CharField(max_length=100, required=False, trim_whitespace=True)
    email = serializers.EmailField(max_length=150, required=False)
    celular = serializers.RegexField(r'^\+?[0-9 ]{7,20}$', max_length=20, required=False, trim_whitespace=True)
    fecha_nacimiento = serializers.DateField(required=False)
    genero = serializers.ChoiceField(choices=('', 'femenino', 'masculino', 'otro', 'no_especificado'), required=False)
    direccion = serializers.CharField(max_length=1000, required=False, allow_blank=True)
    contacto_emergencia_nombre = serializers.CharField(max_length=120, required=False, allow_blank=True)
    contacto_emergencia_telefono = serializers.RegexField(r'^\+?[0-9 ]{0,20}$', max_length=20, required=False, allow_blank=True)
    password = serializers.CharField(max_length=128, required=False, trim_whitespace=False, write_only=True)

    def validate_celular(self, value):
        return value.replace(' ', '')

    def validate_contacto_emergencia_telefono(self, value):
        return value.replace(' ', '')

    def validate_email(self, value):
        value = value.strip().casefold()
        User = get_user_model()
        if User.objects.filter(email__iexact=value).exclude(pk=self.context['user'].pk).exists():
            raise serializers.ValidationError('El correo ya está registrado.')
        from usuarios.models import Usuario
        if Usuario.objects.filter(correo__iexact=value).exclude(pk=self.context['profile'].pk).exists():
            raise serializers.ValidationError('El correo ya está registrado.')
        return value

    def validate_password(self, value):
        try:
            password_validation.validate_password(value, user=self.context['user'])
        except DjangoValidationError as error:
            raise serializers.ValidationError(list(error.messages)) from error
        return value

    def validate(self, attrs):
        if not attrs:
            raise serializers.ValidationError('Indica al menos un dato para actualizar.')
        if attrs.get('fecha_nacimiento') and attrs['fecha_nacimiento'] > timezone.localdate():
            raise serializers.ValidationError({'fecha_nacimiento': 'La fecha no puede estar en el futuro.'})
        return attrs


class OwnPatientProfile(APIView):
    def patient(self, request):
        patient = Paciente.objects.select_related('usuario').filter(usuario__cuenta=request.user).first()
        if not patient:
            raise NotFound('No existe un perfil de paciente para esta cuenta.')
        if patient.usuario.rol != 'paciente':
            raise PermissionDenied('Se requiere una cuenta paciente.')
        return patient

    def data(self, p):
        u = p.usuario
        account = u.cuenta
        declaration = p.declarations.first()
        declared = None if not declaration else {'provenance': 'PATIENT_SELF_REPORTED', 'verified_by_professional': False,
            'declared_at': declaration.declared_at, 'blood_group': declaration.blood_group or None,
            'allergies': declaration.allergies, 'history': declaration.history, 'conditions': declaration.conditions, 'medications': declaration.medications}
        return {'self_declared': declared, 'personal': {'id': u.pk, 'email': u.correo or (account.email if account else ''), 'nombre': u.nombre, 'apellido': u.apellido,
                'tipo_documento': u.tipo_documento, 'numero_documento': u.dni,
                'celular': u.telefono, 'fecha_nacimiento': p.fecha_nacimiento, 'genero': p.sexo},
                'medical': {'tipo_sangre': p.tipo_sangre or None, 'alergias': p.alergias,
                'condiciones_cronicas': p.condiciones_cronicas, 'medicamentos_actuales': p.medicamentos_actuales,
                'contacto_emergencia_nombre': p.contacto_emergencia, 'contacto_emergencia_telefono': p.telefono_emergencia,
                'observaciones_medicas': p.observaciones_medicas, 'ultima_actualizacion': p.informacion_medica_actualizada}}

    def get(self, request):
        return Response(self.data(self.patient(request)))

    def put(self, request):
        p = self.patient(request)
        if not isinstance(request.data, dict):
            raise ValidationError('Envía un objeto JSON válido.')
        serializer = PatientAccountUpdate(data=request.data, context={'user': request.user, 'profile': p.usuario})
        unknown = set(request.data) - set(serializer.fields)
        if unknown:
            raise PermissionDenied('Solo puedes actualizar datos de tu cuenta y perfil personal; el historial clínico es de solo lectura.')
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        with transaction.atomic():
            profile_fields = []
            for key, field in (('nombre', 'nombre'), ('apellido', 'apellido'), ('email', 'correo'), ('celular', 'telefono')):
                if key in data:
                    setattr(p.usuario, field, data[key])
                    profile_fields.append(field)
            if profile_fields:
                p.usuario.save(update_fields=profile_fields)
            patient_fields = []
            for key, field in (('fecha_nacimiento', 'fecha_nacimiento'), ('genero', 'sexo'), ('direccion', 'direccion'),
                               ('contacto_emergencia_nombre', 'contacto_emergencia'), ('contacto_emergencia_telefono', 'telefono_emergencia')):
                if key in data:
                    setattr(p, field, data[key])
                    patient_fields.append(field)
            if patient_fields:
                p.save(update_fields=patient_fields)
            account_fields = []
            if 'nombre' in data:
                request.user.first_name = data['nombre']
                account_fields.append('first_name')
            if 'apellido' in data:
                request.user.last_name = data['apellido']
                account_fields.append('last_name')
            if 'email' in data:
                request.user.email = data['email']
                request.user.username = data['email']
                account_fields.extend(['email', 'username'])
            if 'password' in data:
                request.user.set_password(data['password'])
                account_fields.append('password')
            if account_fields:
                request.user.save(update_fields=account_fields)
        return Response(self.data(p))


class DoctorAccountUpdate(PatientAccountUpdate):
    direccion = serializers.CharField(max_length=1000, required=False, allow_blank=True)
    especialidad = serializers.CharField(max_length=100, required=False, trim_whitespace=True)
    identificacion_complementaria = serializers.CharField(max_length=100, required=False, allow_blank=True)
    genero = serializers.ChoiceField(choices=('', 'femenino', 'masculino', 'otro', 'no_especificado'), required=False)


class OwnDoctorProfile(APIView):
    def doctor(self, request):
        doctor = Medico.objects.select_related('usuario', 'usuario__cuenta').filter(usuario__cuenta=request.user).first()
        if not doctor or doctor.usuario.rol != 'medico':
            raise NotFound('No existe un perfil médico para esta cuenta.')
        return doctor

    @staticmethod
    def data(d):
        u, account = d.usuario, d.usuario.cuenta
        return {'personal': {'nombre': u.nombre, 'apellido': u.apellido,
                'email': u.correo or (account.email if account else ''), 'celular': u.telefono},
                'professional': {'cmp': d.cmp, 'especialidad': d.especialidad, 'direccion': d.direccion,
                'fecha_nacimiento': d.fecha_nacimiento, 'genero': d.sexo,
                'identificacion_complementaria': d.identificacion_complementaria}}

    def get(self, request):
        return Response(self.data(self.doctor(request)))

    def put(self, request):
        d = self.doctor(request)
        if not isinstance(request.data, dict):
            raise ValidationError('Envía un objeto JSON válido.')
        serializer = DoctorAccountUpdate(data=request.data, context={'user': request.user, 'profile': d.usuario})
        unknown = set(request.data) - set(serializer.fields)
        if unknown:
            raise PermissionDenied('Solo puedes actualizar datos de tu cuenta y perfil profesional.')
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        with transaction.atomic():
            user_fields = []
            for key, field in (('nombre','nombre'),('apellido','apellido'),('email','correo'),('celular','telefono')):
                if key in data:
                    setattr(d.usuario, field, data[key]); user_fields.append(field)
            if user_fields: d.usuario.save(update_fields=user_fields)
            doctor_fields = []
            for key, field in (('direccion','direccion'),('especialidad','especialidad'),
                    ('identificacion_complementaria','identificacion_complementaria'),('fecha_nacimiento','fecha_nacimiento'),('genero','sexo')):
                if key in data:
                    setattr(d, field, data[key]); doctor_fields.append(field)
            if doctor_fields: d.save(update_fields=doctor_fields)
            if 'email' in data and d.usuario.cuenta:
                d.usuario.cuenta.email = data['email']; d.usuario.cuenta.save(update_fields=['email'])
            if 'password' in data and d.usuario.cuenta:
                d.usuario.cuenta.set_password(data['password']); d.usuario.cuenta.save(update_fields=['password'])
        return Response(self.data(d))
