package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.Hospital;

/** CA-09: datos principales del hospital. */
public record HospitalResponse(
        Long id,
        String nombre,
        String direccion,
        String distrito,
        String ciudad,
        String telefono,
        int totalServicios
) {
    public static HospitalResponse de(Hospital h) {
        return new HospitalResponse(h.getId(), h.getNombre(), h.getDireccion(), h.getDistrito(),
                h.getCiudad(), h.getTelefono(), h.getServicios().size());
    }
}
