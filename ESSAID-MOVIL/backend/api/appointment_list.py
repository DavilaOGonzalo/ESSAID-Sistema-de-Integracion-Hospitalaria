"""Read operational appointments from their hospital owners, independently of clinical FHIR consent."""
from django.conf import settings
from rest_framework.views import APIView
from rest_framework.response import Response
from rest_framework.exceptions import PermissionDenied
from .federation_bridge import IntegratedUserAuthentication
from .hospital_integration import HOSPITALS,HOSPITAL_NAMES,KeycloakTokenBroker,_json_request,IntegrationError,_roles

class OwnHospitalAppointments(APIView):
    authentication_classes=(IntegratedUserAuthentication,)

    def get(self,request):
        if 'PACIENTE' not in _roles(request.auth):
            raise PermissionDenied('Se requiere una cuenta paciente.')
        raw=request.headers['Authorization'][7:].strip()
        subject=str(request.auth['sub'])
        hospitals=[]
        for code,url_setting,audience in HOSPITALS:
            try:
                token=KeycloakTokenBroker().exchange(raw,subject,audience,['patient:read'])
                appointments=_json_request(getattr(settings,url_setting).rstrip('/')+'/api/pacientes/me/citas',token,timeout=5)
                if not isinstance(appointments,list) or any(not isinstance(a,dict) or a.get('sourceHospital')!=code or not a.get('id') for a in appointments):
                    raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
                # The hospital owns the display names. Never expose opaque Keycloak
                # subjects or internal service codes as if they were human labels.
                try:
                    base=getattr(settings,url_setting).rstrip('/')
                    services=_json_request(base+'/api/servicios',token,timeout=5)
                    doctors=_json_request(base+'/api/medicos',token,timeout=5)
                    if not isinstance(services,list) or not isinstance(doctors,list):
                        raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
                    service_names={str(x.get('code')):x.get('name') for x in services if isinstance(x,dict) and x.get('code') and x.get('name')}
                    doctor_names={str(x.get('subject')):x.get('name') for x in doctors if isinstance(x,dict) and x.get('subject') and x.get('name') and x.get('sourceHospital')==code}
                except IntegrationError:
                    service_names,doctor_names={},{}
                for appointment in appointments:
                    appointment['hospitalName']=HOSPITAL_NAMES[code]
                    appointment['serviceName']=service_names.get(str(appointment.get('serviceCode')),'Servicio médico')
                    appointment['doctorName']=doctor_names.get(str(appointment.get('doctorSubject')),'Profesional de salud')
                    # Do not send federation identifiers to the patient UI.
                    appointment.pop('doctorSubject',None)
                hospitals.append({'sourceHospital':code,'status':'AVAILABLE','appointments':appointments})
            except IntegrationError as error:
                hospitals.append({'sourceHospital':code,'status':'UNAVAILABLE','errorCode':error.code,'appointments':[]})
        available=sum(h['status']=='AVAILABLE' for h in hospitals)
        return Response({'status':'AVAILABLE' if available==3 else 'PARTIAL' if available else 'UNAVAILABLE','hospitals':hospitals},status=200 if available else 503)
