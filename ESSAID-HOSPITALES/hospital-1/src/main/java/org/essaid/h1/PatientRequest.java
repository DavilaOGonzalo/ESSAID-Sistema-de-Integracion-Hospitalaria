package org.essaid.h1;
import jakarta.validation.constraints.*; import java.time.LocalDate;
public record PatientRequest(@NotBlank @Size(max=100) String firstName,@NotBlank @Size(max=100) String lastName,@NotBlank @Pattern(regexp="[0-9A-Za-z-]{4,20}") String document,@Past LocalDate birthDate,@Size(max=180) String contact,@NotBlank @Size(max=120) String subjectId) {}
