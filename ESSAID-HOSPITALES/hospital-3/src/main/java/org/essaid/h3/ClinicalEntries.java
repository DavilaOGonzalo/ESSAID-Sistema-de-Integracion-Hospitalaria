package org.essaid.h3;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Source clinical entries are immutable; corrections link back to their predecessor. */
@Entity @Table(name="clinical_facts", uniqueConstraints=@UniqueConstraint(columnNames="operation_ref"))
class ClinicalEntry {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="fact_id") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="person_ref") Patient patient;
 @Column(name="author_subject",nullable=false,length=120) String doctor;
 @Column(name="fact_type",nullable=false,length=32) String category;
 @Column(name="description_text",nullable=false,length=2000) String text;
 @Column(name="clinical_code",length=80) String code;
 @Column(name="code_system_uri",length=300) String codeSystem;
 @Column(name="effective_date",nullable=false) LocalDate occurredAt;
 @Column(name="result_value",length=1000) String value;
 @Column(name="result_unit",length=80) String unit;
 @Column(name="fact_status",nullable=false,length=32) String status;
 @ManyToOne @JoinColumn(name="corrected_fact_id") ClinicalEntry previous;
 @Column(name="operation_ref",nullable=false,length=100) String operationRef;
 @Column(name="recorded_at",nullable=false) Instant recordedAt;
 protected ClinicalEntry() {}
}

interface ClinicalEntryRepository extends JpaRepository<ClinicalEntry,Long> {
 List<ClinicalEntry> findByPatient_IdOrderByRecordedAtDesc(Long patient);
 Optional<ClinicalEntry> findByOperationRef(String reference);
}

record ClinicalEntryRequest(@NotNull @Positive Long patientId,
 @NotBlank @Pattern(regexp="DIAGNOSIS|DISEASE|ALLERGY|IMMUNIZATION|MEDICATION|PRESCRIPTION|SURGERY|PROCEDURE|LAB_RESULT|OBSERVATION") String category,
 @NotBlank @Size(max=2000) String text, @Size(max=80) String code, @Size(max=300) String codeSystem,
 @NotNull @PastOrPresent LocalDate occurredAt, @Size(max=1000) String value, @Size(max=80) String unit,
 @Pattern(regexp="FINAL|ENTERED_IN_ERROR") String status, Long correctsId,
 @NotBlank @Pattern(regexp="[A-Za-z0-9._:-]{8,100}") String operationRef) {}

@RestController @RequestMapping("/api")
class ClinicalEntryController {
 private final ClinicalEntryRepository entries;
 private final HospitalService hospital;
 private final AuditWriter audit;
 ClinicalEntryController(ClinicalEntryRepository entries, HospitalService hospital, AuditWriter audit) {this.entries=entries;this.hospital=hospital;this.audit=audit;}
 private Map<String,Object> dto(ClinicalEntry e) {
  Map<String,Object> d=new LinkedHashMap<>();d.put("sourceHospital","HOSPITAL-3");d.put("recordId",e.id);d.put("patientRecordId",e.patient.getId());
  d.put("doctorSubject",e.doctor);d.put("category",e.category);d.put("text",e.text);d.put("occurredAt",e.occurredAt);d.put("recordedAt",e.recordedAt);
  d.put("status",e.status);d.put("operationRef",e.operationRef);
  if(e.code!=null)d.put("code",e.code);if(e.codeSystem!=null)d.put("codeSystem",e.codeSystem);if(e.value!=null)d.put("value",e.value);if(e.unit!=null)d.put("unit",e.unit);
  if(e.previous!=null)d.put("correctsId",e.previous.id);return d;
 }
 @GetMapping("/pacientes/{patientId}/registros-clinicos") @Transactional(readOnly=true)
 List<Map<String,Object>> list(@PathVariable Long patientId,Authentication actor) {
  hospital.findAccessible(patientId,actor);
  return entries.findByPatient_IdOrderByRecordedAtDesc(patientId).stream().map(this::dto).toList();
 }
 @PostMapping("/registros-clinicos") @Transactional
 ResponseEntity<?> create(@Valid @RequestBody ClinicalEntryRequest r,Authentication actor) {
  hospital.requireDoctorGrant(r.patientId(),actor);
  String subject=((JwtAuthenticationToken)actor).getToken().getSubject();
  ClinicalEntry duplicate=entries.findByOperationRef(r.operationRef()).orElse(null);
  if(duplicate!=null){
   if(!duplicate.doctor.equals(subject)||!duplicate.patient.getId().equals(r.patientId())||!duplicate.category.equals(r.category())||!duplicate.text.equals(r.text())||!Objects.equals(duplicate.code,r.code())||!Objects.equals(duplicate.codeSystem,r.codeSystem())||!duplicate.occurredAt.equals(r.occurredAt())||!Objects.equals(duplicate.value,r.value())||!Objects.equals(duplicate.unit,r.unit())||!duplicate.status.equals(r.status()==null?"FINAL":r.status())||!Objects.equals(duplicate.previous==null?null:duplicate.previous.id,r.correctsId()))throw new ResponseStatusException(HttpStatus.CONFLICT,"La referencia ya corresponde a otra operación");
   return ResponseEntity.ok(dto(duplicate));
  }
  ClinicalEntry previous=null;
  if(r.correctsId()!=null){
   previous=entries.findById(r.correctsId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Registro anterior inexistente"));
   if(!previous.patient.getId().equals(r.patientId())||!previous.doctor.equals(subject)||!previous.category.equals(r.category()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Solo el emisor puede corregir su registro para el mismo paciente y categoría");
  }
  if("ENTERED_IN_ERROR".equals(r.status())&&previous==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La invalidación requiere un registro anterior");
  ClinicalEntry e=new ClinicalEntry();e.patient=hospital.findAccessible(r.patientId(),actor);e.doctor=subject;e.category=r.category();e.text=r.text();e.code=r.code();e.codeSystem=r.codeSystem();e.occurredAt=r.occurredAt();e.value=r.value();e.unit=r.unit();e.status=r.status()==null?"FINAL":r.status();e.previous=previous;e.operationRef=r.operationRef();e.recordedAt=Instant.now();
  e=entries.save(e);audit.record(subject,"MEDICO",r.patientId(),"clinical.entry.create","ALLOW");
  return ResponseEntity.status(HttpStatus.CREATED).body(dto(e));
 }
}
