import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { NOMBRE_ROL, menuDe } from '../auth/roles'

export default function Layout() {
  const { usuario, cerrarSesion } = useAuth()
  const navegar = useNavigate()

  const salir = () => {
    cerrarSesion()
    navegar('/login')
  }

  return (
    <div className="app">
      <aside className="sidebar">
        <div className="marca">
          <img className="marca-logo" src="/favicon.svg" alt="" aria-hidden="true" />
          <div>
            <strong>EssAid</strong>
            <small>Atención médica centralizada</small>
          </div>
        </div>

        <nav className="menu">
          {menuDe(usuario.rol).map((item) => (
            <NavLink key={item.ruta} to={item.ruta} className={({ isActive }) => (isActive ? 'activo' : '')}>
              {item.texto}
            </NavLink>
          ))}
        </nav>

        <div className="sesion">
          <div className="avatar">{usuario.nombres?.[0]}{usuario.apellidos?.[0]}</div>
          <div className="sesion-datos">
            <strong>{usuario.nombres} {usuario.apellidos?.split(' ')[0]}</strong>
            <span className="chip">{NOMBRE_ROL[usuario.rol] || usuario.rol}</span>
          </div>
          <button className="btn-link" onClick={salir}>Salir</button>
        </div>
      </aside>

      <main className="contenido">
        <Outlet />
      </main>
    </div>
  )
}
