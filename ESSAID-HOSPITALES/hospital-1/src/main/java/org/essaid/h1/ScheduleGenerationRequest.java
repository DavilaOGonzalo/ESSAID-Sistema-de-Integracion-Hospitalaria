package org.essaid.h1;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.Set;

record ScheduleGenerationRequest(
    @NotBlank @Size(max=120) String doctorSubject,
    @NotBlank @Size(max=60) String serviceCode,
    @NotEmpty Set<DayOfWeek> daysOfWeek,
    @NotNull LocalTime startTime,
    @NotNull LocalTime endTime,
    @Min(5) @Max(240) int slotMinutes
) {
    @AssertTrue(message="El rango debe ser ascendente y divisible por los minutos de turno")
    public boolean isRangeValid() {
        if (startTime == null || endTime == null || startTime.isBefore(LocalTime.MIDNIGHT)
            || !startTime.isBefore(endTime) || slotMinutes < 5) return false;
        long minutes = Duration.between(startTime, endTime).toMinutes();
        return minutes > 0 && minutes % slotMinutes == 0
            && startTime.getSecond() == 0 && endTime.getSecond() == 0;
    }
}
