package org.essaid.h1;
import java.time.LocalDateTime;
import jakarta.validation.constraints.*;
record AppointmentRequest(@NotNull Long scheduleId,@NotBlank @Size(max=60) String serviceCode,@NotNull @Future LocalDateTime startAt,
 Long authorizationId,@NotBlank @Size(min=8,max=100) String operationRef) {}
