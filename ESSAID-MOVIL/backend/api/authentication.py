from rest_framework import serializers
from rest_framework.exceptions import AuthenticationFailed, PermissionDenied
from rest_framework.exceptions import APIException
from django.db import connection
from rest_framework_simplejwt.serializers import TokenObtainPairSerializer
from rest_framework_simplejwt.tokens import RefreshToken

from usuarios.models import Usuario


class PasswordChangeRequired(APIException):
    status_code = 409
    default_detail = {'errorCode': 'PASSWORD_CHANGE_REQUIRED', 'detail': 'Cambia la contraseña temporal antes de iniciar sesión.'}


class EmailTokenObtainPairSerializer(TokenObtainPairSerializer):
    username_field = "email"
    email = serializers.EmailField()
    password = serializers.CharField(write_only=True, trim_whitespace=False)

    def validate(self, attrs):
        requested_email = attrs["email"].casefold()
        try:
            profile = Usuario.objects.select_related("cuenta").get(
                correo__iexact=requested_email,
            )
        except Usuario.DoesNotExist:
            raise AuthenticationFailed("Credenciales inválidas.")
        except Usuario.MultipleObjectsReturned as error:
            raise AuthenticationFailed("Credenciales inválidas.") from error

        user = profile.cuenta
        if user is None or not user.check_password(attrs["password"]):
            raise AuthenticationFailed("Credenciales inválidas.")
        if not user.is_active:
            raise PermissionDenied("La cuenta está inactiva.")
        if profile.rol == 'medico':
            credential_table = 'central_clinical_doctorcredentialstate'
            if credential_table in connection.introspection.table_names():
                with connection.cursor() as cursor:
                    cursor.execute(
                        'SELECT requires_change FROM central_clinical_doctorcredentialstate WHERE account_id = %s',
                        [user.pk],
                    )
                    row = cursor.fetchone()
            else:
                row = None
            if row and row[0]:
                raise PasswordChangeRequired()

        refresh = RefreshToken.for_user(user)
        return {
            "refresh": str(refresh),
            "access": str(refresh.access_token),
            "user": {
                "id": profile.pk,
                "nombre": profile.nombre,
                "apellido": profile.apellido,
                "rol": profile.rol,
            },
        }
