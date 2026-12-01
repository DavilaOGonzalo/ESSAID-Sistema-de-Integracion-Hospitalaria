package org.essaid.h1;
import jakarta.persistence.*; import java.time.LocalDate; import java.time.LocalTime; import java.time.LocalDateTime; import java.time.Instant; import java.math.BigDecimal;
@Entity @Table(name="pacientes") class Patient {
 protected Patient() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_paciente") Long id;
 Long getId(){return id;}
 String getSubjectId(){return subjectId;}
 @Column(name="nombre",nullable=false) String firstName; @Column(name="apellido",nullable=false) String lastName;
 @Column(name="dni",nullable=false,unique=true) String dni; @Column(name="fecha_nacimiento") LocalDate birthDate;
 @Column(name="telefono") String extra; @Column(name="subject_id",nullable=false,unique=true) String subjectId;
}
@Entity @Table(name="antecedentes") class HistoryRecord {
 protected HistoryRecord() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_antecedente") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="id_paciente") Patient patient;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="descripcion",nullable=false) String description; @Column(name="fecha_registro",nullable=false) LocalDate recordedAt;
}
@Entity @Table(name="atenciones") class VisitRecord {
 @ManyToOne @JoinColumn(name="cita_origen_id") MedicalAppointment appointment;
 @Column(name="medico_autor",length=120) String doctorSubject;
 protected VisitRecord() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_atencion") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="id_paciente") Patient patient;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="diagnostico",nullable=false) String diagnosis; @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="tratamiento",nullable=false) String treatment;
 @Column(name="fecha_atencion",nullable=false) LocalDate visitDate;
}
@Entity @Table(name="servicio_medico") class MedicalService {
 protected MedicalService() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_servicio") Long id;
 @Column(name="codigo_servicio",nullable=false,unique=true,length=60) String code;
 @Column(name="nombre_servicio",nullable=false,length=160) String name;
 @Column(name="descripcion",length=1000) String description;
 @Column(name="especialidad",length=120) String specialty;
 @Column(name="sede",length=120) String site;
 @Column(name="precio",nullable=false,precision=10,scale=2) BigDecimal price;
 @Column(name="activo",nullable=false) boolean active;
 @Column(name="tipo_acceso",nullable=false,length=16) String accessType;
 @Column(name="requiere_autorizacion",nullable=false) boolean authorizationRequired;
 @Column(name="modalidad_pago",nullable=false,length=24) String paymentMode;
 @Column(name="condiciones",length=1000) String conditions;
}
@Entity @Table(name="medico_horario") class DoctorSchedule {
 protected DoctorSchedule() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_horario") Long id;
 @Column(name="doctor_subject",nullable=false,length=120) String doctorSubject;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="codigo_servicio",referencedColumnName="codigo_servicio") MedicalService service;
 @Column(name="fecha",nullable=false) LocalDate date;
 @Column(name="hora_inicio",nullable=false) LocalTime startTime;
 @Column(name="hora_fin",nullable=false) LocalTime endTime;
 @Column(name="duracion_minutos",nullable=false) @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.SMALLINT) int slotMinutes;
 @Column(name="activo",nullable=false) boolean active;
}
@Entity @Table(name="autorizacion_medica") class ClinicalAuthorization {
 protected ClinicalAuthorization() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_autorizacion") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="id_paciente") Patient patient;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="id_antecedente") HistoryRecord history;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="codigo_servicio",referencedColumnName="codigo_servicio") MedicalService service;
 @Column(name="doctor_subject",nullable=false,length=120) String doctorSubject;
 @Column(name="justificacion",nullable=false,length=2000) String justification;
 @Column(name="emitida_en",nullable=false) Instant issuedAt;
 @Column(name="vence_el") LocalDate validUntil;
 @Column(name="estado",nullable=false,length=16) String status;
 @Column(name="usos_permitidos",nullable=false) int allowedUses;
 @Column(name="usos_realizados",nullable=false) int usedUses;
 @Column(name="alcance",nullable=false,length=40) String scope;
 @Column(name="hospitales_permitidos",length=500) String permittedHospitals;
 @Column(name="hospital_origen",nullable=false,length=32) String sourceHospital;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="referencia_operacion",nullable=false,unique=true,length=36) String operationRef;
 @Column(name="actualizada_en",nullable=false) Instant updatedAt;
 @Version @Column(name="version",nullable=false) Long version;
}
@Entity @Table(name="citas_medicas") class MedicalAppointment {
 protected MedicalAppointment() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_cita") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="id_paciente") Patient patient;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="codigo_servicio",referencedColumnName="codigo_servicio") MedicalService service;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="id_horario") DoctorSchedule schedule;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="id_autorizacion") ClinicalAuthorization authorization;
 @Column(name="doctor_subject",nullable=false,length=120) String doctorSubject;
 @Column(name="inicio",nullable=false) LocalDateTime startAt;
 @Column(name="fin",nullable=false) LocalDateTime endAt;
 @Column(name="tarifa_aplicada",nullable=false,precision=10,scale=2) BigDecimal appliedPrice;
 @Column(name="modalidad_pago",nullable=false,length=24) String paymentMode;
 @Column(name="estado",nullable=false,length=32) String status;
 @Column(name="reservada_en",nullable=false) Instant reservedAt;
 @Column(name="vence_reserva",nullable=false) Instant holdExpiresAt;
 @Column(name="referencia_operacion",nullable=false,unique=true,length=100) String operationRef;
 @Version @Column(name="version",nullable=false) Long version;
}
@Entity @Table(name="cobro_simulado") class SimulatedPayment {
 protected SimulatedPayment() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_cobro") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="id_cita") MedicalAppointment appointment;
 @Column(name="referencia_pago",nullable=false,unique=true,length=100) String operationRef;
 @Column(name="modo_pago",nullable=false,length=24) String paymentMode;
 @Column(name="importe",nullable=false,precision=10,scale=2) BigDecimal amount;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="moneda",nullable=false,length=3) String currency;
 @Column(name="resultado",nullable=false,length=32) String status;
 @Column(name="registrado_en",nullable=false) Instant createdAt;
}
