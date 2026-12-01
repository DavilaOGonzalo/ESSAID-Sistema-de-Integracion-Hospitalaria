package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.Auditoria;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditoriaRepository extends JpaRepository<Auditoria, Long> {

    List<Auditoria> findAllByOrderByFechaHoraDescIdDesc();

    List<Auditoria> findByEntidadOrderByFechaHoraDescIdDesc(String entidad);

    List<Auditoria> findByUsuarioOrderByFechaHoraDescIdDesc(String usuario);
}
