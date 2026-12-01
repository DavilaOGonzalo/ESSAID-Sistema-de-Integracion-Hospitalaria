from django.contrib import admin
from django.http import HttpResponse
from django.urls import include, path


def health_check(_request):
    return HttpResponse("ok", content_type="text/plain")

urlpatterns = [
    path("health/", health_check, name="health-check"),
    path("admin/", admin.site.urls),
    path("api/", include("api.urls")),
]
