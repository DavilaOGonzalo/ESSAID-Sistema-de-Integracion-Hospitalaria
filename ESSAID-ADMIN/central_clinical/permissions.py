from rest_framework.permissions import BasePermission


class IsTrustedMobileService(BasePermission):
    def has_permission(self, request, view):
        claims = request.auth or {}
        scope = claims.get("scope", "")
        scopes = set(scope.split()) if isinstance(scope, str) else set(claims.get("scp", []))
        required_scope = getattr(view, "required_scope", "fhir:write")
        return bool(
            getattr(request.user, "is_authenticated", False)
            and claims.get("azp", claims.get("client_id"))
            and claims.get("sub")
            and required_scope in scopes
        )


class CanReadCentralClinicalData(BasePermission):
    """Require explicit clinical-read scope or an explicit Django permission."""

    message = "Se requiere autorización clínica explícita para consultar estos datos."

    def has_permission(self, request, view):
        claims = request.auth if isinstance(request.auth, dict) else {}
        scope = claims.get("scope", "")
        scopes = set(scope.split()) if isinstance(scope, str) else set(claims.get("scp", []))
        if "clinical:read" in scopes and claims.get("sub"):
            return True
        user = request.user
        return bool(
            getattr(user, "is_authenticated", False)
            and user.has_perm("central_clinical.view_clinicalresource")
        )


class CanReadAppointmentOperations(BasePermission):
    """A separate operational permission never grants clinical-resource access."""

    message = "Se requiere permiso explícito para consultar operaciones de citas."

    def has_permission(self, request, view):
        claims = request.auth if isinstance(request.auth, dict) else {}
        scope = claims.get("scope", "")
        scopes = set(scope.split()) if isinstance(scope, str) else set(claims.get("scp", []))
        if "booking:operations:read" in scopes and claims.get("sub"):
            return True
        user = request.user
        return bool(
            getattr(user, "is_authenticated", False)
            and user.has_perm("central_clinical.view_appointment_operations")
        )


class CanReadOwnAuditEvents(BasePermission):
    """Allow a narrowly scoped federated identity to read its own audit trail."""

    message = "Se requiere el alcance de lectura de actividad propia."

    def has_permission(self, request, view):
        claims = request.auth if isinstance(request.auth, dict) else {}
        scope = claims.get("scope", "")
        scopes = set(scope.split()) if isinstance(scope, str) else set(claims.get("scp", []))
        return bool(claims.get("sub") and "audit:read:self" in scopes)
