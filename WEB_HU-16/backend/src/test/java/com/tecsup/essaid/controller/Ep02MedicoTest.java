package com.tecsup.essaid.controller;

import com.tecsup.essaid.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** EP-02: funciones del medico (HU-05 a HU-08) y control de acceso por rol. */
@SpringBootTest
@AutoConfigureMockMvc
class Ep02MedicoTest extends ApiTestBase {

    @Test
    void hu05_medicoBuscaPacientePorDni() throws Exception {
        mockMvc.perform(get("/api/pacientes/dni/70000001").header("Authorization", login("medico@tecsup.edu.pe")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombres").value("Juan"));
    }

    @Test
    void hu05_dniInexistenteDevuelve404() throws Exception {
        mockMvc.perform(get("/api/pacientes/dni/99999999").header("Authorization", login("medico@tecsup.edu.pe")))
                .andExpect(status().isNotFound());
    }

    @Test
    void hu05_unPacienteNoPuedeBuscarOtrosPacientes() throws Exception {
        mockMvc.perform(get("/api/pacientes/dni/70000002").header("Authorization", login("paciente@tecsup.edu.pe")))
                .andExpect(status().isForbidden());
    }

    @Test
    void hu06_hu07_medicoVeAntecedentesYAtencionesAnteriores() throws Exception {
        String token = login("medico@tecsup.edu.pe");
        long id = idPaciente(token, "70000001");

        mockMvc.perform(get("/api/pacientes/" + id + "/antecedentes").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alergias").value("Penicilina"))
                .andExpect(jsonPath("$.vacunas").exists());

        mockMvc.perform(get("/api/pacientes/" + id + "/atenciones").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", greaterThanOrEqualTo(2)));
    }

    @Test
    void hu08_medicoRegistraAtencionYQuedaAuditada() throws Exception {
        String token = login("medico@tecsup.edu.pe");
        long id = idPaciente(token, "70000002");

        mockMvc.perform(post("/api/atenciones").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "pacienteId", id,
                                "motivo", "Dolor de cabeza",
                                "diagnostico", "Cefalea tensional",
                                "tratamiento", "Paracetamol 500 mg"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.medico").value("Carlos Ramírez Soto"));

        mockMvc.perform(get("/api/auditoria").param("entidad", "Atencion")
                        .header("Authorization", login("admin@tecsup.edu.pe")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].operacion").value("REGISTRAR"))
                .andExpect(jsonPath("$[0].usuario").value("medico@tecsup.edu.pe"));
    }

    @Test
    void hu08_validaCamposObligatorios() throws Exception {
        mockMvc.perform(post("/api/atenciones").header("Authorization", login("medico@tecsup.edu.pe"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.pacienteId").exists())
                .andExpect(jsonPath("$.campos.diagnostico").exists());
    }

    @Test
    void auditoriaCompletaSoloParaAdministrador() throws Exception {
        mockMvc.perform(get("/api/auditoria").header("Authorization", login("medico@tecsup.edu.pe")))
                .andExpect(status().isForbidden());
    }

    private long idPaciente(String token, String dni) throws Exception {
        String json = mockMvc.perform(get("/api/pacientes/dni/" + dni).header("Authorization", token))
                .andReturn().getResponse().getContentAsString();
        return leer(json).get("id").asLong();
    }
}
