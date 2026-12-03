from rest_framework.exceptions import ValidationError
from rest_framework.response import Response
from django.conf import settings
from django.contrib.auth import get_user_model
from usuarios.models import Medico,Usuario
from .admin_identity import AdminIdentityMe
from .federation_bridge import federated_token,ensure_binding
from .hospital_integration import HOSPITALS,KeycloakTokenBroker,_json_request,IntegrationError


class AdminHospitalCatalog(AdminIdentityMe):
    resources={'servicios':('/api/servicios','/api/admin/servicios'),
        'sedes':('/api/sedes','/api/admin/catalogo/sedes'),
        'medicos':('/api/admin/catalogo/medicos','/api/admin/catalogo/medicos'),
        'consultorios':('/api/sedes','/api/admin/catalogo/consultorios'),
        'asignaciones':('/api/medicos','/api/admin/catalogo/asignaciones'),
        'horarios':('/api/admin/horarios','/api/admin/horarios'),
        'horarios-generar':('/api/admin/horarios/generar-30-dias','/api/admin/horarios/generar-30-dias')}

    def forward(self,request,hospital,resource,record_id=None):
        config=next((x for x in HOSPITALS if x[0]==hospital),None)
        if not config or resource not in self.resources:raise ValidationError('Hospital o catálogo desconocido.')
        body=dict(request.data) if request.method!='GET' else None
        if body is not None and resource=='medicos':
            account_id=body.pop('accountId',None)
            if set(body) - {'active'}:
                raise ValidationError('Solo se permite indicar accountId y active; la identidad y credenciales se toman del perfil ESSAID.')
            if 'active' in body and not isinstance(body['active'], bool):
                raise ValidationError('El estado active debe ser verdadero o falso.')
            profile=Usuario.objects.select_related('cuenta').filter(cuenta_id=account_id,rol='medico',cuenta__is_active=True).first()
            if not profile:raise ValidationError('Selecciona una cuenta médica activa de ESSAID.')
            try:
                medical_profile=profile.medico
            except Medico.DoesNotExist:
                raise ValidationError('La cuenta no tiene un perfil médico completo en ESSAID.')
            if not medical_profile.cmp or not medical_profile.cmp.strip() or not medical_profile.especialidad or not medical_profile.especialidad.strip():
                raise ValidationError('Completa el CMP y la especialidad en el perfil del médico antes de habilitarlo.')
            binding,_=ensure_binding(profile.cuenta)
            body.update(subject=binding.subject,name=str(profile),license=medical_profile.cmp.strip(),
                        specialty=medical_profile.especialidad.strip(),active=body.get('active',True))
        token,claims=federated_token(request.user)
        delegated=KeycloakTokenBroker().exchange(token,claims['sub'],config[2],['patient:read'])
        read_path,write_path=self.resources[resource]
        path=read_path if request.method=='GET' else write_path
        if record_id is not None:
            if resource not in ('servicios','horarios','medicos'):raise ValidationError('Esta operación no admite modificar el original.')
            path+='/'+str(record_id)
        try:
            result=_json_request(getattr(settings,config[1]).rstrip('/')+path,delegated,method=request.method,body=body,timeout=5)
        except IntegrationError as e:
            message=e.detail or ('El hospital rechazó los datos enviados.' if e.http_status==400 else 'El hospital rechazó la operación o no está disponible.')
            return Response({'error':message,'errorCode':e.code},status=e.http_status if e.http_status in (400,401,403,404,409) else 503)
        if request.method=='GET' and resource=='medicos':
            from usuarios.models import FederatedIdentityBinding
            bindings={x.subject:x.account_id for x in FederatedIdentityBinding.objects.filter(issuer=settings.KEYCLOAK_ISSUER_URI)}
            result=[{**row,'accountId':bindings.get(row['subject'])} for row in result]
        return Response({'sourceHospital':hospital,'resource':resource,'data':result},status=201 if request.method=='POST' else 200)

    def get(self,request,hospital,resource):return self.forward(request,hospital,resource)
    def post(self,request,hospital,resource):return self.forward(request,hospital,resource)
    def put(self,request,hospital,resource,record_id):return self.forward(request,hospital,resource,record_id)
