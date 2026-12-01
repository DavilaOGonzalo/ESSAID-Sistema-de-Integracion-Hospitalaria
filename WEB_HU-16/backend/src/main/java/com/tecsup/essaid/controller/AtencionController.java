package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.AtencionRequest;
import com.tecsup.essaid.dto.AtencionResponse;
import com.tecsup.essaid.security.UsuarioActual;
import com.tecsup.essaid.service.AtencionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/atenciones")
public class AtencionController {

    private final AtencionService atencionService;

    public AtencionController(AtencionService atencionService) {
        this.atencionService = atencionService;
    }

    /** HU-08: registrar nueva atencion. POST /api/atenciones (solo MEDICO) */
    @PostMapping
    public ResponseEntity<AtencionResponse> registrar(@Valid @RequestBody AtencionRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(atencionService.registrar(UsuarioActual.id(), req));
    }
}
