from rest_framework.permissions import BasePermission

from usuarios.models import Usuario, MedicalAccessGrant
from django.utils import timezone


class IsActiveMedicalUserWithPermission(BasePermission):
    message = "Se requiere una cuenta médica activa con el permiso solicitado."

    def has_permission(self, request, view):
        user = request.user
        if not user or not user.is_authenticated or not user.is_active:
            return False
        try:
            profile = Usuario.objects.select_related("cuenta").get(cuenta_id=user.pk)
        except Usuario.DoesNotExist:
            return False
        if profile.rol != "medico" or not hasattr(profile, "medico"):
            return False

        required = getattr(view, "permission_by_method", {}).get(
            request.method,
            getattr(view, "required_medical_permission", "paciente.leer"),
        )
        if not (isinstance(profile.permisos, list) and required in profile.permisos):
            return False
        patient_id = view.kwargs.get('paciente_id') or view.kwargs.get('pk')
        if patient_id:
            scopes = ['write'] if request.method not in ('GET', 'HEAD', 'OPTIONS') else ['read','write']
            return MedicalAccessGrant.objects.filter(doctor=profile.medico, patient_id=patient_id,
                scope__in=scopes, revoked_at__isnull=True, valid_until__gt=timezone.now()).exists()
        return True
