package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.Cita;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CitaRepository extends JpaRepository<Cita, Long> {

    @EntityGraph(attributePaths = {"horario", "horario.medico", "horario.servicio", "horario.servicio.hospital"})
    List<Cita> findByPacienteIdOrderByIdDesc(Long pacienteId);
}
