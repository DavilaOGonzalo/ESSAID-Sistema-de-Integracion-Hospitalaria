package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.PerfilMedico;

import java.time.LocalDateTime;

/** Antecedentes medicos ordenados (CA-06: alergias, cirugias, hospitalizaciones, etc.). */
public record PerfilMedicoResponse(
        Long id,
        String grupoSanguineo,
        String alergias,
        String cirugias,
        String hospitalizaciones,
        String medicamentosActuales,
        String antecedentesFamiliares,
        String vacunas,
        LocalDateTime ultimaActualizacion
) {
    public static PerfilMedicoResponse de(PerfilMedico p) {
        if (p == null) {
            return null;
        }
        return new PerfilMedicoResponse(p.getId(), p.getGrupoSanguineo(), p.getAlergias(), p.getCirugias(),
                p.getHospitalizaciones(), p.getMedicamentosActuales(), p.getAntecedentesFamiliares(),
                p.getVacunas(), p.getUltimaActualizacion());
    }
}
