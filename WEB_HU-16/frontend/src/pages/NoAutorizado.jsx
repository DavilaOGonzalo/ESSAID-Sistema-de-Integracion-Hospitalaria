import { Link } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { INICIO_POR_ROL } from '../auth/roles'

export default function NoAutorizado() {
  const { usuario } = useAuth()
  return (
    <div className="centro">
      <div className="tarjeta tarjeta-chica">
        <h1>Acceso no autorizado</h1>
        <p>Tu rol no tiene permiso para ver esta sección.</p>
        <Link className="btn" to={usuario ? INICIO_POR_ROL[usuario.rol] : '/login'}>Volver al inicio</Link>
      </div>
    </div>
  )
}
