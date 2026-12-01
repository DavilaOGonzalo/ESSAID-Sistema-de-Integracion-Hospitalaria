from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [("usuarios", "0002_paciente_alergias_paciente_condiciones_cronicas_and_more")]

    operations = [
        migrations.AddField(
            model_name="usuario",
            name="tipo_documento",
            field=models.CharField(blank=True, default="", max_length=3),
        ),
        migrations.AddField(
            model_name="usuario",
            name="caracter_verificador",
            field=models.CharField(blank=True, default="", max_length=2),
        ),
        migrations.AddField(
            model_name="usuario",
            name="terminos_aceptados_en",
            field=models.DateTimeField(blank=True, null=True),
        ),
        migrations.AddField(
            model_name="usuario",
            name="datos_personales_autorizados_en",
            field=models.DateTimeField(blank=True, null=True),
        ),
    ]
