package com.tecsup.essaid.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Cita medica solicitada por un paciente.
 *
 * Relaciones (@ManyToOne):
 * - MUCHAS citas pertenecen a UN paciente (paciente_id)
 * - MUCHAS citas pueden usar UN horario (horario_id), pero solo una a la vez estara PROGRAMADA;
 *   si se cancela, el horario vuelve a quedar libre para otra persona.
 */
@Entity
@Table(name = "citas")
public class Cita {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paciente_id", nullable = false)
    private Usuario paciente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horario_id", nullable = false)
    private Horario horario;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoCita estado = EstadoCita.PROGRAMADA;

    @Column(length = 255)
    private String motivo;

    @Column(nullable = false, updatable = false)
    private LocalDateTime fechaSolicitud;

    private LocalDateTime fechaCancelacion;

    @PrePersist
    void alCrear() {
        this.fechaSolicitud = LocalDateTime.now();
    }

    public void cancelar() {
        this.estado = EstadoCita.CANCELADA;
        this.fechaCancelacion = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Usuario getPaciente() {
        return paciente;
    }

    public void setPaciente(Usuario paciente) {
        this.paciente = paciente;
    }

    public Horario getHorario() {
        return horario;
    }

    public void setHorario(Horario horario) {
        this.horario = horario;
    }

    public EstadoCita getEstado() {
        return estado;
    }

    public String getMotivo() {
        return motivo;
    }

    public void setMotivo(String motivo) {
        this.motivo = motivo;
    }

    public LocalDateTime getFechaSolicitud() {
        return fechaSolicitud;
    }

    public LocalDateTime getFechaCancelacion() {
        return fechaCancelacion;
    }
}
