package org.essaid.h1;
import java.math.BigDecimal;
import jakarta.validation.constraints.*;
record ServiceRequest(@NotBlank @Size(max=60) String code,@NotBlank @Size(max=160) String name,
 @Size(max=1000) String description,@Size(max=120) String specialty,@Size(max=120) String site,
 @NotNull @DecimalMin("0.00") @Digits(integer=8,fraction=2) BigDecimal price,
 boolean active,@NotBlank @Pattern(regexp="DIRECT|RESTRICTED") String accessType,
 boolean authorizationRequired,@NotBlank @Pattern(regexp="UPFRONT|IN_PERSON|POST_SERVICE|INSURANCE") String paymentMode,
 @Size(max=1000) String conditions) {
 @AssertTrue(message="DIRECT no requiere autorización y RESTRICTED sí la requiere")
 public boolean isAccessConfigurationValid(){return ("DIRECT".equals(accessType)&&!authorizationRequired)||("RESTRICTED".equals(accessType)&&authorizationRequired);}
}
