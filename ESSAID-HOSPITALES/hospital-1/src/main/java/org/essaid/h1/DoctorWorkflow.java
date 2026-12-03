package org.essaid.h1;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

record CareGrantInput(@NotNull Long patientId,@NotBlank @Size(max=120) String doctorSubject,@NotNull LocalDate validUntil,@NotBlank @Size(max=160) String verificationReference) {}
record AppointmentAction(@NotBlank @Pattern(regexp="START|COMPLETE|NO_SHOW|CANCEL") String action) {}

@RestController @RequestMapping("/api") class DoctorWorkflow {
 private final CareGrantRepository grants;private final PatientRepository patients;private final ClinicianRepository doctors;private final MedicalAppointmentRepository appointments;private final VisitRepository visits;private final HospitalService service;private final AuditWriter audit;
 DoctorWorkflow(CareGrantRepository g,PatientRepository p,ClinicianRepository d,MedicalAppointmentRepository a,VisitRepository v,HospitalService s,AuditWriter w){grants=g;patients=p;doctors=d;appointments=a;visits=v;service=s;audit=w;}
 private String subject(Authentication a){return ((JwtAuthenticationToken)a).getToken().getSubject();}
 private void doctor(Authentication a){if(a.getAuthorities().stream().noneMatch(x->x.getAuthority().equals("ROLE_MEDICO"))||doctors.findBySubjectAndActiveTrue(subject(a)).isEmpty())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Médico no habilitado en este hospital");}
 @PostMapping("/admin/relaciones-asistenciales") @Transactional Object grant(@Valid @RequestBody CareGrantInput r,Authentication a){
  if(doctors.findBySubjectAndActiveTrue(r.doctorSubject()).isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Médico local no registrado");
  Patient patient=patients.findById(r.patientId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Paciente inexistente"));
  CareGrant g=grants.findAll().stream().filter(x->x.doctorSubject.equals(r.doctorSubject())&&x.patient.getId().equals(r.patientId())).findFirst().orElseGet(CareGrant::new);
  g.doctorSubject=r.doctorSubject();g.patient=patient;g.validUntil=r.validUntil();g.verificationReference=r.verificationReference();grants.save(g);audit.record(subject(a),"ADMIN",patient.id,"care.grant.manage","ALLOW");return Map.of("id",g.id,"validUntil",g.validUntil,"sourceHospital","HOSPITAL-1");
 }
 @GetMapping("/medico/pacientes") @Transactional(readOnly=true) Object patients(Authentication a){doctor(a);return grants.findAll().stream().filter(g->g.doctorSubject.equals(subject(a))&&!g.validUntil.isBefore(LocalDate.now())).map(g->service.patient(g.patient.getId(),a)).toList();}
 @GetMapping("/medico/agenda") @Transactional(readOnly=true) Object agenda(Authentication a){doctor(a);return appointments.findAll().stream().filter(x->x.doctorSubject.equals(subject(a))&&Set.of("CONFIRMADA","EN_ATENCION").contains(x.status)).sorted(Comparator.comparing(x->x.startAt)).map(x->Map.of("sourceHospital","HOSPITAL-1","id",x.id,"patientRecordId",x.patient.getId(),"patientName",x.patient.firstName+" "+x.patient.lastName,"serviceCode",x.service.code,"start",x.startAt,"end",x.endAt,"status",x.status)).toList();}
 @PostMapping("/medico/citas/{id}/estado") @Transactional Object transition(@PathVariable Long id,@Valid @RequestBody AppointmentAction action,Authentication a){
  doctor(a);MedicalAppointment x=appointments.lockById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Cita inexistente"));
  if(!x.doctorSubject.equals(subject(a)))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"La cita no pertenece a la agenda de este médico");
  if(!"CANCEL".equals(action.action())&&x.startAt.isAfter(LocalDateTime.now()))throw new ResponseStatusException(HttpStatus.CONFLICT,"La cita aún no comienza");
  String next=switch(action.action()){
   case "START" -> {if(!x.status.equals("CONFIRMADA"))throw new ResponseStatusException(HttpStatus.CONFLICT,"La cita no está confirmada");service.requireDoctorGrant(x.patient.getId(),a);yield "EN_ATENCION";}
   case "COMPLETE" -> {if(!x.status.equals("EN_ATENCION"))throw new ResponseStatusException(HttpStatus.CONFLICT,"La cita no está en atención");if(visits.findByPatient_Id(x.patient.getId()).stream().noneMatch(v->subject(a).equals(v.doctorSubject)&&v.appointment!=null&&v.appointment.id.equals(x.id)))throw new ResponseStatusException(HttpStatus.CONFLICT,"Registre primero la atención clínica del profesional");yield "COMPLETADA";}
   case "CANCEL" -> {if(!x.status.equals("CONFIRMADA"))throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se pueden cancelar citas confirmadas");if(!x.startAt.isAfter(LocalDateTime.now()))throw new ResponseStatusException(HttpStatus.CONFLICT,"No se puede cancelar una cita que ya comenzó");yield "CANCELADA";}
   default -> {if(!x.status.equals("CONFIRMADA"))throw new ResponseStatusException(HttpStatus.CONFLICT,"Solo se puede marcar inasistencia en una cita confirmada");yield "NO_ASISTIO";}
  };
  x.status=next;appointments.save(x);if("CANCEL".equals(action.action()))service.cancelAppointmentByDoctor(x,a);audit.record(subject(a),"MEDICO",x.patient.getId(),"appointment."+action.action(),"ALLOW");return Map.of("id",x.id,"patientRecordId",x.patient.getId(),"status",x.status,"sourceHospital","HOSPITAL-1");
 }
}
