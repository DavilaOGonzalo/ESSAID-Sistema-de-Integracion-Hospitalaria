package org.essaid.h1;
import org.springframework.data.jpa.repository.JpaRepository; import java.util.*;
interface PatientRepository extends JpaRepository<Patient,Long> { Optional<Patient> findBySubjectId(String subjectId); boolean existsByDni(String dni); boolean existsBySubjectId(String subjectId); }
interface HistoryRepository extends JpaRepository<HistoryRecord,Long> { List<HistoryRecord> findByPatient_Id(Long id); }
interface VisitRepository extends JpaRepository<VisitRecord,Long> { List<VisitRecord> findByPatient_Id(Long id); }
interface CareGrantRepository extends JpaRepository<CareGrant,Long> { boolean existsByDoctorSubjectAndPatient_IdAndValidUntilGreaterThanEqual(String s,Long id,java.time.LocalDate date); }
interface AuditRepository extends JpaRepository<AuditEvent,Long> {}
interface MedicalServiceRepository extends JpaRepository<MedicalService,Long> {
 List<MedicalService> findByActiveTrueOrderByNameAsc();
 boolean existsByCodeIgnoreCase(String code);
 boolean existsByCodeIgnoreCaseAndIdNot(String code,Long id);
 java.util.Optional<MedicalService> findByCodeIgnoreCase(String code);
}
interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule,Long> { @org.springframework.data.jpa.repository.Query("select s.doctorSubject from DoctorSchedule s where s.id=:id") Optional<String> doctorSubjectForId(@org.springframework.data.repository.query.Param("id") Long id);
 List<DoctorSchedule> findByActiveTrueOrderByDateAscStartTimeAsc();
 List<DoctorSchedule> findByService_CodeAndActiveTrueAndDateBetweenOrderByDateAscStartTimeAsc(String code,java.time.LocalDate start,java.time.LocalDate end);
 boolean existsByDoctorSubjectIgnoreCaseAndService_CodeAndDateAndStartTimeAndEndTime(String doctor,String code,java.time.LocalDate date,java.time.LocalTime start,java.time.LocalTime end);
 boolean existsByDoctorSubjectIgnoreCaseAndService_CodeAndDateAndActiveTrueAndStartTimeLessThanAndEndTimeGreaterThan(String doctor,String code,java.time.LocalDate date,java.time.LocalTime end,java.time.LocalTime start);
 boolean existsByDoctorSubjectIgnoreCaseAndService_CodeAndDateAndActiveTrueAndStartTimeLessThanAndEndTimeGreaterThanAndIdNot(String doctor,String code,java.time.LocalDate date,java.time.LocalTime end,java.time.LocalTime start,Long id);
 @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @org.springframework.data.jpa.repository.Query("select s from DoctorSchedule s where s.id=:id") Optional<DoctorSchedule> lockById(@org.springframework.data.repository.query.Param("id") Long id);
}
interface ClinicalAuthorizationRepository extends JpaRepository<ClinicalAuthorization,Long> {
 List<ClinicalAuthorization> findByPatient_IdOrderByIssuedAtDesc(Long patientId);
 List<ClinicalAuthorization> findByPatient_IdAndService_CodeOrderByIssuedAtDesc(Long patientId,String serviceCode);
 boolean existsByOperationRef(String operationRef); Optional<ClinicalAuthorization> findByOperationRef(String operationRef);
 @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @org.springframework.data.jpa.repository.Query("select a from ClinicalAuthorization a where a.id=:id") Optional<ClinicalAuthorization> lockById(@org.springframework.data.repository.query.Param("id") Long id);
}
interface MedicalAppointmentRepository extends JpaRepository<MedicalAppointment,Long> { List<MedicalAppointment> findByStatusAndHoldExpiresAtBefore(String status,java.time.Instant instant); @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"schedule","service","patient"}) Optional<MedicalAppointment> findByOperationRef(String operationRef); List<MedicalAppointment> findByPatient_SubjectIdOrderByStartAtDesc(String subjectId); List<MedicalAppointment> findBySchedule_IdAndStartAt(Long scheduleId,java.time.LocalDateTime startAt); List<MedicalAppointment> findBySchedule_IdInAndStartAtGreaterThanEqualAndStartAtLessThan(java.util.Collection<Long> scheduleIds,java.time.LocalDateTime from,java.time.LocalDateTime until); @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @org.springframework.data.jpa.repository.Query("select a from MedicalAppointment a where a.id=:id") Optional<MedicalAppointment> lockById(@org.springframework.data.repository.query.Param("id") Long id); }
interface SimulatedPaymentRepository extends JpaRepository<SimulatedPayment,Long> { Optional<SimulatedPayment> findByOperationRef(String operationRef); Optional<SimulatedPayment> findFirstByAppointment_IdOrderByCreatedAtDesc(Long appointmentId); }
