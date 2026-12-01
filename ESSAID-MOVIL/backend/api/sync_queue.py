from datetime import timedelta
from django.db import transaction
from django.db.models import F,Q
from django.utils import timezone
from usuarios.models import PatientHospitalLink
from .models import HospitalSyncTask


def enqueue(hospital,subject=None,patient_id=None):
    links=PatientHospitalLink.objects.filter(hospital=hospital,status='VERIFIED',revoked_at__isnull=True,consent_at__isnull=False)
    if subject is not None:links=links.filter(federated_subject=subject)
    if patient_id is not None:links=links.filter(hospital_patient_id=str(patient_id))
    count=0
    for link in links:
        with transaction.atomic():
            task,created=HospitalSyncTask.objects.get_or_create(link=link)
            if not created:HospitalSyncTask.objects.filter(pk=task.pk).update(status='PENDING',generation=F('generation')+1,
                requested_at=timezone.now(),next_attempt_at=timezone.now(),last_error='')
        count+=1
    return count


def process_one():
    from .federation_bridge import federated_token
    from .hospital_integration import HOSPITALS,KeycloakTokenBroker,_hospital_worker
    from django.conf import settings
    now=timezone.now()
    with transaction.atomic():
        task=HospitalSyncTask.objects.select_for_update(skip_locked=True).filter(
            Q(status='PENDING',next_attempt_at__lte=now)|Q(status='RUNNING',lease_until__lt=now)).order_by('next_attempt_at').first()
        if not task:return False
        generation=task.generation
        task.status='RUNNING';task.lease_until=now+timedelta(minutes=3);task.attempts+=1
        task.save(update_fields=['status','lease_until','attempts'])
    link=PatientHospitalLink.objects.select_related('patient__usuario__cuenta').get(pk=task.link_id)
    if link.status!='VERIFIED' or link.revoked_at or not link.consent_at or not link.patient.usuario.cuenta or not link.patient.usuario.cuenta.is_active:
        HospitalSyncTask.objects.filter(pk=task.pk,generation=generation).update(status='REVOKED',lease_until=None)
        return True
    try:
        token,claims=federated_token(link.patient.usuario.cuenta)
        broker=KeycloakTokenBroker()
        central=broker.exchange(token,claims['sub'],settings.ESSAID_CENTRAL_AUDIENCE,['fhir:write','clinical:read'])
        config=next(x for x in HOSPITALS if x[0]==link.hospital)
        result=_hospital_worker(*config,token,claims['sub'],broker,central)
        success=result.get('status')=='AVAILABLE'
        error='' if success else result.get('errorCode') or result.get('status') or 'SYNC_UNAVAILABLE'
    except Exception as e:
        success=False;error=type(e).__name__[:100]
    retry_at=timezone.now()+timedelta(seconds=min(300,10*2**min(task.attempts,5)))
    waiting=False
    if success:
        from django.utils.dateparse import parse_datetime
        for record in result.get('records',[]):
            source=record.get('original_source_data',{})
            if source.get('status')=='RESERVADA_TEMPORALMENTE' and source.get('holdExpiresAt'):
                expires=parse_datetime(source['holdExpiresAt'])
                if expires:
                    retry_at=max(timezone.now()+timedelta(seconds=70),expires+timedelta(seconds=70));waiting=True
    HospitalSyncTask.objects.filter(pk=task.pk,generation=generation,status='RUNNING').update(
        status='DONE' if success and not waiting else 'PENDING',lease_until=None,last_error=error,next_attempt_at=retry_at)
    return True
