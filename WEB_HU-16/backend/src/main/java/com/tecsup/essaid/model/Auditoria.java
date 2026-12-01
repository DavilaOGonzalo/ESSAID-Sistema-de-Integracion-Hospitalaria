package com.tecsup.essaid.model;

import com.tecsup.essaid.audit.Operacion;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Registro de la bitacora de auditoria.
 * Guarda: quien hizo la operacion, cuando, que operacion, sobre que entidad y que registro.
 */
@Entity
@Table(name = "auditoria")
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Correo del usuario que realizo la operacion. */
    @Column(nullable = false, length = 120)
    private String usuario;

    @Column(length = 30)
    private String rol;

    @Column(nullable = false)
    private LocalDateTime fechaHora;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Operacion operacion;

    @Column(nullable = false, length = 50)
    private String entidad;

    private Long entidadId;

    @Column(length = 255)
    private String detalle;

    public Auditoria() {
    }

    public Auditoria(String usuario, String rol, Operacion operacion,
                     String entidad, Long entidadId, String detalle) {
        this.usuario = usuario;
        this.rol = rol;
        this.operacion = operacion;
        this.entidad = entidad;
        this.entidadId = entidadId;
        this.detalle = detalle;
        this.fechaHora = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getUsuario() {
        return usuario;
    }

    public String getRol() {
        return rol;
    }

    public LocalDateTime getFechaHora() {
        return fechaHora;
    }

    public Operacion getOperacion() {
        return operacion;
    }

    public String getEntidad() {
        return entidad;
    }

    public Long getEntidadId() {
        return entidadId;
    }

    public String getDetalle() {
        return detalle;
    }
}
