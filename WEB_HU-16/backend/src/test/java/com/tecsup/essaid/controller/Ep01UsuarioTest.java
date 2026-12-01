package com.tecsup.essaid.controller;

import com.tecsup.essaid.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** EP-01: registro, inicio de sesion, consulta y actualizacion de datos (HU-01 a HU-04). */
@SpringBootTest
@AutoConfigureMockMvc
class Ep01UsuarioTest extends ApiTestBase {

    private Map<String, Object> registro(String dni, String correo) {
        Map<String, Object> body = new HashMap<>();
        body.put("nombres", "Frank");
        body.put("apellidos", "Soriano Feliciano");
        body.put("dni", dni);
        body.put("correo", correo);
        body.put("password", "secreto123");
        body.put("telefono", "912345678");
        body.put("fechaNacimiento", "2005-03-10");
        return body;
    }

    @Test
    void hu01_registraPacienteYCreaSuPerfilMedico() throws Exception {
        mockMvc.perform(post("/api/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registro("71234567", "frank.test@tecsup.edu.pe"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rol").value("PACIENTE"))
                .andExpect(jsonPath("$.password").doesNotExist());

        String token = loginCon("frank.test@tecsup.edu.pe", "secreto123");
        mockMvc.perform(get("/api/perfil").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datosMedicos").exists());
    }

    @Test
    void hu01_rechazaDatosInvalidosConMensajesPorCampo() throws Exception {
        Map<String, Object> body = registro("123", "frank@gmail.com");
        body.put("nombres", "");
        mockMvc.perform(post("/api/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.dni").exists())
                .andExpect(jsonPath("$.campos.correo").exists())
                .andExpect(jsonPath("$.campos.nombres").exists());
    }

    @Test
    void hu01_rechazaDniDuplicado() throws Exception {
        mockMvc.perform(post("/api/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(registro("70000001", "otro@tecsup.edu.pe"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje", containsString("DNI")));
    }

    @Test
    void hu02_loginCorrectoDevuelveTokenYRol() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("correo", "paciente@tecsup.edu.pe", "password", "123456"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(emptyString())))
                .andExpect(jsonPath("$.usuario.rol").value("PACIENTE"));
    }

    @Test
    void hu02_loginIncorrectoDevuelve401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("correo", "paciente@tecsup.edu.pe", "password", "malaclave"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void hu03_sinTokenNoSePuedeConsultarElPerfil() throws Exception {
        mockMvc.perform(get("/api/perfil"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void hu03_pacienteConsultaSusDatosPersonalesYMedicos() throws Exception {
        mockMvc.perform(get("/api/perfil").header("Authorization", login("paciente@tecsup.edu.pe")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datosPersonales.dni").value("70000001"))
                .andExpect(jsonPath("$.datosMedicos.alergias").value("Penicilina"));
    }

    @Test
    void hu04_actualizaDatosYQuedaEnLaAuditoria() throws Exception {
        String token = login("sofia.castro@tecsup.edu.pe");
        Map<String, Object> cambios = new HashMap<>();
        cambios.put("nombres", "Sofia Alejandra");
        cambios.put("apellidos", "Castro Diaz");
        cambios.put("telefono", "998877665");
        cambios.put("grupoSanguineo", "A+");
        cambios.put("alergias", "Mariscos");

        mockMvc.perform(put("/api/perfil").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(cambios)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datosPersonales.nombres").value("Sofia Alejandra"))
                .andExpect(jsonPath("$.datosMedicos.alergias").value("Mariscos"));

        mockMvc.perform(get("/api/auditoria/mia").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].operacion").value("MODIFICAR"))
                .andExpect(jsonPath("$[0].entidad").value("Usuario"))
                .andExpect(jsonPath("$[0].usuario").value("sofia.castro@tecsup.edu.pe"));
    }

    private String loginCon(String correo, String password) throws Exception {
        String json = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("correo", correo, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + leer(json).get("token").asText();
    }
}
