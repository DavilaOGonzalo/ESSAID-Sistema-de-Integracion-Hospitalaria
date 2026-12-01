package com.tecsup.essaid.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.tecsup.essaid.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** EP-03 (HU-09 a HU-12) y EP-04 (HU-13 a HU-16). */
@SpringBootTest
@AutoConfigureMockMvc
class Ep03Ep04HospitalCitaTest extends ApiTestBase {

    @Test
    void hu09_listaHospitalesRegistrados() throws Exception {
        mockMvc.perform(get("/api/hospitales").header("Authorization", login("paciente@tecsup.edu.pe")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].nombre").exists())
                .andExpect(jsonPath("$[0].distrito").exists());
    }

    @Test
    void hu10_filtraHospitalesPorUbicacion() throws Exception {
        mockMvc.perform(get("/api/hospitales").param("ciudad", "arequipa")
                        .header("Authorization", login("paciente@tecsup.edu.pe")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ciudad").value("Arequipa"));
    }

    @Test
    void hu11_muestraServiciosDelHospitalConSusMedicos() throws Exception {
        String token = login("paciente@tecsup.edu.pe");
        long hospitalId = hospital(token, "Hospital Central EssAid").get("id").asLong();

        mockMvc.perform(get("/api/hospitales/" + hospitalId + "/servicios").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].medicos", everyItem(not(empty()))));
    }

    @Test
    void hu12_personalDeSaludActualizaDisponibilidad_pacienteNoPuede() throws Exception {
        String tokenPaciente = login("paciente@tecsup.edu.pe");
        long servicioId = servicio(tokenPaciente, "Policlínico Vida Sana", "Medicina General").get("id").asLong();
        String url = "/api/servicios/" + servicioId + "/disponibilidad";

        mockMvc.perform(patch(url).header("Authorization", tokenPaciente)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"disponible\":false}"))
                .andExpect(status().isForbidden());

        String tokenPersonal = login("personal@tecsup.edu.pe");
        mockMvc.perform(patch(url).header("Authorization", tokenPersonal)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"disponible\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disponible").value(false));

        // HU-13: un servicio no disponible no muestra horarios
        mockMvc.perform(get("/api/horarios").param("servicioId", String.valueOf(servicioId))
                        .header("Authorization", tokenPaciente))
                .andExpect(status().isConflict());

        mockMvc.perform(patch(url).header("Authorization", tokenPersonal)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"disponible\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void hu13_a_hu16_flujoCompletoDeCita() throws Exception {
        String token = login("paciente@tecsup.edu.pe");
        long servicioId = servicio(token, "Hospital Central EssAid", "Cardiología").get("id").asLong();

        // HU-13: horarios disponibles
        String horariosJson = mockMvc.perform(get("/api/horarios").param("servicioId", String.valueOf(servicioId))
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", greaterThan(0)))
                .andReturn().getResponse().getContentAsString();
        long horarioId = leer(horariosJson).get(0).get("id").asLong();

        // HU-14: solicitar cita
        String citaJson = mockMvc.perform(post("/api/citas").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("horarioId", horarioId, "motivo", "Control"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("PROGRAMADA"))
                .andExpect(jsonPath("$.servicio").value("Cardiología"))
                .andReturn().getResponse().getContentAsString();
        long citaId = leer(citaJson).get("id").asLong();

        // el mismo horario ya no se puede reservar
        mockMvc.perform(post("/api/citas").header("Authorization", login("sofia.castro@tecsup.edu.pe"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("horarioId", horarioId))))
                .andExpect(status().isConflict());

        // HU-15: aparece en mis citas vigentes
        mockMvc.perform(get("/api/citas").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem((int) citaId)));

        // HU-16: otro paciente no puede cancelarla
        mockMvc.perform(patch("/api/citas/" + citaId + "/cancelar")
                        .header("Authorization", login("sofia.castro@tecsup.edu.pe")))
                .andExpect(status().isNotFound());

        // HU-16: el dueno la cancela
        mockMvc.perform(patch("/api/citas/" + citaId + "/cancelar").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"));

        // no se puede cancelar dos veces
        mockMvc.perform(patch("/api/citas/" + citaId + "/cancelar").header("Authorization", token))
                .andExpect(status().isConflict());

        // ya no aparece en vigentes, pero si en el historial
        mockMvc.perform(get("/api/citas").header("Authorization", token))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) citaId))));
        mockMvc.perform(get("/api/citas").param("vigentes", "false").header("Authorization", token))
                .andExpect(jsonPath("$[*].id", hasItem((int) citaId)));

        // auditoria: REGISTRAR y CANCELAR sobre Cita
        mockMvc.perform(get("/api/auditoria").param("entidad", "Cita")
                        .header("Authorization", login("admin@tecsup.edu.pe")))
                .andExpect(jsonPath("$[*].operacion", hasItems("REGISTRAR", "CANCELAR")))
                .andExpect(jsonPath("$[*].entidadId", hasItem((int) citaId)));
    }

    @Test
    void citasSoloParaPacientes() throws Exception {
        mockMvc.perform(get("/api/citas").header("Authorization", login("medico@tecsup.edu.pe")))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------- helpers

    private JsonNode hospital(String token, String nombre) throws Exception {
        String json = mockMvc.perform(get("/api/hospitales").header("Authorization", token))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode h : leer(json)) {
            if (h.get("nombre").asText().equals(nombre)) {
                return h;
            }
        }
        throw new AssertionError("No existe el hospital " + nombre);
    }

    private JsonNode servicio(String token, String hospital, String servicio) throws Exception {
        long hospitalId = hospital(token, hospital).get("id").asLong();
        String json = mockMvc.perform(get("/api/hospitales/" + hospitalId + "/servicios").header("Authorization", token))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode s : leer(json)) {
            if (s.get("nombre").asText().equals(servicio)) {
                return s;
            }
        }
        throw new AssertionError("No existe el servicio " + servicio);
    }
}
