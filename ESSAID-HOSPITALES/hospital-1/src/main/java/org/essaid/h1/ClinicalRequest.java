package org.essaid.h1;
import jakarta.validation.constraints.*;import java.time.LocalDate;
public record ClinicalRequest(@NotNull @Positive Long patientId,@NotBlank @Size(max=2000) String title,@NotBlank @Size(max=4000) String details,@NotNull @PastOrPresent LocalDate date,@Positive Long appointmentId) {
 public ClinicalRequest(Long patientId,String title,String details,LocalDate date){this(patientId,title,details,date,null);}
}
