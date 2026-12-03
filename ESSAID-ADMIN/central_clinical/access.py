import json
from urllib.request import Request,urlopen
from urllib.error import URLError,HTTPError
from urllib.parse import urlsplit
from django.conf import settings
from django.db.models import Q
from rest_framework.exceptions import PermissionDenied,APIException


class AccessProviderUnavailable(APIException):
    status_code=503
    default_detail='No se pudo verificar el consentimiento actual; no se devolvió información clínica.'


def authorized_links(request):
    base=settings.ESSAID_IDENTITY_API_URL.rstrip('/')
    parsed=urlsplit(base)
    local_http = parsed.scheme == 'http' and parsed.hostname in ('127.0.0.1', 'localhost')
    docker_http = parsed.scheme == 'http' and parsed.hostname == 'mobile' and parsed.port == 8001
    if parsed.scheme != 'https' and not (local_http or docker_http):
        raise AccessProviderUnavailable()
    headers = {'Authorization': request.headers.get('Authorization', ''), 'Accept': 'application/json'}
    if docker_http:
        # The call uses the private Docker network, while the identity service
        # only accepts HTTPS at its public reverse proxy.
        headers['X-Forwarded-Proto'] = 'https'
    req=Request(base+'/api/identity/clinical-access/',headers=headers)
    try:
        with urlopen(req,timeout=5) as response:result=json.load(response)
    except HTTPError as e:
        if e.code in (401,403):raise PermissionDenied('No existe una autorización clínica vigente.') from e
        raise AccessProviderUnavailable() from e
    except (URLError,TimeoutError,ValueError) as e:raise AccessProviderUnavailable() from e
    if result.get('subject')!=request.auth.get('sub') or not isinstance(result.get('links'),list):raise AccessProviderUnavailable()
    trusted=result.get('trustedSubjects',[request.auth['sub']])
    if not isinstance(trusted,list) or any(not isinstance(item,str) or not item for item in trusted):
        raise AccessProviderUnavailable()
    request.essaid_trusted_subjects=set(trusted)|{request.auth['sub']}
    return result['links']


def filter_authorized(records,request,links=None):
    if not isinstance(request.auth,dict) or not request.auth.get('sub'):return records
    allowed=Q(pk__in=[])
    for link in links if links is not None else authorized_links(request):
        allowed|=Q(source_hospital=link['hospital'],source_patient_id=link['patientId'])
    return records.filter(allowed)
