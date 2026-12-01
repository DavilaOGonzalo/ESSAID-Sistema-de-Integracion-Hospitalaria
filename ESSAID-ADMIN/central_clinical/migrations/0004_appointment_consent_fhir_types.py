from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [("central_clinical", "0003_clinicalresource_source_user_subject_and_more")]
    operations = [migrations.AlterField(
        model_name="clinicalresource",
        name="resource_type",
        field=models.CharField(choices=[("Patient", "Patient"), ("Condition", "Condition"), ("Observation", "Observation"), ("Encounter", "Encounter"), ("MedicationRequest", "MedicationRequest"), ("AllergyIntolerance", "AllergyIntolerance"), ("DocumentReference", "DocumentReference"), ("Appointment", "Appointment"), ("Consent", "Consent")], max_length=40),
    )]
