package com.tecsup.essaid.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Informacion medica del paciente (antecedentes).
 *
 * Relacion: UN usuario tiene UN perfil medico (@OneToOne).
 * La clave foranea "usuario_id" es UNIQUE, asi no puede haber dos perfiles para el mismo paciente.
 */
@Entity
@Table(name = "perfiles_medicos")
public class PerfilMedico {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false, unique = true)
    private Usuario usuario;

    @Column(length = 5)
    private String grupoSanguineo;

    @Column(length = 500)
    private String alergias;

    @Column(length = 500)
    private String cirugias;

    @Column(length = 500)
    private String hospitalizaciones;

    @Column(length = 500)
    private String medicamentosActuales;

    @Column(length = 500)
    private String antecedentesFamiliares;

    @Column(length = 500)
    private String vacunas;

    private LocalDateTime ultimaActualizacion;

    @PrePersist
    @PreUpdate
    void alGuardar() {
        this.ultimaActualizacion = LocalDateTime.now();
    }

    public PerfilMedico() {
    }

    public PerfilMedico(Usuario usuario) {
        this.usuario = usuario;
    }

    public Long getId() {
        return id;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
    }

    public String getGrupoSanguineo() {
        return grupoSanguineo;
    }

    public void setGrupoSanguineo(String grupoSanguineo) {
        this.grupoSanguineo = grupoSanguineo;
    }

    public String getAlergias() {
        return alergias;
    }

    public void setAlergias(String alergias) {
        this.alergias = alergias;
    }

    public String getCirugias() {
        return cirugias;
    }

    public void setCirugias(String cirugias) {
        this.cirugias = cirugias;
    }

    public String getHospitalizaciones() {
        return hospitalizaciones;
    }

    public void setHospitalizaciones(String hospitalizaciones) {
        this.hospitalizaciones = hospitalizaciones;
    }

    public String getMedicamentosActuales() {
        return medicamentosActuales;
    }

    public void setMedicamentosActuales(String medicamentosActuales) {
        this.medicamentosActuales = medicamentosActuales;
    }

    public String getAntecedentesFamiliares() {
        return antecedentesFamiliares;
    }

    public void setAntecedentesFamiliares(String antecedentesFamiliares) {
        this.antecedentesFamiliares = antecedentesFamiliares;
    }

    public String getVacunas() {
        return vacunas;
    }

    public void setVacunas(String vacunas) {
        this.vacunas = vacunas;
    }

    public LocalDateTime getUltimaActualizacion() {
        return ultimaActualizacion;
    }
}
