package com.tecsup.essaid.service;

import com.tecsup.essaid.audit.Auditable;
import com.tecsup.essaid.audit.Operacion;
import com.tecsup.essaid.dto.ServicioResponse;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.model.Servicio;
import com.tecsup.essaid.repository.HospitalRepository;
import com.tecsup.essaid.repository.ServicioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ServicioService {

    private final ServicioRepository servicioRepository;
    private final HospitalRepository hospitalRepository;

    public ServicioService(ServicioRepository servicioRepository, HospitalRepository hospitalRepository) {
        this.servicioRepository = servicioRepository;
        this.hospitalRepository = hospitalRepository;
    }

    /** HU-11 / CA-11: servicios del hospital seleccionado (con sus medicos - ManyToMany). */
    @Transactional(readOnly = true)
    public List<ServicioResponse> listarPorHospital(Long hospitalId) {
        if (!hospitalRepository.existsById(hospitalId)) {
            throw new RecursoNoEncontradoException("Hospital no encontrado");
        }
        return servicioRepository.findByHospitalIdOrderByNombreAsc(hospitalId)
                .stream()
                .map(ServicioResponse::de)
                .toList();
    }

    @Transactional(readOnly = true)
    public ServicioResponse obtener(Long id) {
        return ServicioResponse.de(buscar(id));
    }

    /**
     * HU-12 / CA-12: el personal de salud autorizado actualiza la disponibilidad
     * y el cambio queda registrado (auditoria MODIFICAR sobre Servicio).
     */
    @Transactional
    @Auditable(operacion = Operacion.MODIFICAR, entidad = "Servicio", detalle = "Cambio de disponibilidad")
    public ServicioResponse actualizarDisponibilidad(Long id, boolean disponible) {
        Servicio servicio = buscar(id);
        servicio.setDisponible(disponible);
        return ServicioResponse.de(servicioRepository.save(servicio));
    }

    Servicio buscar(Long id) {
        return servicioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Servicio no encontrado"));
    }
}
