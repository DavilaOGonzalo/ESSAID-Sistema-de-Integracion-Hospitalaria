package com.tecsup.essaid.controller;

import com.tecsup.essaid.model.Auditoria;
import com.tecsup.essaid.security.UsuarioActual;
import com.tecsup.essaid.security.UsuarioPrincipal;
import com.tecsup.essaid.service.AuditoriaService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/auditoria")
public class AuditoriaController {

    private final AuditoriaService auditoriaService;

    public AuditoriaController(AuditoriaService auditoriaService) {
        this.auditoriaService = auditoriaService;
    }

    /** Bitacora completa (solo ADMINISTRADOR). Filtro opcional: ?entidad=Cita */
    @GetMapping
    public ResponseEntity<List<Auditoria>> listar(@RequestParam(required = false) String entidad) {
        return ResponseEntity.ok(auditoriaService.listar(entidad));
    }

    /** Operaciones realizadas por el usuario que inicio sesion. */
    @GetMapping("/mia")
    public ResponseEntity<List<Auditoria>> mia() {
        String correo = UsuarioActual.obtener().map(UsuarioPrincipal::getUsername).orElseThrow();
        return ResponseEntity.ok(auditoriaService.listarPorUsuario(correo));
    }
}
