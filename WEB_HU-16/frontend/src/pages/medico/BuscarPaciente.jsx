import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../api'
import { Alerta, Encabezado, fecha } from '../../components/ui'

/** El médico busca a un paciente por su DNI. */
export default function BuscarPaciente() {
  const [dni, setDni] = useState('')
  const [paciente, setPaciente] = useState(null)
  const [error, setError] = useState('')
  const [buscando, setBuscando] = useState(false)

  const buscar = async (e) => {
    e.preventDefault()
    setError('')
    setPaciente(null)
    if (!/^\d{8}$/.test(dni)) {
      setError('El DNI debe tener 8 dígitos')
      return
    }
    setBuscando(true)
    try {
      setPaciente(await api.get(`/api/pacientes/dni/${dni}`))
    } catch (err) {
      setError(err.message)
    } finally {
      setBuscando(false)
    }
  }

  return (
    <>
      <Encabezado titulo="Buscar paciente" subtitulo="Ingresa el DNI para acceder a su información médica." />

      <form className="tarjeta" onSubmit={buscar} style={{ flexDirection: 'row', alignItems: 'flex-end' }}>
        <label className="campo" style={{ flex: 1 }}>
          <span>DNI del paciente</span>
          <input value={dni} onChange={(e) => setDni(e.target.value.trim())} maxLength={8}
                 inputMode="numeric" placeholder="Ej: 70000001" autoFocus />
        </label>
        <button type="submit" disabled={buscando}>{buscando ? 'Buscando...' : 'Buscar'}</button>
      </form>

      <div style={{ marginTop: 16 }}>
        <Alerta>{error}</Alerta>
        {paciente && (
          <section className="tarjeta">
            <h2>{paciente.nombres} {paciente.apellidos}</h2>
            <dl className="datos">
              <dt>DNI</dt><dd>{paciente.dni}</dd>
              <dt>Nacimiento</dt><dd>{fecha(paciente.fechaNacimiento)}</dd>
              <dt>Teléfono</dt><dd>{paciente.telefono || '—'}</dd>
              <dt>Correo</dt><dd>{paciente.correo}</dd>
            </dl>
            <div className="item-pie">
              <span />
              <Link className="btn" to={`/medico/pacientes/${paciente.id}`} state={{ paciente }}>
                Ver historial médico
              </Link>
            </div>
          </section>
        )}
      </div>
    </>
  )
}
