package org.essaid.h1;
import java.time.*;
import jakarta.validation.constraints.*;
record ScheduleRequest(@NotBlank @Size(max=120) String doctorSubject,@NotBlank @Size(max=60) String serviceCode,
 @NotNull @FutureOrPresent LocalDate date,@NotNull LocalTime startTime,@NotNull LocalTime endTime,
 @Min(5) @Max(240) int slotMinutes,boolean active) {
 @AssertTrue(message="El rango debe ser ascendente y divisible por los minutos de turno")
 public boolean isRangeValid(){if(startTime==null||endTime==null||startTime.isAfter(endTime)||startTime.equals(endTime)||slotMinutes<5)return false;long minutes=Duration.between(startTime,endTime).toMinutes();return minutes>0&&minutes%slotMinutes==0&&startTime.getSecond()==0&&endTime.getSecond()==0;}
}
