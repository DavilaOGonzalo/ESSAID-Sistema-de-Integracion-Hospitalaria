package com.tecsup.essaid.service;

import com.tecsup.essaid.dto.HorarioResponse;
import com.tecsup.essaid.exception.ReglaNegocioException;
import com.tecsup.essaid.model.Servicio;
import com.tecsup.essaid.repository.HorarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Service
public class HorarioService {

    private final HorarioRepository horarioRepository;
    private final ServicioService servicioService;

    public HorarioService(HorarioRepository horarioRepository, ServicioService servicioService) {
        this.horarioRepository = horarioRepository;
        this.servicioService = servicioService;
    }

    /**
     * HU-13 / CA-13: fechas y horarios libres del servicio seleccionado.
     * No se muestran horarios pasados ni de servicios que no estan disponibles.
     */
    @Transactional(readOnly = true)
    public List<HorarioResponse> disponibles(Long servicioId) {
        Servicio servicio = servicioService.buscar(servicioId);
        if (!servicio.isDisponible()) {
            throw new ReglaNegocioException("El servicio " + servicio.getNombre() + " no está disponible por ahora");
        }

        LocalDate hoy = LocalDate.now();
        LocalTime ahora = LocalTime.now();

        return horarioRepository
                .findByServicioIdAndDisponibleTrueAndFechaGreaterThanEqualOrderByFechaAscHoraInicioAsc(servicioId, hoy)
                .stream()
                .filter(h -> h.getFecha().isAfter(hoy) || h.getHoraInicio().isAfter(ahora))
                .map(HorarioResponse::de)
                .toList();
    }
}
