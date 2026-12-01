from django.contrib import admin
from .models import Hospital


@admin.register(Hospital)
class HospitalAdmin(admin.ModelAdmin):
    list_display = ('nombre', 'direccion', 'contacto')
    search_fields = ('nombre', 'direccion', 'contacto')

    def get_queryset(self, request):
        return super().get_queryset(request).filter(nombre__in=(
            'Hospital Nacional Arzobispo Loayza',
            'Hospital Nacional Cayetano Heredia',
            'Hospital Nacional Dos de Mayo',
        ))
