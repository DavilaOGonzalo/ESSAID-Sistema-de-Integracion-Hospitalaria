from rest_framework import serializers

from .models import Hospital


class HospitalSerializer(serializers.ModelSerializer):
    sourceHospital = serializers.SerializerMethodField()
    databaseName = serializers.SerializerMethodField()

    def get_sourceHospital(self, obj):
        names = {'hospital nacional arzobispo loayza':'HOSPITAL-1',
                 'hospital nacional cayetano heredia':'HOSPITAL-2',
                 'hospital nacional dos de mayo':'HOSPITAL-3'}
        return names.get(obj.nombre.strip().casefold())

    def get_databaseName(self, obj):
        code = self.get_sourceHospital(obj)
        return {
            'HOSPITAL-1': 'hospital_nacional_arzobispo_loayza',
            'HOSPITAL-2': 'hospital_nacional_cayetano_heredia',
            'HOSPITAL-3': 'hospital_nacional_dos_de_mayo',
        }.get(code)

    class Meta:
        model = Hospital
        fields = ('id', 'nombre', 'direccion', 'contacto', 'activo', 'sourceHospital', 'databaseName')
        read_only_fields = ('id',)

    def validate_nombre(self, value):
        nombre = value.strip()
        hospitales = Hospital.objects.filter(nombre__iexact=nombre)
        if self.instance:
            hospitales = hospitales.exclude(pk=self.instance.pk)
        if hospitales.exists():
            raise serializers.ValidationError('Ya existe un hospital con ese nombre.')
        return nombre

    def validate_direccion(self, value):
        if not value.strip():
            raise serializers.ValidationError('Completa el nombre, la direccion y el contacto.')
        return value.strip()

    def validate_contacto(self, value):
        if not value.strip():
            raise serializers.ValidationError('Completa el nombre, la direccion y el contacto.')
        return value.strip()


class HospitalEstadoSerializer(serializers.ModelSerializer):
    class Meta:
        model = Hospital
        fields = ('activo',)
