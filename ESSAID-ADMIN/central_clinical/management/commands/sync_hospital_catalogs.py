"""Materialize hospital catalogs and disabled doctor account shells; no clinical records or bookings are created."""
import json
import hashlib
import time
import uuid
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import Request, urlopen

import jwt
from django.core.management.base import BaseCommand, CommandError
from django.db import transaction
from django.db.models.deletion import ProtectedError
from django.contrib.auth import get_user_model

from central_clinical.models import HospitalCatalogRecord, HospitalCatalogSnapshot
from usuarios.models import Medico, Usuario


def request_json(url, token=None, fields=None):
    headers = {'Accept': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if fields is not None:
        headers['Content-Type'] = 'application/x-www-form-urlencoded'
    with urlopen(Request(url, data=urlencode(fields).encode() if fields is not None else None,
                         headers=headers), timeout=12) as response:
        return json.load(response)


class Command(BaseCommand):
    help = 'Synchronize hospital catalogs through authenticated REST APIs.'

    def handle(self, *args, **options):
        root = Path(__file__).resolve().parents[4]
        cfg = json.loads((root / '.local-runtime' / 'federation-env.json').read_text(encoding='utf-8-sig'))
        issuer = cfg['KEYCLOAK_ISSUER_URI'].rstrip('/')
        token_url = issuer + '/protocol/openid-connect/token'
        try:
            provisioner = request_json(token_url, fields={'grant_type':'client_credentials',
                'client_id':cfg['ESSAID_PROVISIONER_CLIENT_ID'], 'client_secret':cfg['ESSAID_PROVISIONER_CLIENT_SECRET'],
                'scope':'kc-admin-api'})['access_token']
            admin_url = issuer.split('/realms/')[0] + '/admin/realms/' + issuer.rsplit('/',1)[1]
            users = request_json(admin_url + '/users?max=100', token=provisioner)
            account_id = None
            for user in users:
                attrs = user.get('attributes', {})
                if user.get('enabled') and attrs.get('essaidAccountId'):
                    roles = request_json(admin_url + '/users/' + user['id'] + '/role-mappings/realm', token=provisioner)
                    if any(role['name'] == 'ADMIN_HOSPITAL' for role in roles):
                        account_id = attrs['essaidAccountId'][0]
                        break
            if account_id is None:
                raise CommandError('No existe un administrador hospitalario federado.')
            now = int(time.time())
            assertion = jwt.encode({'iss':cfg['ESSAID_ASSERTION_ISSUER'],'sub':account_id,'aud':issuer,
                'iat':now,'nbf':now,'exp':now+120,'jti':str(uuid.uuid4())},
                Path(cfg['ESSAID_ASSERTION_KEY_PATH']).read_bytes(),algorithm='RS256',headers={'kid':'essaid-assertion-v1'})
            source = request_json(token_url,fields={'client_id':cfg['ESSAID_MOBILE_CLIENT_ID'],
                'client_secret':cfg['ESSAID_MOBILE_CLIENT_SECRET'],
                'grant_type':'urn:ietf:params:oauth:grant-type:jwt-bearer','assertion':assertion,
                'scope':'openid profile roles'})['access_token']
            for number in (1,2,3):
                delegated = request_json(token_url,fields={'grant_type':'urn:ietf:params:oauth:grant-type:token-exchange',
                    'subject_token_type':'urn:ietf:params:oauth:token-type:access_token','subject_token':source,
                    'requested_token_type':'urn:ietf:params:oauth:token-type:access_token',
                    'audience':f'hospital-{number}-api','scope':'patient:read',
                    'client_id':cfg['ESSAID_MOBILE_CLIENT_ID'],'client_secret':cfg['ESSAID_MOBILE_CLIENT_SECRET']})['access_token']
                base = cfg[f'HOSPITAL_{number}_API_URL'].rstrip('/')
                datasets = {kind:request_json(base+path,delegated) for kind,path in (
                    ('services','/api/servicios'),('doctors','/api/medicos'),
                    ('sites','/api/sedes'),('schedules','/api/admin/horarios'))}
                hospital = f'HOSPITAL-{number}'
                self.synchronize(hospital,datasets)
                self.stdout.write(f'{hospital}: ' + ', '.join(f'{k}={len(v)}' for k,v in datasets.items()))
        except (OSError, ValueError, KeyError, jwt.PyJWTError) as error:
            raise CommandError(f'Sincronizacion interrumpida: {error}') from error

    @staticmethod
    @transaction.atomic
    def synchronize(hospital, data):
        seen = {kind: set() for kind in ('specialty', 'site', 'service', 'doctor', 'assignment', 'schedule')}
        def upsert(kind, source_id, name, payload, **links):
            seen[kind].add(str(source_id))
            record, _ = HospitalCatalogRecord.objects.update_or_create(
                source_hospital=hospital,kind=kind,source_id=str(source_id),
                defaults={'name':str(name or '')[:160],'source_data':payload,**links})
            return record
        specialties = {}
        for service in data['services']:
            name = service.get('specialty')
            if name:
                specialties[name] = upsert('specialty',name,name,{'name':name})
        sites = {}
        for site in data['sites']:
            sites[site['name']] = upsert('site',site['id'],site['name'],site)
        sole_site = next(iter(sites.values())) if len(sites) == 1 else None
        services = {}
        for service in data['services']:
            services[service['code']] = upsert('service',service['code'],service['name'],service,
                specialty=specialties.get(service.get('specialty')),
                site=sites.get(service.get('site')) or sole_site)
        doctors = {}
        for doctor in data['doctors']:
            subject = doctor['subject']
            if subject not in doctors:
                previous = HospitalCatalogRecord.objects.filter(source_hospital=hospital,kind='doctor',source_id=subject).first()
                account = previous.account if previous else None
                if account is None and not any(marker in ' '.join(str(doctor.get(key, '')) for key in ('name', 'license', 'subject')).casefold()
                                               for marker in ('ficticio', 'demo', 'ejemplo')):
                    # A hospital identity is scoped to its source; matching names or
                    # licence numbers across hospitals never merges accounts.
                    username = 'hospital-doctor-' + hashlib.sha256(f'{hospital}:{subject}'.encode()).hexdigest()[:24]
                    account = get_user_model().objects.filter(username=username).first()
                    if account is not None and not Usuario.objects.filter(cuenta=account, rol='medico').exists():
                        raise CommandError('Conflicto de identidad médica en el catálogo central.')
                    if account is None:
                        parts = doctor['name'].strip().split()
                        middle = 2 if len(parts) >= 4 else 1
                        first, last = ' '.join(parts[:middle]), ' '.join(parts[middle:])
                        account = get_user_model()(username=username, first_name=first[:150], last_name=last[:150],
                                                   is_active=False)
                        account.set_unusable_password()
                        account.save()
                        profile = Usuario.objects.create(cuenta=account, nombre=first[:100], apellido=last[:100],
                                                         rol='medico', permisos=[])
                        licence = str(doctor.get('license') or '').strip()[:20]
                        Medico.objects.create(usuario=profile, direccion='',
                                              especialidad=str(doctor.get('specialty') or '')[:100],
                                              identificacion_complementaria='', sexo='',
                                              cmp=licence if licence and not Medico.objects.filter(cmp=licence).exists() else None)
                doctors[subject] = upsert('doctor',subject,doctor['name'],doctor,
                    specialty=specialties.get(doctor.get('specialty')),
                    account=account)
                if account is not None:
                    linked_profile = Usuario.objects.filter(cuenta=account, rol='medico').first()
                    linked_medico = Medico.objects.filter(usuario=linked_profile).first() if linked_profile else None
                    if linked_medico:
                        specialty_name = str(doctor.get('specialty') or '').strip()[:100]
                        if specialty_name and linked_medico.especialidad != specialty_name:
                            linked_medico.especialidad = specialty_name
                            linked_medico.save(update_fields=['especialidad'])
            upsert('assignment',doctor['assignmentId'],doctor['name'],doctor,
                doctor=doctors[subject],service=services[doctor['serviceCode']],site=sites.get(doctor.get('site')) or sole_site)
        for slot in data['schedules']:
            upsert('schedule',slot['id'],slot.get('doctorSubject'),slot,
                doctor=doctors.get(slot.get('doctorSubject')),service=services.get(slot.get('serviceCode')),
                site=sole_site)
        for kind, value in data.items():
            encoded=json.dumps(value,sort_keys=True,ensure_ascii=False,default=str)
            HospitalCatalogSnapshot.objects.update_or_create(source_hospital=hospital,catalog=kind,
                defaults={'source_data':value,'payload_sha256':hashlib.sha256(encoded.encode()).hexdigest()})
        # Retire only old sample rows that the hospital no longer publishes. Keep
        # source records with linked accounts or protected references intact.
        for kind in ('schedule', 'assignment', 'doctor', 'service'):
            stale = HospitalCatalogRecord.objects.filter(source_hospital=hospital, kind=kind).exclude(source_id__in=seen[kind])
            for record in stale:
                payload = record.source_data if isinstance(record.source_data, dict) else {}
                marker = ' '.join(str(value) for value in (
                    record.name, record.source_id, payload.get('license', ''),
                    payload.get('serviceCode', ''), payload.get('code', ''),
                )).lower()
                if record.account_id or not any(word in marker for word in ('ficticio', 'demo-', 'ejemplo')):
                    continue
                try:
                    record.delete()
                except ProtectedError:
                    pass
