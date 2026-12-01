import { useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { INICIO_POR_ROL } from '../auth/roles'
import { Alerta, Campo } from '../components/ui'

/** Inicio de sesión seguro con el correo de la cuenta. */
export default function Login() {
  const { usuario, iniciarSesion } = useAuth()
  const navegar = useNavigate()
  const ubicacion = useLocation()
  const [form, setForm] = useState({ correo: '', password: '' })
  const [error, setError] = useState('')
  const [enviando, setEnviando] = useState(false)

  if (usuario) return <Navigate to={INICIO_POR_ROL[usuario.rol]} replace />

  const cambiar = (e) => setForm({ ...form, [e.target.name]: e.target.value })

  const enviar = async (e) => {
    e.preventDefault()
    setError('')
    setEnviando(true)
    try {
      const u = await iniciarSesion(form.correo, form.password)
      // P5: redirecciona segun el rol (o a la pagina que intento abrir)
      navegar(ubicacion.state?.desde || INICIO_POR_ROL[u.rol], { replace: true })
    } catch (err) {
      setError(err.message)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="centro">
      <div className="acceso">
        <section className="acceso-lado">
          <div>
            <h1>EssAid</h1>
            <p>Tu información médica centralizada: consulta tus datos, encuentra hospitales y gestiona tus citas en un solo lugar.</p>
            <ul>
              <li>Pacientes: datos médicos y citas</li>
              <li>Médicos: historial de pacientes</li>
              <li>Personal de salud: disponibilidad</li>
            </ul>
          </div>
        </section>

        <section className="acceso-form">
          <h2>Iniciar sesión</h2>
          <p className="sub">Ingresa con tu correo institucional de Tecsup.</p>

          <Alerta>{error}</Alerta>
          {ubicacion.state?.registrado && <Alerta tipo="ok">Cuenta creada. Ya puedes iniciar sesión.</Alerta>}

          <form onSubmit={enviar}>
            <Campo etiqueta="Correo">
              <input name="correo" type="email" value={form.correo} onChange={cambiar}
                     placeholder="nombre.apellido@tecsup.edu.pe" required autoFocus />
            </Campo>
            <Campo etiqueta="Contraseña">
              <input name="password" type="password" value={form.password} onChange={cambiar} required />
            </Campo>
            <button type="submit" disabled={enviando}>{enviando ? 'Ingresando...' : 'Ingresar'}</button>
          </form>

          <p>¿No tienes cuenta? <Link to="/registro">Regístrate como paciente</Link></p>
        </section>
      </div>
    </div>
  )
}
