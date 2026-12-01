from django.contrib import admin
from .models import HospitalServicio, Servicio


@admin.register(Servicio)
class ServicioAdmin(admin.ModelAdmin):
    list_display = ('numero', 'nombre')
    list_filter = ('relaciones_hospitales__hospital',)
    search_fields = ('nombre', 'descripcion')

    def get_queryset(self, request):
        return super().get_queryset(request).filter(relaciones_hospitales__hospital__nombre__in=(
            'Hospital Nacional Arzobispo Loayza',
            'Hospital Nacional Cayetano Heredia',
            'Hospital Nacional Dos de Mayo',
        )).distinct()


@admin.register(HospitalServicio)
class HospitalServicioAdmin(admin.ModelAdmin):
    list_display = ('servicio', 'hospital')
    list_filter = ('hospital',)
    search_fields = ('servicio__nombre', 'hospital__nombre')

    def get_queryset(self, request):
        return super().get_queryset(request).filter(hospital__nombre__in=(
            'Hospital Nacional Arzobispo Loayza',
            'Hospital Nacional Cayetano Heredia',
            'Hospital Nacional Dos de Mayo',
        ))
