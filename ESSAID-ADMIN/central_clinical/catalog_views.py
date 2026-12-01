from django.http import JsonResponse
from django.views.decorators.http import require_GET
from .models import HospitalCatalogRecord


@require_GET
def synchronized_catalog(request, hospital, kind):
    if not request.user.is_authenticated:
        return JsonResponse({'error': 'Inicia sesión.'}, status=401)
    if not request.user.is_superuser:
        return JsonResponse({'error': 'Permiso administrativo requerido.'}, status=403)
    if hospital not in ('HOSPITAL-1', 'HOSPITAL-2', 'HOSPITAL-3') or kind not in (
        'specialty', 'site', 'service', 'doctor', 'assignment', 'schedule'):
        return JsonResponse({'error': 'Catálogo inexistente.'}, status=404)
    rows = HospitalCatalogRecord.objects.filter(source_hospital=hospital, kind=kind).order_by('source_id')
    return JsonResponse({'sourceHospital':hospital,'kind':kind,'count':rows.count(),
        'data':[{'sourceId':r.source_id,'name':r.name,'specialtyId':r.specialty_id,
                 'doctorId':r.doctor_id,'serviceId':r.service_id,'siteId':r.site_id,
                 'accountLinked':r.account_id is not None,'source':r.source_data,
                 'synchronizedAt':r.synchronized_at.isoformat()} for r in rows]})
