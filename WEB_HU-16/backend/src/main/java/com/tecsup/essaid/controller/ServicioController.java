package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.DisponibilidadRequest;
import com.tecsup.essaid.dto.ServicioResponse;
import com.tecsup.essaid.service.ServicioService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/servicios")
public class ServicioController {

    private final ServicioService servicioService;

    public ServicioController(ServicioService servicioService) {
        this.servicioService = servicioService;
    }

    /** Detalle de un servicio. GET /api/servicios/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<ServicioResponse> obtener(@PathVariable Long id) {
        return ResponseEntity.ok(servicioService.obtener(id));
    }

    /**
     * HU-12: actualizar disponibilidad. PATCH /api/servicios/{id}/disponibilidad
     * Solo PERSONAL_SALUD o ADMINISTRADOR (validado en SecurityConfig).
     */
    @PatchMapping("/{id}/disponibilidad")
    public ResponseEntity<ServicioResponse> disponibilidad(@PathVariable Long id,
                                                           @Valid @RequestBody DisponibilidadRequest req) {
        return ResponseEntity.ok(servicioService.actualizarDisponibilidad(id, req.disponible()));
    }
}
