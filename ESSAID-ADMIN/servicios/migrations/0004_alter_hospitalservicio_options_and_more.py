from django.db import migrations


class Migration(migrations.Migration):
    dependencies = [
        ('servicios', '0003_servicio_activo'),
    ]

    operations = [
        migrations.AlterModelOptions(
            name='hospitalservicio',
            options={'ordering': ['hospital__nombre', 'servicio__numero'], 'verbose_name': 'especialidad por hospital', 'verbose_name_plural': 'especialidades por hospital'},
        ),
        migrations.AlterModelOptions(
            name='servicio',
            options={'ordering': ['numero'], 'verbose_name': 'Especialidad', 'verbose_name_plural': 'Especialidades'},
        ),
    ]
