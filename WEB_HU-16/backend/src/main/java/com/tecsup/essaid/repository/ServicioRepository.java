package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.Servicio;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServicioRepository extends JpaRepository<Servicio, Long> {

    @EntityGraph(attributePaths = {"medicos", "hospital"})
    List<Servicio> findByHospitalIdOrderByNombreAsc(Long hospitalId);
}
