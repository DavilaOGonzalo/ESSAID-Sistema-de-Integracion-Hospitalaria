package org.essaid.h1;
import java.net.URI; import java.util.*; import jakarta.validation.Valid; import org.springframework.http.*; import org.springframework.security.core.Authentication; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api") class HospitalController {
 private final HospitalService service; HospitalController(HospitalService s){service=s;}
 private ResponseEntity<?> paymentResponse(java.util.Map<String,Object> value){return ResponseEntity.status(Boolean.TRUE.equals(value.get("duplicate"))?HttpStatus.OK:HttpStatus.CREATED).body(value);}
 @GetMapping("/servicios") Object services(){return service.services();}
 @GetMapping("/servicios/{id}") Object service(@PathVariable Long id){return service.service(id);}
 @PostMapping("/admin/servicios") ResponseEntity<?> createService(@Valid @RequestBody ServiceRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.createService(r,a));}
 @PutMapping("/admin/servicios/{id}") Object updateService(@PathVariable Long id,@Valid @RequestBody ServiceRequest r,Authentication a){return service.updateService(id,r,a);}
 @GetMapping("/servicios/{code}/disponibilidad") Object availability(@PathVariable String code,@RequestParam String desde,@RequestParam String hasta){return service.availability(code,desde,hasta);}
 @GetMapping("/admin/horarios") Object schedules(Authentication a){return service.schedules(a);}
 @PostMapping("/admin/horarios") ResponseEntity<?> createSchedule(@Valid @RequestBody ScheduleRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.createSchedule(r,a));}
 @PostMapping("/admin/horarios/generar-30-dias") ResponseEntity<?> generateSchedules(@Valid @RequestBody ScheduleGenerationRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.generateSchedules30Days(r,a));}
 @PutMapping("/admin/horarios/{id}") Object updateSchedule(@PathVariable Long id,@Valid @RequestBody ScheduleRequest r,Authentication a){return service.updateSchedule(id,r,a);}
 @GetMapping("/pacientes/{id}/autorizaciones") Object patientAuthorizations(@PathVariable Long id,Authentication a){return service.patientAuthorizations(id,a);}
 @PostMapping("/autorizaciones") ResponseEntity<?> createAuthorization(@Valid @RequestBody AuthorizationRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.createAuthorization(r,a));}
 @PutMapping("/autorizaciones/{id}") Object updateAuthorization(@PathVariable Long id,@Valid @RequestBody AuthorizationRequest r,Authentication a){return service.updateAuthorization(id,r,a);}
 @PostMapping("/autorizaciones/{id}/revocar") Object revokeAuthorization(@PathVariable Long id,Authentication a){return service.revokeAuthorization(id,a);}
 @GetMapping("/autorizaciones/validar") Object validateAuthorization(@RequestParam String serviceCode,Authentication a){return service.validateAuthorization(serviceCode,a);}
 @PostMapping("/citas/reservas") ResponseEntity<?> reserveAppointment(@Valid @RequestBody AppointmentRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.reserveAppointment(r,a));}
 @GetMapping("/pacientes/me/citas") Object myAppointments(Authentication a){return service.myAppointments(a);}
 @PostMapping("/citas/{id}/confirmar") Object confirmAppointment(@PathVariable Long id,Authentication a){return service.confirmAppointment(id,a);}
 @PostMapping("/citas/{id}/cancelar") Object cancelAppointment(@PathVariable Long id,Authentication a){return service.cancelAppointment(id,a);}
 @PostMapping("/citas/{id}/pagos/simular") ResponseEntity<?> simulatePayment(@PathVariable Long id,@Valid @RequestBody PaymentSimulationRequest r,Authentication a){return paymentResponse(service.simulatePayment(id,r,a));}
 @GetMapping("/pacientes/me") Object me(Authentication a){return service.me(a);}
 @GetMapping("/pacientes/{id}") Object patient(@PathVariable Long id,Authentication a){return service.patient(id,a);}
 @GetMapping("/pacientes/{id}/antecedentes") Object histories(@PathVariable Long id,Authentication a){return service.histories(id,a);}
 @GetMapping("/pacientes/{id}/atenciones") Object visits(@PathVariable Long id,Authentication a){return service.visits(id,a);}
 @GetMapping("/atenciones/{id}") Object visit(@PathVariable Long id,Authentication a){return service.visit(id,a);}
 @PostMapping("/atenciones") ResponseEntity<?> createVisit(@Valid @RequestBody ClinicalRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.createVisit(r,a));}
 @PutMapping("/atenciones/{id}") Object updateVisit(@PathVariable Long id,@Valid @RequestBody ClinicalRequest r,Authentication a){return service.updateVisit(id,r,a);}
 @DeleteMapping("/atenciones/{id}") ResponseEntity<Void> deleteVisit(@PathVariable Long id,Authentication a){service.deleteVisit(id,a);return ResponseEntity.noContent().build();}
 @PostMapping("/antecedentes") ResponseEntity<?> createHistory(@Valid @RequestBody HistoryRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.createHistory(r,a));}
 @GetMapping("/admin/pacientes") Object adminPatients(Authentication a){return service.adminPatients(a);}
 @PostMapping("/admin/pacientes") ResponseEntity<?> createPatient(@Valid @RequestBody PatientRequest r,Authentication a){return ResponseEntity.status(HttpStatus.CREATED).body(service.createPatient(r,a));}
 @PutMapping("/admin/pacientes/{id}") Object updatePatient(@PathVariable Long id,@Valid @RequestBody PatientRequest r,Authentication a){return service.updatePatient(id,r,a);}
 @GetMapping("/admin/atenciones") Object adminVisits(Authentication a){return service.adminVisits(a);}
}
