import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../api'
import { Alerta, Campo } from '../components/ui'

const VACIO = { nombres: '', apellidos: '', dni: '', verificador: '', correo: '', password: '', confirmar: '', telefono: '', fechaNacimiento: '', terminos: false, datos: false }

/** Registro seguro de pacientes en EssAid. */
export default function Registro() {
  const navegar = useNavigate()
  const [form, setForm] = useState(VACIO)
  const [errores, setErrores] = useState({})
  const [error, setError] = useState('')
  const [enviando, setEnviando] = useState(false)

  const cambiar = (e) => setForm({ ...form, [e.target.name]: e.target.type === 'checkbox' ? e.target.checked : e.target.value })

  const enviar = async (e) => {
    e.preventDefault()
    setError('')
    setErrores({})
    if (form.password !== form.confirmar) {
      setErrores({ confirmar: 'Las contraseñas no coinciden' })
      return
    }
    setEnviando(true)
    try {
      await api.post('/api/auth/registro', form)
      navegar('/login', { state: { registrado: true } })
    } catch (err) {
      setError(err.message)
      setErrores(err.campos)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="centro">
      <div className="tarjeta" style={{ maxWidth: 640, width: '100%' }}>
        <h1>Crear cuenta de paciente</h1>
        <p className="sub" style={{ color: 'var(--texto-suave)' }}>Ingresa tus datos personales para acceder a EssAid.</p>

        <Alerta>{error}</Alerta>

        <form onSubmit={enviar} noValidate>
          <div className="fila">
            <Campo etiqueta="Nombres" error={errores.nombres}>
              <input name="nombres" value={form.nombres} onChange={cambiar} required />
            </Campo>
            <Campo etiqueta="Apellidos" error={errores.apellidos}>
              <input name="apellidos" value={form.apellidos} onChange={cambiar} required />
            </Campo>
          </div>
          <div className="fila">
            <Campo etiqueta="DNI" error={errores.dni}>
              <input name="dni" value={form.dni} onChange={cambiar} maxLength={8} inputMode="numeric" required />
            </Campo>
            <Campo etiqueta="Carácter verificador del DNI" error={errores.verificador}>
              <input name="verificador" value={form.verificador} onChange={cambiar} maxLength={1} required />
            </Campo>
            <Campo etiqueta="Teléfono" error={errores.telefono}>
              <input name="telefono" value={form.telefono} onChange={cambiar} maxLength={20} inputMode="tel" required />
            </Campo>
          </div>
          <Campo etiqueta="Correo" error={errores.correo}>
            <input name="correo" type="email" value={form.correo} onChange={cambiar}
                   placeholder="usuario@gmail.com" required />
          </Campo>
          <Campo etiqueta="Fecha de nacimiento" error={errores.fechaNacimiento}>
            <input name="fechaNacimiento" type="date" value={form.fechaNacimiento} onChange={cambiar} required />
          </Campo>
          <div className="fila">
            <Campo etiqueta="Contraseña" error={errores.password}>
              <input name="password" type="password" value={form.password} onChange={cambiar} required />
            </Campo>
            <Campo etiqueta="Confirmar contraseña" error={errores.confirmar}>
              <input name="confirmar" type="password" value={form.confirmar} onChange={cambiar} required />
            </Campo>
          </div>
          <label><input type="checkbox" name="terminos" checked={form.terminos} onChange={cambiar} required /> Acepto los términos de uso.</label>
          <label><input type="checkbox" name="datos" checked={form.datos} onChange={cambiar} required /> Autorizo el tratamiento de mis datos personales.</label>
          <button type="submit" disabled={enviando}>{enviando ? 'Registrando...' : 'Crear cuenta'}</button>
        </form>
        <p>¿Ya tienes cuenta? <Link to="/login">Inicia sesión</Link></p>
      </div>
    </div>
  )
}
