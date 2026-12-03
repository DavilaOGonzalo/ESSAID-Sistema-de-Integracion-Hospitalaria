package org.essaid.h1;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Entity @Table(name="sede_hospitalaria") class ClinicSite {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_sede") Long id;
 @Column(name="codigo_sede",unique=true,nullable=false,length=60) String code;
 @Column(name="nombre_sede",nullable=false,length=160) String name;
 @Column(name="direccion_sede",length=500) String address;
 @Column(name="activa",nullable=false) boolean active;
}
@Entity @Table(name="consultorio") class ClinicRoom {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_consultorio") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="id_sede") ClinicSite site;
 @Column(name="codigo_consultorio",unique=true,nullable=false,length=60) String code;
 @Column(name="nombre_consultorio",nullable=false,length=160) String name;
}
@Entity @Table(name="profesional_medico") class Clinician {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_profesional") Long id;
 @Column(name="identidad_profesional",unique=true,nullable=false,length=120) String subject;
 @Column(name="nombre_profesional",nullable=false,length=160) String name;
 @Column(name="colegiatura",unique=true,nullable=false,length=30) String license;
 @Column(name="especialidad_profesional",nullable=false,length=120) String specialty;
 @Column(name="habilitado",nullable=false) boolean active;
}
@Entity @Table(name="asignacion_profesional",uniqueConstraints=@UniqueConstraint(columnNames={"id_profesional","id_servicio","id_consultorio"})) class ClinicianAssignment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_asignacion") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="id_profesional") Clinician doctor;
 @ManyToOne(optional=false) @JoinColumn(name="id_servicio") MedicalService service;
 @ManyToOne(optional=false) @JoinColumn(name="id_consultorio") ClinicRoom room;
}
interface ClinicSiteRepository extends JpaRepository<ClinicSite,Long> {}
interface ClinicRoomRepository extends JpaRepository<ClinicRoom,Long> {}
interface ClinicianRepository extends JpaRepository<Clinician,Long> {Optional<Clinician> findBySubjectAndActiveTrue(String subject); @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @org.springframework.data.jpa.repository.Query("select d from Clinician d where d.subject=:subject") Optional<Clinician> lockBySubject(@org.springframework.data.repository.query.Param("subject") String subject);}
interface ClinicianAssignmentRepository extends JpaRepository<ClinicianAssignment,Long> { @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"doctor","service","room","room.site"}) @org.springframework.data.jpa.repository.Query("select a from ClinicianAssignment a where a.doctor.active=true and a.service.active=true and a.room.site.active=true") List<ClinicianAssignment> findActiveWithDetails(); }
record SiteInput(@NotBlank @Size(max=60) String code,@NotBlank @Size(max=160) String name,@Size(max=500) String address,boolean active) {}
record RoomInput(@NotNull Long siteId,@NotBlank @Size(max=60) String code,@NotBlank @Size(max=160) String name) {}
record DoctorInput(@NotBlank @Size(max=120) String subject,@NotBlank @Size(max=160) String name,@NotBlank @Size(max=30) String license,@NotBlank @Size(max=120) String specialty,boolean active) {}
record AssignmentInput(@NotNull Long doctorId,@NotNull Long serviceId,@NotNull Long roomId) {}

@RestController @RequestMapping("/api") class ClinicCatalogController {
 private final ClinicSiteRepository sites;private final ClinicRoomRepository rooms;private final ClinicianRepository doctors;private final ClinicianAssignmentRepository assignments;private final MedicalServiceRepository services;
 ClinicCatalogController(ClinicSiteRepository s,ClinicRoomRepository r,ClinicianRepository d,ClinicianAssignmentRepository a,MedicalServiceRepository m){sites=s;rooms=r;doctors=d;assignments=a;services=m;}
 private <T>T required(Optional<T> value){return value.orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Referencia del catálogo no encontrada"));}
 @GetMapping("/admin/catalogo/medicos") @Transactional(readOnly=true) Object adminDoctors(){return doctors.findAll().stream().map(d->Map.of("id",d.id,"subject",d.subject,"name",d.name,"license",d.license,"specialty",d.specialty,"active",d.active)).toList();}
 @GetMapping("/sedes") @Transactional(readOnly=true) Object sites(){return sites.findAll().stream().filter(s->s.active).map(s->{Map<String,Object> d=new LinkedHashMap<>();d.put("sourceHospital","HOSPITAL-1");d.put("id",s.id);d.put("code",s.code);d.put("name",s.name);if(s.address!=null)d.put("address",s.address);d.put("rooms",rooms.findAll().stream().filter(r->r.site.id.equals(s.id)).map(r->Map.of("id",r.id,"code",r.code,"name",r.name)).toList());return d;}).toList();}
 @GetMapping("/medicos") @Transactional(readOnly=true) Object doctors(@RequestParam(required=false) String serviceCode){return assignments.findAll().stream().filter(a->a.doctor.active&&a.service.active&&a.room.site.active&&(serviceCode==null||a.service.code.equals(serviceCode))).map(a->Map.of("sourceHospital","HOSPITAL-1","id",a.doctor.id,"subject",a.doctor.subject,"name",a.doctor.name,"license",a.doctor.license,"specialty",a.doctor.specialty,"serviceCode",a.service.code,"site",a.room.site.name,"room",a.room.name,"assignmentId",a.id)).toList();}
 @PostMapping("/admin/catalogo/sedes") @ResponseStatus(HttpStatus.CREATED) @Transactional Object createSite(@Valid @RequestBody SiteInput r){ClinicSite s=new ClinicSite();s.code=r.code();s.name=r.name();s.address=r.address();s.active=r.active();return Map.of("id",sites.save(s).id);}
 @PostMapping("/admin/catalogo/consultorios") @ResponseStatus(HttpStatus.CREATED) @Transactional Object createRoom(@Valid @RequestBody RoomInput r){ClinicRoom c=new ClinicRoom();c.site=required(sites.findById(r.siteId()));c.code=r.code();c.name=r.name();return Map.of("id",rooms.save(c).id);}
 @PostMapping("/admin/catalogo/medicos") @ResponseStatus(HttpStatus.CREATED) @Transactional Object createDoctor(@Valid @RequestBody DoctorInput r){Clinician d=new Clinician();d.subject=r.subject();d.name=r.name();d.license=r.license();d.specialty=r.specialty();d.active=r.active();d=doctors.save(d);return Map.of("id",d.id,"subject",d.subject,"active",d.active);}
 @PutMapping("/admin/catalogo/medicos/{id}") @Transactional Object updateDoctor(@PathVariable Long id,@Valid @RequestBody DoctorInput r){Clinician d=required(doctors.findById(id));if(!d.subject.equals(r.subject()))throw new ResponseStatusException(HttpStatus.CONFLICT,"No se puede sustituir la identidad original de un profesional");d.name=r.name();d.license=r.license();d.specialty=r.specialty();d.active=r.active();doctors.save(d);return Map.of("id",d.id);}
 @PostMapping("/admin/catalogo/asignaciones") @ResponseStatus(HttpStatus.CREATED) @Transactional Object assign(@Valid @RequestBody AssignmentInput r){ClinicianAssignment a=new ClinicianAssignment();a.doctor=required(doctors.findById(r.doctorId()));a.service=required(services.findById(r.serviceId()));a.room=required(rooms.findById(r.roomId()));return Map.of("id",assignments.save(a).id);}
}
