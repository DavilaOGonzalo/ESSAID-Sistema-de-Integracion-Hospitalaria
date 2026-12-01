package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.Servicio;
import com.tecsup.essaid.model.Usuario;

import java.time.LocalDateTime;
import java.util.List;

/** CA-11: servicios registrados del hospital seleccionado. */
public record ServicioResponse(
        Long id,
        String nombre,
        String descripcion,
        boolean disponible,
        LocalDateTime disponibilidadActualizada,
        Long hospitalId,
        String hospital,
        List<String> medicos
) {
    public static ServicioResponse de(Servicio s) {
        List<String> medicos = s.getMedicos().stream()
                .map(Usuario::getNombreCompleto)
                .sorted()
                .toList();
        return new ServicioResponse(s.getId(), s.getNombre(), s.getDescripcion(), s.isDisponible(),
                s.getDisponibilidadActualizada(), s.getHospital().getId(), s.getHospital().getNombre(), medicos);
    }
}
