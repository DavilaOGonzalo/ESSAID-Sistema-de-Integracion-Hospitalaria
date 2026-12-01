package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.HorarioResponse;
import com.tecsup.essaid.service.HorarioService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/horarios")
public class HorarioController {

    private final HorarioService horarioService;

    public HorarioController(HorarioService horarioService) {
        this.horarioService = horarioService;
    }

    /** HU-13: horarios disponibles de un servicio. GET /api/horarios?servicioId=1 */
    @GetMapping
    public ResponseEntity<List<HorarioResponse>> disponibles(@RequestParam Long servicioId) {
        return ResponseEntity.ok(horarioService.disponibles(servicioId));
    }
}
