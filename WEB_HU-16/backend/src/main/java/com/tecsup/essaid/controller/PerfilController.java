package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.ActualizarPerfilRequest;
import com.tecsup.essaid.dto.MiPerfilResponse;
import com.tecsup.essaid.security.UsuarioActual;
import com.tecsup.essaid.service.PerfilService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/perfil")
public class PerfilController {

    private final PerfilService perfilService;

    public PerfilController(PerfilService perfilService) {
        this.perfilService = perfilService;
    }

    /** HU-03: consultar mis datos personales y medicos. GET /api/perfil */
    @GetMapping
    public ResponseEntity<MiPerfilResponse> miPerfil() {
        return ResponseEntity.ok(perfilService.obtener(UsuarioActual.id()));
    }

    /** HU-04: actualizar mis datos. PUT /api/perfil */
    @PutMapping
    public ResponseEntity<MiPerfilResponse> actualizar(@Valid @RequestBody ActualizarPerfilRequest req) {
        return ResponseEntity.ok(perfilService.actualizar(UsuarioActual.id(), req));
    }
}
