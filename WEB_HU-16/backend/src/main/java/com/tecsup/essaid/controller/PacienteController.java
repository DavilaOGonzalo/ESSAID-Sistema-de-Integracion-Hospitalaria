package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.AtencionResponse;
import com.tecsup.essaid.dto.PerfilMedicoResponse;
import com.tecsup.essaid.dto.UsuarioResponse;
import com.tecsup.essaid.service.AtencionService;
import com.tecsup.essaid.service.PacienteService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** EP-02: endpoints del medico (protegidos con hasRole("MEDICO") en SecurityConfig). */
@RestController
@RequestMapping("/api/pacientes")
public class PacienteController {

    private final PacienteService pacienteService;
    private final AtencionService atencionService;

    public PacienteController(PacienteService pacienteService, AtencionService atencionService) {
        this.pacienteService = pacienteService;
        this.atencionService = atencionService;
    }

    /** HU-05: buscar paciente por DNI. GET /api/pacientes/dni/{dni} */
    @GetMapping("/dni/{dni}")
    public ResponseEntity<UsuarioResponse> buscarPorDni(@PathVariable String dni) {
        return ResponseEntity.ok(pacienteService.buscarPorDni(dni));
    }

    /** HU-06: antecedentes medicos del paciente. GET /api/pacientes/{id}/antecedentes */
    @GetMapping("/{id}/antecedentes")
    public ResponseEntity<PerfilMedicoResponse> antecedentes(@PathVariable Long id) {
        return ResponseEntity.ok(pacienteService.antecedentes(id));
    }

    /** HU-07: atenciones anteriores del paciente. GET /api/pacientes/{id}/atenciones */
    @GetMapping("/{id}/atenciones")
    public ResponseEntity<List<AtencionResponse>> atenciones(@PathVariable Long id) {
        return ResponseEntity.ok(atencionService.historial(id));
    }
}
