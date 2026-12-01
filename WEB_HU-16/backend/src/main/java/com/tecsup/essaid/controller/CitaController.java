package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.CitaRequest;
import com.tecsup.essaid.dto.CitaResponse;
import com.tecsup.essaid.security.UsuarioActual;
import com.tecsup.essaid.service.CitaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** EP-04: citas del paciente (solo rol PACIENTE, validado en SecurityConfig). */
@RestController
@RequestMapping("/api/citas")
public class CitaController {

    private final CitaService citaService;

    public CitaController(CitaService citaService) {
        this.citaService = citaService;
    }

    /** HU-14: solicitar cita. POST /api/citas */
    @PostMapping
    public ResponseEntity<CitaResponse> solicitar(@Valid @RequestBody CitaRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(citaService.solicitar(UsuarioActual.id(), req));
    }

    /**
     * HU-15: mis citas programadas. GET /api/citas
     * Historial completo: GET /api/citas?vigentes=false
     */
    @GetMapping
    public ResponseEntity<List<CitaResponse>> misCitas(@RequestParam(defaultValue = "true") boolean vigentes) {
        return ResponseEntity.ok(citaService.misCitas(UsuarioActual.id(), vigentes));
    }

    /** HU-16: cancelar una cita. PATCH /api/citas/{id}/cancelar */
    @PatchMapping("/{id}/cancelar")
    public ResponseEntity<CitaResponse> cancelar(@PathVariable Long id) {
        return ResponseEntity.ok(citaService.cancelar(UsuarioActual.id(), id));
    }
}
