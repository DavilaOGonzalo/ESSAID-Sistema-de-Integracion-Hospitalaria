package com.tecsup.essaid.model;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Hospital o establecimiento de salud.
 *
 * Relacion: UN hospital ofrece MUCHOS servicios (@OneToMany).
 */
@Entity
@Table(name = "hospitales")
public class Hospital {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nombre;

    @Column(nullable = false, length = 200)
    private String direccion;

    @Column(nullable = false, length = 60)
    private String distrito;

    @Column(nullable = false, length = 60)
    private String ciudad;

    @Column(length = 15)
    private String telefono;

    @Column(nullable = false)
    private boolean activo = true;

    @OneToMany(mappedBy = "hospital", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("nombre ASC")
    private List<Servicio> servicios = new ArrayList<>();

    public Hospital() {
    }

    public Hospital(String nombre, String direccion, String distrito, String ciudad, String telefono) {
        this.nombre = nombre;
        this.direccion = direccion;
        this.distrito = distrito;
        this.ciudad = ciudad;
        this.telefono = telefono;
    }

    /** Mantiene sincronizados los dos lados de la relacion. */
    public void agregarServicio(Servicio servicio) {
        servicios.add(servicio);
        servicio.setHospital(this);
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

    public String getDireccion() {
        return direccion;
    }

    public void setDireccion(String direccion) {
        this.direccion = direccion;
    }

    public String getDistrito() {
        return distrito;
    }

    public void setDistrito(String distrito) {
        this.distrito = distrito;
    }

    public String getCiudad() {
        return ciudad;
    }

    public void setCiudad(String ciudad) {
        this.ciudad = ciudad;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    public List<Servicio> getServicios() {
        return servicios;
    }
}
