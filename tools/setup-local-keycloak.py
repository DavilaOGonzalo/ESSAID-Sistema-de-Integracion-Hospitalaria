"""Provision only the workspace-owned ESSAID realm. Secrets stay in ignored runtime files."""
import getpass, json, os, sys
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.parse import urlencode, urlsplit
from urllib.error import HTTPError

ROOT=Path(__file__).resolve().parents[1]
RUNTIME=ROOT/'.local-runtime'
BASE=os.environ.get('ESSAID_KEYCLOAK_BASE_URL','http://127.0.0.1:8180').rstrip('/')
REALM='essaid'
LOCAL_HOSTS={'localhost','127.0.0.1','::1'}
IS_LOCAL=urlsplit(BASE).hostname in LOCAL_HOSTS
IDENTITY_API_URL=os.environ.get('ESSAID_IDENTITY_API_URL', 'http://127.0.0.1:8001' if IS_LOCAL else '').rstrip('/')
CENTRAL_API_URL=os.environ.get('ESSAID_CENTRAL_API_URL','http://127.0.0.1:8000' if IS_LOCAL else '').rstrip('/')
HOSPITAL_API_URLS=[os.environ.get(f'HOSPITAL_{i}_API_URL',f'http://127.0.0.1:{8080+i}' if IS_LOCAL else '').rstrip('/') for i in range(1,4)]

def call(path,method='GET',body=None,token=None,form=False):
    headers={'Content-Type':'application/x-www-form-urlencoded' if form else 'application/json'}
    if token:headers['Authorization']='Bearer '+token
    data=(urlencode(body).encode() if form else json.dumps(body).encode()) if body is not None else None
    try:
        with urlopen(Request(BASE+path,data=data,headers=headers,method=method),timeout=20) as r:
            raw=r.read();return json.loads(raw) if raw else None
    except HTTPError as e:
        if e.code==404:return None
        raise RuntimeError(f'Keycloak {method} {path}: HTTP {e.code} '+e.read().decode()[:200]) from e

def main():
    if not urlsplit(BASE).netloc:
        raise RuntimeError('ESSAID_KEYCLOAK_BASE_URL debe ser una URL absoluta válida.')
    if not IS_LOCAL and urlsplit(BASE).scheme != 'https':
        raise RuntimeError('Para aprovisionar Keycloak remoto se requiere una URL HTTPS en ESSAID_KEYCLOAK_BASE_URL.')
    if not IS_LOCAL:
        configured_urls=[('ESSAID_IDENTITY_API_URL',IDENTITY_API_URL),('ESSAID_CENTRAL_API_URL',CENTRAL_API_URL)]+[(f'HOSPITAL_{i}_API_URL',url) for i,url in enumerate(HOSPITAL_API_URLS,1)]
        invalid=[name for name,url in configured_urls if url and (urlsplit(url).scheme!='https' or not urlsplit(url).netloc)]
        if invalid:raise RuntimeError('Las URL remotas deben usar HTTPS: '+', '.join(invalid))
    username=os.environ.get('ESSAID_KEYCLOAK_ADMIN_USERNAME','')
    password=os.environ.get('ESSAID_KEYCLOAK_ADMIN_PASSWORD','')
    if IS_LOCAL and not password:
        password=(RUNTIME/'keycloak/bootstrap-password').read_text()
        username=username or 'essaid-local-admin'
    elif not password and sys.stdin.isatty():
        username=username or input('Usuario administrador de Keycloak: ').strip()
        password=getpass.getpass('Contraseña de Keycloak (no se mostrará): ')
    if not username or not password:
        raise RuntimeError('Faltan credenciales administrativas: establece ESSAID_KEYCLOAK_ADMIN_USERNAME y ESSAID_KEYCLOAK_ADMIN_PASSWORD, o ejecútalo en una consola interactiva para ingresarlas sin mostrarlas.')
    token=call('/realms/master/protocol/openid-connect/token','POST',{'grant_type':'password','client_id':'admin-cli',
        'username':username,'password':password},form=True)['access_token']
    admin='/admin/realms/'+REALM
    realm=call(admin,token=token)
    if realm is None:
        call('/admin/realms','POST',{'realm':REALM,'enabled':True,'sslRequired':'external',
            'registrationAllowed':False,'resetPasswordAllowed':False,'bruteForceProtected':True,
            'attributes':{'essaid.workspace':'INTEGRADOR-H3'},'accessTokenLifespan':120},token)
    elif realm.get('attributes',{}).get('essaid.workspace')!='INTEGRADOR-H3':
        raise RuntimeError('El realm existente no pertenece a este workspace; no se modificó.')
    for role in ['PACIENTE','MEDICO','ADMIN','ADMIN_HOSPITAL']:
        if call(admin+'/roles/'+role,token=token) is None:call(admin+'/roles','POST',{'name':role},token)
    profile=call(admin+'/users/profile',token=token)
    if not any(a['name']=='essaidAccountId' for a in profile['attributes']):
        profile['attributes'].append({'name':'essaidAccountId','displayName':'ESSAID account reference',
            'permissions':{'view':['admin'],'edit':['admin']},'validations':{'pattern':{'pattern':'^[0-9]+$'}}})
        call(admin+'/users/profile','PUT',profile,token)
    if IDENTITY_API_URL:
        provider=call(admin+'/identity-provider/instances/essaid-identity',token=token)
        payload={'alias':'essaid-identity','providerId':'jwt-authorization-grant','enabled':True,
            'trustEmail':False,'storeToken':False,'config':{'issuer':IDENTITY_API_URL+'/identity',
            'useJwksUrl':'true','jwksUrl':IDENTITY_API_URL+'/api/identity/jwks/',
            'jwtAuthorizationGrantEnabled':'true','jwtAuthorizationGrantAssertionReuseAllowed':'false',
            'jwtAuthorizationGrantMaxAllowedAssertionExpiration':'120','jwtAuthorizationGrantAssertionSignatureAlg':'RS256',
            'jwtAuthorizationGrantLimitAccessTokenExp':'true'}}
        if provider is None:
            call(admin+'/identity-provider/instances','POST',payload,token)
        else:
            call(admin+'/identity-provider/instances/essaid-identity','PUT',payload,token)
    def client(client_id,options):
        existing=call(admin+'/clients?clientId='+client_id,token=token)
        if not existing:
            call(admin+'/clients','POST',{'clientId':client_id,'enabled':True,'protocol':'openid-connect',**options},token)
            existing=call(admin+'/clients?clientId='+client_id,token=token)
        return existing[0]['id']
    targets=['hospital-1-api','hospital-2-api','hospital-3-api','essaid-central-api']
    for target in targets:client(target,{'bearerOnly':True})
    client('essaid-mobile-api',{'bearerOnly':True})
    def audience_mapper(aud):
        return {'name':'aud-'+aud,'protocol':'openid-connect','protocolMapper':'oidc-audience-mapper',
            'config':{'included.client.audience':aud,'access.token.claim':'true','id.token.claim':'false'}}
    scopes={s['name']:s['id'] for s in call(admin+'/client-scopes',token=token)}
    definitions={'essaid-mobile-audience':['essaid-mobile-api','essaid-mobile-backend']}
    for scope in ['patient:read','clinical:write','booking:reserve','booking:confirm']:
        definitions[scope]=targets[:3]
    for scope in ['fhir:write','clinical:read','audit:read:self']:
        definitions[scope]=['essaid-central-api']
    for scope,audiences in definitions.items():
        if scope not in scopes:
            call(admin+'/client-scopes','POST',{'name':scope,'protocol':'openid-connect',
                'attributes':{'include.in.token.scope':'true'},'protocolMappers':[audience_mapper(a) for a in audiences]},token)
    scopes={s['name']:s['id'] for s in call(admin+'/client-scopes',token=token)}
    backend=client('essaid-mobile-backend',{'publicClient':False,'serviceAccountsEnabled':False,
        'standardFlowEnabled':False,'directAccessGrantsEnabled':False,
        'attributes':{'standard.token.exchange.enabled':'true','oauth2.jwt.authorization.grant.enabled':'true',
                      'oauth2.jwt.authorization.grant.idp':'essaid-identity'}})
    for scope in ['roles','profile','essaid-mobile-audience']:
        call(admin+'/clients/'+backend+'/default-client-scopes/'+scopes[scope],'PUT',token=token)
    for scope in definitions:
        if scope!='essaid-mobile-audience':call(admin+'/clients/'+backend+'/optional-client-scopes/'+scopes[scope],'PUT',token=token)
    provisioner=client('essaid-identity-provisioner',{'publicClient':False,'serviceAccountsEnabled':True,
        'standardFlowEnabled':False,'directAccessGrantsEnabled':False})
    principal=call(admin+'/clients/'+provisioner+'/service-account-user',token=token)['id']
    # Keycloak 26.8 requires this exact audience scope for Admin REST. It grants no roles.
    call(admin+'/clients/'+provisioner+'/optional-client-scopes/'+scopes['kc-admin-api'],'PUT',token=token)
    management=call(admin+'/clients?clientId=realm-management',token=token)[0]['id']
    roles=[call(admin+'/clients/'+management+'/roles/'+r,token=token) for r in ['manage-users','view-users','query-users','view-realm']]
    call(admin+'/users/'+principal+'/role-mappings/clients/'+management,'POST',roles,token)
    mobile_api=IDENTITY_API_URL
    env={'KEYCLOAK_ISSUER_URI':BASE+'/realms/'+REALM,'KEYCLOAK_JWK_SET_URI':BASE+'/realms/'+REALM+'/protocol/openid-connect/certs',
        'ESSAID_MOBILE_AUDIENCE':'essaid-mobile-api','ESSAID_ANDROID_CLIENT_ID':'essaid-android',
        'ESSAID_MOBILE_CLIENT_ID':'essaid-mobile-backend','ESSAID_MOBILE_CLIENT_SECRET':call(admin+'/clients/'+backend+'/client-secret',token=token)['value'],
        'ESSAID_PROVISIONER_CLIENT_ID':'essaid-identity-provisioner','ESSAID_PROVISIONER_CLIENT_SECRET':call(admin+'/clients/'+provisioner+'/client-secret',token=token)['value'],
        'ESSAID_ASSERTION_KEY_PATH':str(RUNTIME/'identity-assertion.pem'),'ESSAID_ASSERTION_ISSUER':mobile_api+'/identity',
        'ESSAID_IDENTITY_API_URL':mobile_api,
        'ESSAID_CENTRAL_AUDIENCE':'essaid-central-api','ESSAID_CENTRAL_API_URL':CENTRAL_API_URL,
        'HOSPITAL_1_API_URL':HOSPITAL_API_URLS[0],'HOSPITAL_2_API_URL':HOSPITAL_API_URLS[1],'HOSPITAL_3_API_URL':HOSPITAL_API_URLS[2]}
    (RUNTIME/'federation-env.json').write_text(json.dumps(env,indent=2),encoding='utf-8')
    print(f"Realm {REALM} configurado en {BASE}; secretos guardados solo en .local-runtime/federation-env.json.")
    if not IDENTITY_API_URL:
        print('Identity Provider se dejó pendiente: despliega el backend móvil y vuelve a ejecutar con ESSAID_IDENTITY_API_URL HTTPS.')
    if not all([CENTRAL_API_URL,*HOSPITAL_API_URLS]):
        print('Las URLs de la API central y los hospitales siguen pendientes; define ESSAID_CENTRAL_API_URL y HOSPITAL_1_API_URL, HOSPITAL_2_API_URL, HOSPITAL_3_API_URL al desplegarlos.')

if __name__=='__main__':main()
