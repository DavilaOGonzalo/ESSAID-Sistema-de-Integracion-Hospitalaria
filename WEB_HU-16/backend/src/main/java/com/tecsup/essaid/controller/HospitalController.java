package com.tecsup.essaid.controller;

import com.tecsup.essaid.dto.HospitalResponse;
import com.tecsup.essaid.dto.ServicioResponse;
import com.tecsup.essaid.service.HospitalService;
import com.tecsup.essaid.service.ServicioService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/hospitales")
public class HospitalController {

    private final HospitalService hospitalService;
    private final ServicioService servicioService;

    public HospitalController(HospitalService hospitalService, ServicioService servicioService) {
        this.hospitalService = hospitalService;
        this.servicioService = servicioService;
    }

    /**
     * HU-09: hospitales registrados. GET /api/hospitales
     * HU-10: buscar por ubicacion. GET /api/hospitales?distrito=Santa Anita&ciudad=Lima&texto=
     */
    @GetMapping
    public ResponseEntity<List<HospitalResponse>> listar(@RequestParam(required = false) String distrito,
                                                         @RequestParam(required = false) String ciudad,
                                                         @RequestParam(required = false) String texto) {
        boolean sinFiltros = esVacio(distrito) && esVacio(ciudad) && esVacio(texto);
        return ResponseEntity.ok(sinFiltros
                ? hospitalService.listar()
                : hospitalService.buscar(distrito, ciudad, texto));
    }

    /** Distritos disponibles para el filtro. GET /api/hospitales/distritos */
    @GetMapping("/distritos")
    public ResponseEntity<List<String>> distritos() {
        return ResponseEntity.ok(hospitalService.distritos());
    }

    /** HU-11: servicios de un hospital. GET /api/hospitales/{id}/servicios */
    @GetMapping("/{id}/servicios")
    public ResponseEntity<List<ServicioResponse>> servicios(@PathVariable Long id) {
        return ResponseEntity.ok(servicioService.listarPorHospital(id));
    }

    private boolean esVacio(String valor) {
        return valor == null || valor.isBlank();
    }
}
