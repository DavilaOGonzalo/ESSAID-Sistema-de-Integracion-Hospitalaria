package org.essaid.h1;
import java.time.LocalDate;
import jakarta.validation.constraints.*;
record AuthorizationRequest(@NotNull Long patientId,@NotNull Long historyId,@NotBlank @Size(max=60) String serviceCode,
 @NotBlank @Size(min=10,max=2000) String justification,@FutureOrPresent LocalDate validUntil,
 @Min(1) @Max(10) int allowedUses,@NotBlank @Pattern(regexp="SERVICE|SPECIALTY") String scope,
 @Size(max=500) String permittedHospitals,@Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}") String operationRef) {
 AuthorizationRequest(Long patientId,Long historyId,String serviceCode,String justification,LocalDate validUntil,int allowedUses,String scope,String permittedHospitals){this(patientId,historyId,serviceCode,justification,validUntil,allowedUses,scope,permittedHospitals,null);}
}
