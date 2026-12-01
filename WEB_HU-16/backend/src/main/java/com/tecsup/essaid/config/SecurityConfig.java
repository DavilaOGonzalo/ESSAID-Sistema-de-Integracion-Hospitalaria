package com.tecsup.essaid.config;

import com.tecsup.essaid.model.RolNombre;
import com.tecsup.essaid.security.JwtAuthFilter;
import com.tecsup.essaid.security.RespuestasSeguridad;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Configuracion de Spring Security.
 *
 * Aqui se valida EN EL BACKEND que cada rol solo pueda usar lo que le corresponde
 * (aunque alguien intente llamar la API directamente con Postman).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String PACIENTE = RolNombre.PACIENTE;
    private static final String MEDICO = RolNombre.MEDICO;
    private static final String PERSONAL_SALUD = RolNombre.PERSONAL_SALUD;
    private static final String ADMINISTRADOR = RolNombre.ADMINISTRADOR;

    private final JwtAuthFilter jwtAuthFilter;
    private final RespuestasSeguridad respuestasSeguridad;
    private final List<String> origenesPermitidos;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter,
                          RespuestasSeguridad respuestasSeguridad,
                          @Value("${essaid.cors.allowed-origins}") List<String> origenesPermitidos) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.respuestasSeguridad = respuestasSeguridad;
        this.origenesPermitidos = origenesPermitidos;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)          // API REST sin cookies de sesion
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(respuestasSeguridad.noAutenticado())
                        .accessDeniedHandler(respuestasSeguridad.accesoDenegado()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()

                        // EP-01: registro e inicio de sesion (publicos)
                        .requestMatchers(HttpMethod.POST, "/api/auth/registro", "/api/auth/login").permitAll()
                        // EP-01: mis datos (cualquier usuario autenticado, solo los suyos)
                        .requestMatchers("/api/perfil/**").authenticated()

                        // EP-02: funciones del medico
                        .requestMatchers("/api/pacientes/**").hasRole(MEDICO)
                        .requestMatchers("/api/atenciones/**").hasRole(MEDICO)

                        // EP-03: hospitales y servicios
                        .requestMatchers(HttpMethod.PATCH, "/api/servicios/*/disponibilidad")
                            .hasAnyRole(PERSONAL_SALUD, ADMINISTRADOR)
                        .requestMatchers(HttpMethod.GET, "/api/hospitales/**", "/api/servicios/**").authenticated()

                        // EP-04: horarios y citas
                        .requestMatchers(HttpMethod.GET, "/api/horarios/**").authenticated()
                        .requestMatchers("/api/citas/**").hasRole(PACIENTE)

                        // Auditoria
                        .requestMatchers(HttpMethod.GET, "/api/auditoria/mia").authenticated()
                        .requestMatchers("/api/auditoria/**").hasRole(ADMINISTRADOR)

                        // Todo lo demas: denegado por defecto
                        .anyRequest().denyAll())
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * JwtAuthFilter es un @Component; sin esto Spring Boot tambien lo registraria
     * como filtro "normal" del servidor y se ejecutaria fuera de Spring Security.
     */
    @Bean
    public FilterRegistrationBean<JwtAuthFilter> desactivarRegistroAutomatico(JwtAuthFilter filtro) {
        FilterRegistrationBean<JwtAuthFilter> registro = new FilterRegistrationBean<>(filtro);
        registro.setEnabled(false);
        return registro;
    }

    /** BCrypt: las contrasenas se guardan encriptadas. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /** Permite que el frontend React (localhost:5173 o 127.0.0.1:5173) consuma la API. */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origenesPermitidos);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
