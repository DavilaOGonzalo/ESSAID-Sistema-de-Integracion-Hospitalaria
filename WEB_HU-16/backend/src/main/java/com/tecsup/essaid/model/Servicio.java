package com.tecsup.essaid.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Servicio medico que ofrece un hospital (ej: Cardiologia, Pediatria).
 *
 * Relaciones:
 * - MUCHOS servicios pertenecen a UN hospital (@ManyToOne -> hospital_id)
 * - MUCHOS servicios son atendidos por MUCHOS medicos (@ManyToMany -> tabla intermedia servicio_medico)
 */
@Entity
@Table(name = "servicios")
public class Servicio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 80)
    private String nombre;

    @Column(length = 255)
    private String descripcion;

    /** HU-12: el personal de salud la actualiza segun la disponibilidad real. */
    @Column(nullable = false)
    private boolean disponible = true;

    private LocalDateTime disponibilidadActualizada;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hospital_id", nullable = false)
    private Hospital hospital;

    @ManyToMany
    @JoinTable(
            name = "servicio_medico",
            joinColumns = @JoinColumn(name = "servicio_id"),
            inverseJoinColumns = @JoinColumn(name = "medico_id"))
    private Set<Usuario> medicos = new HashSet<>();

    public Servicio() {
    }

    public Servicio(String nombre, String descripcion) {
        this.nombre = nombre;
        this.descripcion = descripcion;
    }

    public Long getId() {
        return id;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }

    public boolean isDisponible() {
        return disponible;
    }

    public void setDisponible(boolean disponible) {
        this.disponible = disponible;
        this.disponibilidadActualizada = LocalDateTime.now();
    }

    public LocalDateTime getDisponibilidadActualizada() {
        return disponibilidadActualizada;
    }

    public Hospital getHospital() {
        return hospital;
    }

    public void setHospital(Hospital hospital) {
        this.hospital = hospital;
    }

    public Set<Usuario> getMedicos() {
        return medicos;
    }
}
