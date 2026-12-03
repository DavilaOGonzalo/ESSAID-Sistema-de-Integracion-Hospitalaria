"""
URL configuration for mihostipal project.

The `urlpatterns` list routes URLs to views. For more information please see:
    https://docs.djangoproject.com/en/6.1/topics/http/urls/
Examples:
Function views
    1. Add an import:  from my_app import views
    2. Add a URL to urlpatterns:  path('', views.home, name='home')
Class-based views
    1. Add an import:  from other_app.views import Home
    2. Add a URL to urlpatterns:  path('', Home.as_view(), name='home')
Including another URLconf
    1. Import the include() function: from django.urls import include, path
    2. Add a URL to urlpatterns:  path('blog/', include('blog.urls'))
"""
from django.contrib import admin
from django.urls import include, path
from usuarios import views
from usuarios import identity_gateway
from usuarios.hospital_catalog import catalog
from central_clinical.catalog_views import synchronized_catalog
from servicios.views import consultar_disponibilidad

urlpatterns = [
    path('api/admin/catalogos-sincronizados/<str:hospital>/<str:kind>/', synchronized_catalog),
    path('api/admin/hospital-catalog/<str:hospital>/<str:resource>/', catalog),
    path('api/admin/hospital-catalog/<str:hospital>/<str:resource>/<int:record_id>/', catalog),
    path('admin/', admin.site.urls),
    path('api/auth/csrf/', views.obtener_csrf, name='api-csrf'),
    path('api/auth/login/', identity_gateway.login, name='api-admin-login'),
    path('api/auth/me/', identity_gateway.me, name='api-admin-session'),
    path('api/auth/logout/', identity_gateway.logout, name='api-admin-logout'),
    path('api/admin/cuentas/', identity_gateway.accounts, name='api-admin-cuentas'),
    path('api/admin/cuentas/<int:cuenta_id>/', identity_gateway.accounts, name='api-admin-cuenta'),
    path('api/admin/cuentas/<int:cuenta_id>/credencial-medica/', identity_gateway.medical_credential),
    path('api/admin/vinculos-pacientes/', identity_gateway.patient_hospital_links, name='api-admin-patient-links'),
    path('api/admin/vinculos-pacientes/<int:link_id>/aprobar/', identity_gateway.patient_hospital_links, name='api-admin-patient-link-approve'),
    # El router gestiona la barra inicial de sus rutas de lista y detalle.
    path('api/admin/hospitales/', include('hospitales.urls')),
    path('api/admin/servicios/', include('servicios.urls')),
    path('api/admin/citas/', include('citas.urls')),
    path('api/admin/horarios/', include('horarios.urls')),
    path('api/horarios-disponibles/', include('horarios.public_urls')),
    path('api/disponibilidad/', consultar_disponibilidad, name='api-disponibilidad'),
    path('api/central/', include('central_clinical.urls')),
]
