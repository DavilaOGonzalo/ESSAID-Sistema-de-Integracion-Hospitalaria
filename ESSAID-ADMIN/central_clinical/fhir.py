FHIR_VERSION = "4.3.0"
RESOURCE_TYPES = (
    "Patient", "Condition", "Observation", "Encounter", "MedicationRequest",
    "AllergyIntolerance", "DocumentReference", "Appointment", "Consent",
    'Practitioner', 'PractitionerRole', 'Organization', 'Location', 'HealthcareService',
    'Immunization', 'Medication', 'Procedure', 'DiagnosticReport', 'ServiceRequest', 'Schedule', 'Slot',
)


class InvalidFHIRResource(ValueError):
    pass


def validate_fhir_resource(resource):
    if not isinstance(resource, dict):
        raise InvalidFHIRResource("resource debe ser un objeto FHIR JSON.")
    resource_type = resource.get("resourceType")
    if resource_type not in RESOURCE_TYPES:
        raise InvalidFHIRResource("resourceType no está habilitado para esta API.")
    try:
        from fhir.resources.R4B.allergyintolerance import AllergyIntolerance
        from fhir.resources.R4B.appointment import Appointment
        from fhir.resources.R4B.condition import Condition
        from fhir.resources.R4B.consent import Consent
        from fhir.resources.R4B.documentreference import DocumentReference
        from fhir.resources.R4B.encounter import Encounter
        from fhir.resources.R4B.medicationrequest import MedicationRequest
        from fhir.resources.R4B.observation import Observation
        from fhir.resources.R4B.patient import Patient
        from pydantic import ValidationError

        from importlib import import_module
        model = getattr(import_module('fhir.resources.R4B.' + resource_type.lower()), resource_type)
        validated = model.model_validate(resource)
    except ImportError as error:
        raise RuntimeError("Instale las dependencias fhir.resources y pydantic para validar FHIR.") from error
    except ValidationError as error:
        raise InvalidFHIRResource("El recurso no cumple el modelo FHIR R4B.") from error
    if not validated.id:
        raise InvalidFHIRResource("El recurso FHIR requiere id.")
    return resource_type, validated.model_dump(mode="json", exclude_none=True)
