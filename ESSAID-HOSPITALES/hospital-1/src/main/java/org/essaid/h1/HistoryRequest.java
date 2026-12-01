package org.essaid.h1;
import jakarta.validation.constraints.*; import java.time.LocalDate;
public record HistoryRequest(@NotNull @Positive Long patientId,@NotBlank @Size(max=4000) String description,@NotNull @PastOrPresent LocalDate date) {}
