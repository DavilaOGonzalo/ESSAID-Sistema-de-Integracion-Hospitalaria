package com.tecsup.essaid.model;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Bloque de horario disponible para un servicio con un medico.
 *
 * Relaciones (@ManyToOne):
 * - MUCHOS horarios pertenecen a UN servicio (servicio_id)
 * - MUCHOS horarios los atiende UN medico (medico_id)
 */
@Entity
@Table(name = "horarios",
        uniqueConstraints = @UniqueConstraint(columnNames = {"medico_id", "fecha", "hora_inicio"}))
public class Horario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "servicio_id", nullable = false)
    private Servicio servicio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medico_id", nullable = false)
    private Usuario medico;

    @Column(nullable = false)
    private LocalDate fecha;

    @Column(name = "hora_inicio", nullable = false)
    private LocalTime horaInicio;

    @Column(name = "hora_fin", nullable = false)
    private LocalTime horaFin;

    @Column(nullable = false)
    private boolean disponible = true;

    /**
     * Bloqueo optimista: si dos pacientes reservan el mismo horario al mismo tiempo,
     * Hibernate detecta el conflicto y solo uno lo consigue.
     */
    @Version
    private Long version;

    public Horario() {
    }

    public Horario(Servicio servicio, Usuario medico, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin) {
        this.servicio = servicio;
        this.medico = medico;
        this.fecha = fecha;
        this.horaInicio = horaInicio;
        this.horaFin = horaFin;
    }

    public Long getId() {
        return id;
    }

    public Servicio getServicio() {
        return servicio;
    }

    public Usuario getMedico() {
        return medico;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public LocalTime getHoraInicio() {
        return horaInicio;
    }

    public LocalTime getHoraFin() {
        return horaFin;
    }

    public boolean isDisponible() {
        return disponible;
    }

    public void setDisponible(boolean disponible) {
        this.disponible = disponible;
    }
}
