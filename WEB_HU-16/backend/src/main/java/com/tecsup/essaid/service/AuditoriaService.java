package com.tecsup.essaid.service;

import com.tecsup.essaid.audit.Operacion;
import com.tecsup.essaid.model.Auditoria;
import com.tecsup.essaid.repository.AuditoriaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AuditoriaService {

    private final AuditoriaRepository auditoriaRepository;

    public AuditoriaService(AuditoriaRepository auditoriaRepository) {
        this.auditoriaRepository = auditoriaRepository;
    }

    /** REQUIRES_NEW: la auditoria se guarda en su propia transaccion. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrar(String usuario, String rol, Operacion operacion,
                          String entidad, Long entidadId, String detalle) {
        auditoriaRepository.save(new Auditoria(usuario, rol, operacion, entidad, entidadId, detalle));
    }

    @Transactional(readOnly = true)
    public List<Auditoria> listar(String entidad) {
        if (entidad == null || entidad.isBlank()) {
            return auditoriaRepository.findAllByOrderByFechaHoraDescIdDesc();
        }
        return auditoriaRepository.findByEntidadOrderByFechaHoraDescIdDesc(entidad);
    }

    @Transactional(readOnly = true)
    public List<Auditoria> listarPorUsuario(String correo) {
        return auditoriaRepository.findByUsuarioOrderByFechaHoraDescIdDesc(correo);
    }
}
