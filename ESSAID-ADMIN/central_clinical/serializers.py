from rest_framework import serializers

from .models import ClinicalAuditEvent, ClinicalResource


class ClinicalResourceSerializer(serializers.ModelSerializer):
    class Meta:
        model = ClinicalResource
        fields = (
            "id", "source_hospital", "source_user_subject", "source_patient_id", "source_record_id", "resource_type",
            "resource_id", "source_version_id", "source_recorded_at", "normalized_resource",
            "original_source_data", "received_at",
        )
        read_only_fields = fields


class ClinicalAuditSerializer(serializers.ModelSerializer):
    class Meta:
        model = ClinicalAuditEvent
        fields = ("id", "actor_subject", "actor_client_id", "operation", "source_hospital", "source_patient_id", "resource_type", "resource_id", "result", "occurred_at")
        read_only_fields = fields
