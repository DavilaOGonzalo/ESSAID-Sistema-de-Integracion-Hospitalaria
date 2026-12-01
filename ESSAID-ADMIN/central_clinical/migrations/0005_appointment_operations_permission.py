from django.db import migrations


class Migration(migrations.Migration):
    dependencies = [("central_clinical", "0004_appointment_consent_fhir_types")]
    operations = [migrations.AlterModelOptions(
        name="clinicalresource",
        options={
            "ordering": ("-received_at", "-pk"),
            "permissions": [("view_appointment_operations", "Can view non-clinical appointment operations")],
        },
    )]
