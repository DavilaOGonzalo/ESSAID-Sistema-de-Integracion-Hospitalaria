package org.essaid.h2;
import jakarta.validation.constraints.NotBlank; import jakarta.validation.constraints.Size;
record PaymentSimulationRequest(@NotBlank @Size(min=8,max=100) String operationRef) {}
