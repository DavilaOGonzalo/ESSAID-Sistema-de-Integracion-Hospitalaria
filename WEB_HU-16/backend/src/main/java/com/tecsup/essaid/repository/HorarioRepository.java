package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.Horario;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface HorarioRepository extends JpaRepository<Horario, Long> {

    /** HU-13: horarios libres de un servicio desde una fecha, ordenados por fecha y hora. */
    @EntityGraph(attributePaths = {"medico", "servicio", "servicio.hospital"})
    List<Horario> findByServicioIdAndDisponibleTrueAndFechaGreaterThanEqualOrderByFechaAscHoraInicioAsc(
            Long servicioId, LocalDate desde);

    boolean existsByFechaGreaterThanEqual(LocalDate fecha);
}
