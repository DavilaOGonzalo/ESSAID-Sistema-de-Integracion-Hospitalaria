package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.Atencion;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AtencionRepository extends JpaRepository<Atencion, Long> {

    /** @EntityGraph carga el medico en la misma consulta (evita el problema N+1). */
    @EntityGraph(attributePaths = {"medico"})
    List<Atencion> findByPacienteIdOrderByFechaDesc(Long pacienteId);
}
