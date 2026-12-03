import json,hashlib
from django.http import JsonResponse
from django.views.decorators.http import require_http_methods
from central_clinical.models import HospitalCatalogSnapshot
from .identity_gateway import identity_call

@require_http_methods(['GET', 'POST', 'PUT'])
def catalog(request,hospital,resource,record_id=None):
    if not request.user.is_authenticated:return JsonResponse({'error':'Inicia sesión.'},status=401)
    if not request.user.is_superuser:return JsonResponse({'error':'Permiso administrativo requerido.'},status=403)
    if hospital not in ('HOSPITAL-1','HOSPITAL-2','HOSPITAL-3') or resource not in ('servicios','sedes','medicos','consultorios','asignaciones','horarios','horarios-generar'):
        return JsonResponse({'error':'Catálogo inexistente.'},status=404)
    allowed = request.method == 'GET' or (resource == 'medicos' and request.method in ('POST', 'PUT')) or (resource in ('asignaciones','horarios-generar') and request.method == 'POST')
    if not allowed or (request.method == 'PUT' and (resource != 'medicos' or record_id is None)) or (request.method == 'POST' and record_id is not None):
        return JsonResponse({'error':'Operación no permitida para este catálogo.'},status=405)
    payload=None
    if request.method!='GET':
        try:
            payload=json.loads(request.body)
            if not isinstance(payload,dict):raise ValueError()
        except (ValueError,UnicodeError):return JsonResponse({'error':'JSON inválido.'},status=400)
    path=f'hospital-catalog/{hospital}/{resource}/'+(str(record_id)+'/' if record_id is not None else '')
    code,data=identity_call(path,request.method,payload,request.session['identity_admin_token'])
    if request.method=='GET':
        if code==200:
            value=data['data'];digest=hashlib.sha256(json.dumps(value,sort_keys=True).encode()).hexdigest()
            snapshot,_=HospitalCatalogSnapshot.objects.update_or_create(source_hospital=hospital,catalog=resource,
                defaults={'source_data':value,'payload_sha256':digest})
            data.update(stale=False,syncedAt=snapshot.synced_at.isoformat())
        elif code>=500:
            snapshot=HospitalCatalogSnapshot.objects.filter(source_hospital=hospital,catalog=resource).first()
            if snapshot:return JsonResponse({'sourceHospital':hospital,'resource':resource,'data':snapshot.source_data,'stale':True,'syncedAt':snapshot.synced_at.isoformat()})
    return JsonResponse(data,status=code)


class HospitalOwnershipMiddleware:
    """Preserve legacy tables for reading; operational mutations must reach their hospital owner."""
    def __init__(self,get_response):self.get_response=get_response
    def __call__(self,request):
        path=request.path
        catalog_write = path.startswith('/api/admin/hospital-catalog/') and (
            (request.method == 'POST' and path.endswith(('/medicos/', '/asignaciones/'))) or
            (request.method == 'POST' and path.endswith('/horarios-generar/')) or
            (request.method == 'PUT' and '/medicos/' in path)
        )
        if request.method not in ('GET','HEAD','OPTIONS') and not catalog_write and path.startswith(('/api/admin/hospitales/','/api/admin/hospital-catalog/','/api/admin/catalogos-sincronizados/','/api/admin/servicios/','/api/admin/horarios/','/api/admin/citas/')):
            response=JsonResponse({'error':'Los datos hospitalarios solo se modifican en la API del hospital de origen.'},status=405)
            response['Allow']='GET, HEAD, OPTIONS'
            return response
        return self.get_response(request)
