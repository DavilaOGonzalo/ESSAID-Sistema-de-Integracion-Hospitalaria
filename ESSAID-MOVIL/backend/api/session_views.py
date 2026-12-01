from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView
from rest_framework.exceptions import ValidationError
from rest_framework_simplejwt.tokens import RefreshToken
from rest_framework_simplejwt.exceptions import TokenError


class LogoutView(APIView):
    authentication_classes=()
    permission_classes=(AllowAny,)

    def post(self, request):
        token=request.data.get('refresh')
        if not isinstance(token,str) or not token:
            raise ValidationError({'refresh':'Se requiere el refresh token de la sesión.'})
        try:
            RefreshToken(token).blacklist()
        except TokenError:
            return Response({'detail':'Sesión vencida o cerrada.'},status=200)
        return Response({'detail':'Sesión cerrada.'})
