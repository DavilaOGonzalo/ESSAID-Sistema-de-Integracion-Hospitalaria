package org.essaid.h3;
import jakarta.persistence.*; import java.time.LocalDate; import java.time.LocalTime; import java.time.LocalDateTime; import java.time.Instant; import java.math.BigDecimal;
@Entity @Table(name="registro_paciente") class Patient {
 protected Patient() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="codigo") Long id;
 Long getId(){return id;}
 String getSubjectId(){return subjectId;}
 @Column(name="nombre_paciente",nullable=false) String firstName; @Column(name="apellido_paciente",nullable=false) String lastName;
 @Column(name="nro_dni",nullable=false,unique=true) String dni; @Column(name="fecha_nac") LocalDate birthDate;
 @Column(name="grupo_sanguineo") String extra; @Column(name="subject_id",nullable=false,unique=true) String subjectId;
}
@Entity @Table(name="historial_paciente") class HistoryRecord {
 protected HistoryRecord() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="codigo_historial") Long id;
    @ManyToOne(optional=false) @JoinColumn(name="codigo") Patient patient;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="antecedentes_medicos",nullable=false) String description; @Column(name="registrado_el",nullable=false) LocalDate recordedAt;
}
@Entity @Table(name="registro_atencion") class VisitRecord {
 @ManyToOne @JoinColumn(name="source_appointment_id") MedicalAppointment appointment;
 @Column(name="author_subject",length=120) String doctorSubject;
 protected VisitRecord() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="codigo_atencion") Long id;
    @ManyToOne(optional=false) @JoinColumn(name="codigo") Patient patient;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="motivo",nullable=false) String diagnosis; @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.LONGVARCHAR) @Column(name="resultado",nullable=false) String treatment;
 @Column(name="fecha_registro",nullable=false) LocalDate visitDate;
}
@Entity @Table(name="medical_services") class MedicalService {
 protected MedicalService() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="service_id") Long id;
 @Column(name="service_code",nullable=false,unique=true,length=60) String code;
 @Column(name="service_name",nullable=false,length=160) String name;
 @Column(name="service_description",length=1000) String description;
 @Column(name="specialty_name",length=120) String specialty;
 @Column(name="site_name",length=120) String site;
 @Column(name="price",nullable=false,precision=10,scale=2) BigDecimal price;
 @Column(name="is_active",nullable=false) boolean active;
 @Column(name="access_type",nullable=false,length=16) String accessType;
 @Column(name="requires_approval",nullable=false) boolean authorizationRequired;
 @Column(name="payment_mode",nullable=false,length=24) String paymentMode;
 @Column(name="service_conditions",length=1000) String conditions;
}
@Entity @Table(name="practitioner_schedules") class DoctorSchedule {
 protected DoctorSchedule() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="schedule_id") Long id;
 @Column(name="practitioner_subject",nullable=false,length=120) String doctorSubject;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="service_code",referencedColumnName="service_code") MedicalService service;
 @Column(name="schedule_date",nullable=false) LocalDate date;
 @Column(name="start_at",nullable=false) LocalTime startTime;
 @Column(name="end_at",nullable=false) LocalTime endTime;
 @Column(name="slot_length",nullable=false) @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.SMALLINT) int slotMinutes;
 @Column(name="enabled",nullable=false) boolean active;
}
@Entity @Table(name="clinical_authorizations") class ClinicalAuthorization {
 protected ClinicalAuthorization() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="authorization_id") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="patient_code") Patient patient;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="history_code") HistoryRecord history;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="service_code",referencedColumnName="service_code") MedicalService service;
 @Column(name="practitioner_subject",nullable=false,length=120) String doctorSubject;
 @Column(name="clinical_reason",nullable=false,length=2000) String justification;
 @Column(name="issued_at",nullable=false) java.time.Instant issuedAt;
 @Column(name="expires_on") java.time.LocalDate validUntil;
 @Column(name="auth_state",nullable=false,length=16) String status;
 @Column(name="use_limit",nullable=false) int allowedUses;
 @Column(name="used_count",nullable=false) int usedUses;
 @Column(name="scope_type",nullable=false,length=40) String scope;
 @Column(name="recipient_hospitals",length=500) String permittedHospitals;
 @Column(name="origin_hospital",nullable=false,length=32) String sourceHospital;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="operation_ref",nullable=false,unique=true,length=36) String operationRef;
 @Column(name="changed_at",nullable=false) java.time.Instant updatedAt;
 @Version @Column(name="record_version",nullable=false) Long version;
}
@Entity @Table(name="medical_appointments") class MedicalAppointment {
 protected MedicalAppointment() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="appointment_id") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="patient_code") Patient patient;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="service_code",referencedColumnName="service_code") MedicalService service;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="schedule_id") DoctorSchedule schedule;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="authorization_id") ClinicalAuthorization authorization;
 @Column(name="practitioner_subject",nullable=false,length=120) String doctorSubject;
 @Column(name="starts_at",nullable=false) LocalDateTime startAt; @Column(name="ends_at",nullable=false) LocalDateTime endAt;
 @Column(name="price_snapshot",nullable=false,precision=10,scale=2) BigDecimal appliedPrice; @Column(name="payment_option",nullable=false,length=24) String paymentMode;
 @Column(name="appointment_state",nullable=false,length=32) String status; @Column(name="reserved_at",nullable=false) Instant reservedAt;
 @Column(name="hold_until",nullable=false) Instant holdExpiresAt; @Column(name="operation_ref",nullable=false,unique=true,length=100) String operationRef;
 @Version @Column(name="appointment_version",nullable=false) Long version;
}
@Entity @Table(name="simulated_payments") class SimulatedPayment {
 protected SimulatedPayment() {}
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="payment_code") Long id;
 @ManyToOne(optional=false,fetch=FetchType.LAZY) @JoinColumn(name="appointment_id") MedicalAppointment appointment;
 @Column(name="transaction_ref",nullable=false,unique=true,length=100) String operationRef;
 @Column(name="payment_channel",nullable=false,length=24) String paymentMode;
 @Column(name="amount_snapshot",nullable=false,precision=10,scale=2) BigDecimal amount;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="currency",nullable=false,length=3) String currency;
 @Column(name="transaction_state",nullable=false,length=32) String status;
 @Column(name="created_at",nullable=false) Instant createdAt;
}
