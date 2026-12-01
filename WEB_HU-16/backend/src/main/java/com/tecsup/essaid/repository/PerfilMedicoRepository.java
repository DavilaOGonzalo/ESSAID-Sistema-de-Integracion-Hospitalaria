package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.PerfilMedico;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PerfilMedicoRepository extends JpaRepository<PerfilMedico, Long> {

    Optional<PerfilMedico> findByUsuarioId(Long usuarioId);
}
