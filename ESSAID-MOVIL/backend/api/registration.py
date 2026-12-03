from django.contrib.auth import get_user_model, password_validation
from django.core.exceptions import ValidationError as DjangoValidationError
from django.db import IntegrityError, transaction
from django.utils import timezone
from rest_framework import serializers, status
from rest_framework.exceptions import APIException
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView
from rest_framework.throttling import AnonRateThrottle

from usuarios.models import Paciente, Usuario, PatientDeclaration, PatientHospitalLink
from .hospital_integration import HOSPITALS


class DuplicateRegistration(APIException):
    status_code = status.HTTP_409_CONFLICT
    default_detail = {"detail": "El correo o documento ya está registrado."}
    default_code = "duplicate_registration"


class RegistrationThrottle(AnonRateThrottle):
    rate = '10/hour'


class PatientRegistrationSerializer(serializers.Serializer):
    hospital = serializers.ChoiceField(choices=tuple((code, code) for code, *_ in HOSPITALS))
    hospital_consent = serializers.BooleanField()
    nombre = serializers.CharField(max_length=100, trim_whitespace=True)
    apellido = serializers.CharField(max_length=100, trim_whitespace=True)
    email = serializers.EmailField(max_length=150)
    password1 = serializers.CharField(write_only=True, trim_whitespace=False)
    password2 = serializers.CharField(write_only=True, trim_whitespace=False)
    tipo_documento = serializers.ChoiceField(choices=("DNI", "CE"))
    numero_documento = serializers.CharField(max_length=20, trim_whitespace=True)
    caracter_verificador = serializers.CharField(max_length=2, required=False, allow_blank=True)
    fecha_nacimiento = serializers.DateField()
    celular = serializers.RegexField(r'^\+?[0-9 ]{7,20}$',max_length=20,trim_whitespace=True)
    terminos_aceptados = serializers.BooleanField()
    tratamiento_datos_autorizado = serializers.BooleanField()
    sexo = serializers.ChoiceField(choices=('', 'femenino', 'masculino', 'otro', 'no_especificado'), required=False, default='')
    direccion = serializers.CharField(max_length=1000, allow_blank=True, required=False, default='')
    grupo_sanguineo = serializers.ChoiceField(choices=('', 'A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-'), required=False, default='')
    alergias_declaradas = serializers.ListField(child=serializers.CharField(max_length=500), max_length=50, required=False, default=list)
    antecedentes_declarados = serializers.ListField(child=serializers.CharField(max_length=1000), max_length=50, required=False, default=list)
    enfermedades_declaradas = serializers.ListField(child=serializers.CharField(max_length=500), max_length=50, required=False, default=list)
    medicamentos_declarados = serializers.ListField(child=serializers.CharField(max_length=500), max_length=50, required=False, default=list)
    contacto_emergencia = serializers.CharField(max_length=120, allow_blank=True, required=False, default='')
    telefono_emergencia = serializers.CharField(max_length=20, allow_blank=True, required=False, default='')

    def validate_email(self, value):
        value = value.strip().casefold()
        domain = value.rsplit("@", 1)[-1]
        if domain not in {"gmail.com", "tecsup.edu.pe"}:
            raise serializers.ValidationError("Usa una dirección @gmail.com o @tecsup.edu.pe.")
        User = get_user_model()
        if User.objects.filter(email__iexact=value).exists() or Usuario.objects.filter(correo__iexact=value).exists():
            raise DuplicateRegistration({"email": ["Ya existe una cuenta con ese correo."]})
        return value

    def validate_numero_documento(self, value):
        value = value.strip()
        if not value:
            raise serializers.ValidationError("El documento ya está registrado o no es válido.")
        if Usuario.objects.filter(dni__iexact=value).exists():
            raise DuplicateRegistration({"numero_documento": ["Ya existe un paciente con ese documento."]})
        return value

    def validate(self, attrs):
        forbidden = set(self.initial_data) - set(self.fields)
        if forbidden:
            raise serializers.ValidationError('Se enviaron campos no permitidos; el rol es asignado por el servidor.')
        if attrs['tipo_documento'] == 'DNI' and (len(attrs['numero_documento']) != 8 or not attrs['numero_documento'].isascii() or not attrs['numero_documento'].isdigit()):
            raise serializers.ValidationError({'numero_documento': 'El DNI debe contener ocho dígitos.'})
        if attrs["password1"] != attrs["password2"]:
            raise serializers.ValidationError({"password2": "Las contraseñas no coinciden."})
        if attrs["fecha_nacimiento"] > timezone.localdate():
            raise serializers.ValidationError({"fecha_nacimiento": "La fecha de nacimiento no es válida."})
        if not attrs["terminos_aceptados"] or not attrs["tratamiento_datos_autorizado"]:
            raise serializers.ValidationError("Debes aceptar los términos y autorizar el tratamiento de datos.")
        if not attrs["hospital_consent"]:
            raise serializers.ValidationError({"hospital_consent": "Debes autorizar la solicitud de vínculo con el hospital elegido."})
        if attrs["tipo_documento"] == "DNI":
            verifier = attrs.get("caracter_verificador", "").strip()
            if not verifier or len(verifier) > 1:
                raise serializers.ValidationError({"caracter_verificador": "Ingresa el carácter verificador del DNI."})
            attrs["caracter_verificador"] = verifier.upper()
        elif attrs.get("caracter_verificador", "").strip():
            raise serializers.ValidationError({"caracter_verificador": "El CE no lleva carácter verificador."})

        User = get_user_model()
        candidate = User(username=attrs["email"], email=attrs["email"], first_name=attrs["nombre"], last_name=attrs["apellido"])
        try:
            password_validation.validate_password(attrs["password1"], user=candidate)
        except DjangoValidationError as error:
            raise serializers.ValidationError({"password1": list(error.messages)}) from error
        return attrs


class PatientRegistrationView(APIView):
    authentication_classes = ()
    permission_classes = (AllowAny,)
    throttle_classes = (RegistrationThrottle,)

    def post(self, request):
        serializer = PatientRegistrationSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        User = get_user_model()
        now = timezone.now()

        try:
            with transaction.atomic():
                account = User.objects.create_user(
                    username=data["email"],
                    email=data["email"],
                    password=data["password1"],
                    first_name=data["nombre"],
                    last_name=data["apellido"],
                    is_active=True,
                )
                profile = Usuario.objects.create(
                    nombre=data["nombre"],
                    apellido=data["apellido"],
                    correo=data["email"],
                    telefono=data["celular"],
                    cuenta=account,
                    dni=data["numero_documento"],
                    tipo_documento=data["tipo_documento"],
                    caracter_verificador=data.get("caracter_verificador", ""),
                    rol="paciente",
                    permisos=[],
                    terminos_aceptados_en=now,
                    datos_personales_autorizados_en=now,
                )
                patient = Paciente.objects.create(
                    usuario=profile,
                    fecha_nacimiento=data["fecha_nacimiento"],
                    informacion_contacto=data["celular"],
                    sexo=data['sexo'], direccion=data['direccion'],
                    contacto_emergencia=data['contacto_emergencia'], telefono_emergencia=data['telefono_emergencia'],
                )
                PatientDeclaration.objects.create(patient=patient, blood_group=data['grupo_sanguineo'],
                    allergies=data['alergias_declaradas'], history=data['antecedentes_declarados'],
                    conditions=data['enfermedades_declaradas'], medications=data['medicamentos_declarados'])
                PatientHospitalLink.objects.create(
                    patient=patient,
                    hospital=data["hospital"],
                    status="REQUESTED",
                    consent_at=now,
                )
        except IntegrityError:
            return Response(
                {"email": ["El correo o documento ya está registrado."]},
                status=status.HTTP_409_CONFLICT,
            )

        return Response(
            {
                "message": "La cuenta se creó. La vinculación con el hospital elegido quedó pendiente de verificación de identidad.",
                "hospitalLink": {"hospital": data["hospital"], "status": "REQUESTED"},
                "user": {
                    "id": profile.pk,
                    "email": profile.correo,
                    "nombre": profile.nombre,
                    "apellido": profile.apellido,
                    "role": profile.rol,
                    "patient_id": patient.pk,
                },
            },
            status=status.HTTP_201_CREATED,
        )
