package org.essaid.h2;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class SecurityConfig {
 @Bean SecurityFilterChain security(HttpSecurity http) throws Exception {
  return http.csrf(c->c.disable()).authorizeHttpRequests(a->a
   .requestMatchers("/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").permitAll()
   .requestMatchers("/api/admin/servicios/**").hasRole("ADMIN_HOSPITAL")
   .requestMatchers("/api/admin/horarios/**").hasRole("ADMIN_HOSPITAL")
   .requestMatchers("/api/admin/**").hasRole("ADMIN")
   .requestMatchers("/api/**").authenticated().anyRequest().denyAll())
   .exceptionHandling(e->e.authenticationEntryPoint(JsonSecurityHandlers.unauthorized()).accessDeniedHandler(JsonSecurityHandlers.forbidden()))
   .oauth2ResourceServer(o->o.authenticationEntryPoint(JsonSecurityHandlers.unauthorized()).jwt(j->j.jwtAuthenticationConverter(jwtConverter()))).build();
 }
 @Bean Converter<Jwt,? extends AbstractAuthenticationToken> jwtConverter(){
  JwtGrantedAuthoritiesConverter scopes=new JwtGrantedAuthoritiesConverter();
  JwtAuthenticationConverter c=new JwtAuthenticationConverter();
  c.setJwtGrantedAuthoritiesConverter(jwt->{
   Set<GrantedAuthority> out=new HashSet<>(scopes.convert(jwt));
   List<String> claimRoles=jwt.getClaimAsStringList("roles");
   Set<String> roles=new HashSet<>(claimRoles==null?List.of():claimRoles);
   Object realm=jwt.getClaims().get("realm_access");
   if(realm instanceof Map<?,?> m && m.get("roles") instanceof Collection<?> rs)
    rs.stream().filter(String.class::isInstance).map(String.class::cast).forEach(roles::add);
   roles.forEach(r->out.add(new SimpleGrantedAuthority("ROLE_"+r.toUpperCase(Locale.ROOT))));
   return out;
  });
  return c;
 }
 @Bean JwtDecoder jwtDecoder(
  @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:http://localhost:8080/realms/essaid}") String issuer,
  @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri:http://localhost:8080/realms/essaid/protocol/openid-connect/certs}") String jwks,
  @Value("${essaid.audience:hospital-2-api}") String audience,
  @Value("${essaid.trusted-client-id:essaid-mobile-backend}") String trustedClient){
  NimbusJwtDecoder decoder=NimbusJwtDecoder.withJwkSetUri(jwks).build();
  OAuth2TokenValidator<Jwt> issuerValidator=JwtValidators.createDefaultWithIssuer(issuer);
  OAuth2TokenValidator<Jwt> audienceValidator=jwt->jwt.getAudience().contains(audience)
   ?OAuth2TokenValidatorResult.success()
   :OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token","Required audience is missing",null));
  OAuth2TokenValidator<Jwt> clientValidator=jwt->{
   String azp=jwt.getClaimAsString("azp");
   String client=azp==null?jwt.getClaimAsString("client_id"):azp;
   return trustedClient.equals(client)?OAuth2TokenValidatorResult.success()
    :OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token","Untrusted client",null));
  };
  decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerValidator,audienceValidator,clientValidator));
  return decoder;
 }
}
