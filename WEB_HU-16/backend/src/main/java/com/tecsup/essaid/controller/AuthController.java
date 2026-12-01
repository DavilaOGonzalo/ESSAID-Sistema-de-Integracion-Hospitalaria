package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.LoginRequest;
import com.tecsup.essaid.dto.LoginResponse;
import com.tecsup.essaid.dto.RegistroRequest;
import com.tecsup.essaid.dto.UsuarioResponse;
import com.tecsup.essaid.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** HU-01: registro de paciente. POST /api/auth/registro */
    @PostMapping("/registro")
    public ResponseEntity<UsuarioResponse> registrar(@Valid @RequestBody RegistroRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registrarPaciente(req));
    }

    /** HU-02: inicio de sesion seguro. POST /api/auth/login -> devuelve el token JWT */
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest req) {
        return ResponseEntity.ok(authService.login(req));
    }
}
