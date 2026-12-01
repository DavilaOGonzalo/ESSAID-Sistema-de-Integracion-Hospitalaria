"""One-time rotation of a doctor credential issued by ESSAID Admin."""
from django.contrib.auth.password_validation import validate_password
from django.contrib.auth import get_user_model
from django.core.exceptions import ValidationError as DjangoValidationError
from django.db import connection, transaction
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.throttling import AnonRateThrottle
from rest_framework.views import APIView
from usuarios.models import Usuario


class DoctorPasswordChangeThrottle(AnonRateThrottle):
    rate = '5/min'


class ChangeTemporaryDoctorPassword(APIView):
    authentication_classes = ()
    permission_classes = (AllowAny,)
    throttle_classes = (DoctorPasswordChangeThrottle,)

    def post(self, request):
        if not isinstance(request.data, dict) or set(request.data) != {'email', 'temporaryPassword', 'newPassword'}:
            return Response({'error': 'Indica correo, contraseña temporal y nueva contraseña.'}, status=400)
        email, temporary, new_password = (request.data[key] for key in ('email', 'temporaryPassword', 'newPassword'))
        if not all(isinstance(value, str) for value in (email, temporary, new_password)):
            return Response({'error': 'Datos inválidos.'}, status=400)
        with transaction.atomic():
            profile = Usuario.objects.select_related('cuenta').filter(correo__iexact=email.strip(), rol='medico').first()
            account = get_user_model().objects.select_for_update().filter(pk=profile.cuenta_id, is_active=True).first() if profile else None
            if not account or not account.check_password(temporary):
                return Response({'error': 'Credenciales inválidas.'}, status=401)
            # Match authentication.py: environments without the admin credential table (for
            # example SQLite/development) must answer 409 instead of crashing with a 500.
            if 'central_clinical_doctorcredentialstate' not in connection.introspection.table_names():
                return Response({'error': 'No hay una contraseña temporal pendiente.'}, status=409)
            # SQLite (local development and test runs) does not implement SELECT ... FOR UPDATE.
            lock_clause = '' if connection.vendor == 'sqlite' else ' FOR UPDATE'
            with connection.cursor() as cursor:
                cursor.execute(
                    'SELECT requires_change FROM central_clinical_doctorcredentialstate '
                    f'WHERE account_id = %s{lock_clause}',
                    [account.pk],
                )
                row = cursor.fetchone()
                if not row or not row[0]:
                    return Response({'error': 'No hay una contraseña temporal pendiente.'}, status=409)
            try:
                validate_password(new_password, user=account)
            except DjangoValidationError as error:
                return Response({'error': ' '.join(error.messages)}, status=400)
            if account.check_password(new_password):
                return Response({'error': 'Elige una contraseña diferente a la temporal.'}, status=400)
            account.set_password(new_password)
            account.save(update_fields=['password'])
            with connection.cursor() as cursor:
                cursor.execute('UPDATE central_clinical_doctorcredentialstate SET requires_change = 0 WHERE account_id = %s', [account.pk])
        return Response({'detail': 'Contraseña actualizada. Inicia sesión con la nueva contraseña.'})
