package com.tecsup.essaid.security;

import com.tecsup.essaid.model.Usuario;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Adaptador entre nuestro Usuario y lo que Spring Security entiende (UserDetails).
 * El rol se expone como autoridad "ROLE_<NOMBRE>" para poder usar hasRole("MEDICO").
 */
public class UsuarioPrincipal implements UserDetails {

    private final Long id;
    private final String correo;
    private final String password;
    private final String rol;
    private final boolean activo;

    public UsuarioPrincipal(Usuario usuario) {
        this.id = usuario.getId();
        this.correo = usuario.getCorreo();
        this.password = usuario.getPassword();
        this.rol = usuario.getRol().getNombre();
        this.activo = usuario.isActivo() && usuario.getRol().isActivo();
    }

    public Long getId() {
        return id;
    }

    public String getRol() {
        return rol;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + rol));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return correo;
    }

    @Override
    public boolean isEnabled() {
        return activo;
    }
}
