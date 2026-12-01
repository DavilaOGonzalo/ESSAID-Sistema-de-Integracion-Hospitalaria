"""Mappings from source clinical facts; absent clinical details remain absent."""
from importlib import import_module
from .hospital_integration import _fhir_model, _safe_resource_id

def normalize_clinical_entry(hospital, patient_fhir_id, dto):
    category=dto['category']
    types={'DIAGNOSIS':'Condition','DISEASE':'Condition','ALLERGY':'AllergyIntolerance',
        'IMMUNIZATION':'Immunization','MEDICATION':'Medication','PRESCRIPTION':'MedicationRequest',
        'SURGERY':'Procedure','PROCEDURE':'Procedure','LAB_RESULT':'DiagnosticReport','OBSERVATION':'Observation'}
    kind=types[category]
    concept={'text':dto['text']}
    if dto.get('code') and dto.get('codeSystem'):
        concept['coding']=[{'system':dto['codeSystem'],'code':dto['code']}]
    patient={'reference':'Patient/'+patient_fhir_id}
    data={'resourceType':kind,'id':_safe_resource_id(hospital.lower()+'-fact',dto['recordId']),
        'meta':{'source':hospital},'identifier':[{'system':'urn:essaid:'+hospital.lower()+':clinical-entry','value':str(dto['recordId'])}]}
    date=dto['occurredAt']
    invalid=dto.get('status')=='ENTERED_IN_ERROR'
    if kind=='Condition':
        data.update(subject=patient,code=concept,recordedDate=dto['recordedAt'])
        if invalid:data['verificationStatus']={'coding':[{'system':'http://terminology.hl7.org/CodeSystem/condition-ver-status','code':'entered-in-error'}]}
    elif kind=='AllergyIntolerance':
        data.update(patient=patient,code=concept,recordedDate=dto['recordedAt'])
        if invalid:data['verificationStatus']={'coding':[{'system':'http://terminology.hl7.org/CodeSystem/allergyintolerance-verification','code':'entered-in-error'}]}
    elif kind=='Medication':
        data.update(code=concept)
        if invalid:data['status']='entered-in-error'
    elif kind=='MedicationRequest':
        data.update(subject=patient,medicationCodeableConcept=concept,status='entered-in-error' if invalid else 'unknown',intent='order',authoredOn=date)
    elif kind=='Immunization':
        data.update(patient=patient,vaccineCode=concept,status='entered-in-error' if invalid else 'completed',occurrenceDateTime=date)
    elif kind=='Procedure':
        data.update(subject=patient,code=concept,status='entered-in-error' if invalid else 'completed',performedDateTime=date)
    elif kind=='DiagnosticReport':
        data.update(subject=patient,code=concept,status='entered-in-error' if invalid else 'final',effectiveDateTime=date)
        if dto.get('value'):data['conclusion']=dto['value']
    elif kind=='Observation':
        data.update(subject=patient,code=concept,status='entered-in-error' if invalid else 'final',effectiveDateTime=date)
        if dto.get('value'):data['valueString']=dto['value']
        if dto.get('unit'):data['note']=[{'text':'Unidad original: '+dto['unit']}]
    if dto.get('doctorSubject'):
        data['extension']=[{'url':'urn:essaid:source-professional-subject','valueString':dto['doctorSubject']}]
    if dto.get('correctsId'):
        data.setdefault('extension',[]).append({'url':'urn:essaid:corrects-source-entry','valueString':str(dto['correctsId'])})
    if dto.get('value') and kind not in ('DiagnosticReport','Observation'):
        data.setdefault('extension',[]).append({'url':'urn:essaid:source-clinical-detail','valueString':dto['value']})
    return _fhir_model(getattr(import_module('fhir.resources.R4B.'+kind.lower()),kind),data)
