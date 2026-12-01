from django.db import migrations


def populate(apps, schema_editor):
    Resource=apps.get_model('central_clinical','ClinicalResource')
    Head=apps.get_model('central_clinical','ClinicalResourceHead')
    alias=schema_editor.connection.alias
    for record in Resource.objects.using(alias).order_by('received_at','pk').iterator():
        Head.objects.using(alias).update_or_create(source_hospital=record.source_hospital,
            resource_type=record.resource_type,source_record_id=record.source_record_id, defaults={'record_id':record.pk})


class Migration(migrations.Migration):
    dependencies=[('central_clinical','0006_current_fhir_resources')]
    operations=[migrations.RunPython(populate,migrations.RunPython.noop)]
