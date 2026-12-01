from django.db import migrations, models
import django.db.models.deletion


class Migration(migrations.Migration):
    dependencies = [('central_clinical', '0009_hospitalcatalogrecord'), ('auth', '0012_alter_user_first_name_max_length')]

    operations = [
        migrations.CreateModel(
            name='DoctorCredentialState',
            fields=[
                ('id', models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name='ID')),
                ('requires_change', models.BooleanField(default=True)),
                ('issued_at', models.DateTimeField(auto_now=True)),
                ('account', models.OneToOneField(on_delete=django.db.models.deletion.PROTECT, related_name='doctor_credential_state', to='auth.user')),
            ],
        ),
    ]
