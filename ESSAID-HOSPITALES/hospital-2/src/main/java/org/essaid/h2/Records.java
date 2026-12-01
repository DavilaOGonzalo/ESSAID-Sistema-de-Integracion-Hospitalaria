package org.essaid.h2;
import jakarta.persistence.*; import java.time.LocalDate; import java.time.LocalTime; import java.time.LocalDateTime; import java.time.Instant; import java.math.BigDecimal;
@Entity @Table(name="pacientes_h2") class Patient {
 protected Patient() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="paciente_id") Long id;
 Long getId(){return id;}
 String getSubjectId(){return subjectId;}
 @Column(name="Nombre",nullable=false) String firstName; @Column(name="Apellido",nullable=false) String lastName;
 @Column(name="documento",nullable=false,unique=true) String dni; @Column(name="nacimiento") LocalDate birthDate;
 @Column(name="direccion") String extra; @Column(name="subject_id",nullable=false,unique=true) String subjectId;
}
@Entity @Table(name="historial_clinico") class HistoryRecord {
 protected HistoryRecord() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="historial_id") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="paciente_id") Patient patient;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="detalle_clinico",nullable=false) String description; @Column(name="fecha",nullable=false) LocalDate recordedAt;
}
@Entity @Table(name="consultas_medicas") class VisitRecord {
 @ManyToOne @JoinColumn(name="turno_origen_id") MedicalAppointment appointment;
 @Column(name="facultativo_autor",length=120) String doctorSubject;
 protected VisitRecord() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="consulta_id") Long id;
 @ManyToOne(optional=false) @JoinColumn(name="paciente_id") Patient patient;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="diagnostico_medico",nullable=false) String diagnosis; @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="indicaciones",nullable=false) String treatment;
 @Column(name="fecha_consulta",nullable=false) LocalDate visitDate;
}
@Entity @Table(name="prestaciones") class MedicalService {
 protected MedicalService() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id_prestacion") Long id;
 @Column(name="codigo_serv",nullable=false,unique=true,length=60) String code;
 @Column(name="nombre_prestacion",nullable=false,length=160) String name;
 @Column(name="detalle",length=1000) String description;
 @Column(name="area_especialidad",length=120) String specialty;
 @Column(name="sucursal",length=120) String site;
 @Column(name="tarifa",nullable=false,precision=10,scale=2) BigDecimal price;
 @Column(name="vigente",nullable=false) boolean active;
 @Column(name="acceso",nullable=false,length=16) String accessType;
 @Column(name="requiere_permiso",nullable=false) boolean authorizationRequired;
 @Column(name="forma_pago",nullable=false,length=24) String paymentMode;
 @Column(name="requisitos",length=1000) String conditions;
}
@Entity @Table(name="doctor_calendar") class DoctorSchedule {
 protected DoctorSchedule() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="calendar_id") Long id;
 @Column(name="medico_sub",nullable=false,length=120) String doctorSubject;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="prestacion_codigo",referencedColumnName="codigo_serv") MedicalService service;
 @Column(name="dia",nullable=false) LocalDate date;
 @Column(name="desde",nullable=false) LocalTime startTime;
 @Column(name="hasta",nullable=false) LocalTime endTime;
 @Column(name="slot_min",nullable=false) @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.SMALLINT) int slotMinutes;
 @Column(name="habilitado",nullable=false) boolean active;
}
@Entity @Table(name="permisos_medicos") class ClinicalAuthorization {
 protected ClinicalAuthorization() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="permiso_id") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="paciente_id") Patient patient;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="historial_id") HistoryRecord history;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="codigo_serv",referencedColumnName="codigo_serv") MedicalService service;
 @Column(name="medico_sub",nullable=false,length=120) String doctorSubject;
 @Column(name="motivo",nullable=false,length=2000) String justification;
 @Column(name="emitido",nullable=false) java.time.Instant issuedAt;
 @Column(name="valido_hasta") java.time.LocalDate validUntil;
 @Column(name="situacion",nullable=false,length=16) String status;
 @Column(name="limite_uso",nullable=false) int allowedUses;
 @Column(name="usos",nullable=false) int usedUses;
 @Column(name="tipo_alcance",nullable=false,length=40) String scope;
 @Column(name="hospitales_destino",length=500) String permittedHospitals;
 @Column(name="hospital_emisor",nullable=false,length=32) String sourceHospital;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="operation_uuid",nullable=false,unique=true,length=36) String operationRef;
 @Column(name="actualizado",nullable=false) java.time.Instant updatedAt;
 @Version @Column(name="row_version",nullable=false) Long version;
}
@Entity @Table(name="citas_h2") class MedicalAppointment {
 protected MedicalAppointment() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="cita_id") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="paciente_id") Patient patient;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="prestacion_codigo",referencedColumnName="codigo_serv") MedicalService service;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="calendar_id") DoctorSchedule schedule;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="permiso_id") ClinicalAuthorization authorization;
 @Column(name="medico_sub",nullable=false,length=120) String doctorSubject;
 @Column(name="inicio_cita",nullable=false) LocalDateTime startAt; @Column(name="fin_cita",nullable=false) LocalDateTime endAt;
 @Column(name="tarifa_cobrada",nullable=false,precision=10,scale=2) BigDecimal appliedPrice; @Column(name="forma_pago",nullable=false,length=24) String paymentMode;
 @Column(name="situacion",nullable=false,length=32) String status; @Column(name="reservada",nullable=false) Instant reservedAt;
 @Column(name="vence_reserva",nullable=false) Instant holdExpiresAt; @Column(name="operation_uuid",nullable=false,unique=true,length=100) String operationRef;
 @Version @Column(name="version_cita",nullable=false) Long version;
}
@Entity @Table(name="payments_h2") class SimulatedPayment {
 protected SimulatedPayment() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="payment_id") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="cita_id") MedicalAppointment appointment;
 @Column(name="payment_reference",nullable=false,unique=true,length=100) String operationRef;
 @Column(name="payment_method",nullable=false,length=24) String paymentMode;
 @Column(name="charged_amount",nullable=false,precision=10,scale=2) BigDecimal amount;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="currency_code",nullable=false,length=3) String currency;
 @Column(name="payment_state",nullable=false,length=32) String status;
 @Column(name="created_on",nullable=false) Instant createdAt;
}
