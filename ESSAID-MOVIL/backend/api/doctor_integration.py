from rest_framework.views import APIView
from rest_framework.response import Response
from rest_framework.exceptions import PermissionDenied, NotFound, ValidationError
from django.conf import settings
from .federation_bridge import IntegratedUserAuthentication
from .hospital_integration import HOSPITALS,KeycloakTokenBroker,_json_request,IntegrationError,_roles


class HospitalDoctorProxy(APIView):
    authentication_classes=(IntegratedUserAuthentication,)

    def forward(self,request,hospital,resource,record_id=None):
        if 'MEDICO' not in _roles(request.auth):raise PermissionDenied('Se requiere una identidad médica.')
        config=next((x for x in HOSPITALS if x[0]==hospital),None)
        if not config:raise NotFound('Hospital inexistente.')
        reads={'pacientes':'/api/medico/pacientes','agenda':'/api/medico/agenda'}
        if record_id is not None:
            reads.update(antecedentes=f'/api/pacientes/{record_id}/antecedentes',expediente=f'/api/pacientes/{record_id}/registros-clinicos')
        writes={'atenciones':'/api/atenciones','antecedentes':'/api/antecedentes','registros-clinicos':'/api/registros-clinicos','autorizaciones':'/api/autorizaciones'}
        if request.method=='GET':path=reads.get(resource)
        elif record_id is not None and resource=='revocar-autorizacion':path=f'/api/autorizaciones/{record_id}/revocar'
        elif record_id is not None and resource=='estado-cita':path=f'/api/medico/citas/{record_id}/estado'
        else:path=writes.get(resource)
        if not path:raise NotFound('Operación no disponible.')
        if request.method=='POST' and not isinstance(request.data,dict):raise ValidationError('Se requiere JSON.')
        try:
            token=KeycloakTokenBroker().exchange(request.headers['Authorization'][7:],request.auth['sub'],config[2],
                ['patient:read'] if request.method=='GET' else ['patient:read','clinical:write'])
            result=_json_request(getattr(settings,config[1]).rstrip('/')+path,token,method=request.method,
                body=request.data if request.method=='POST' else None,timeout=settings.HOSPITAL_READ_TIMEOUT)
        except IntegrationError as e:
            return Response({'error':'La API del hospital rechazó la operación o no está disponible.','errorCode':e.code},
                status=e.http_status if e.http_status in (400,401,403,404,409) else 503)
        pending=None
        if request.method=='POST':
            from .sync_queue import enqueue
            patient_id=result.get('patientRecordId') if isinstance(result,dict) else None
            patient_id=patient_id or request.data.get('patientId')
            if patient_id is not None:pending=enqueue(hospital,patient_id=patient_id)
        return Response({'sourceHospital':hospital,'data':result,'centralSync':'PENDING' if pending else 'NOT_LINKED' if request.method=='POST' else None},status=201 if resource in writes and request.method=='POST' else 200)

    def get(self,request,hospital,resource,record_id=None):return self.forward(request,hospital,resource,record_id)
    def post(self,request,hospital,resource,record_id=None):return self.forward(request,hospital,resource,record_id)
