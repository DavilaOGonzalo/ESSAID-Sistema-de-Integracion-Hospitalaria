import { useCallback, useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { api } from '../../api'
import { Alerta, Campo, Cargando, Encabezado, Vacio, fechaHora } from '../../components/ui'

const VACIO = { motivo: '', diagnostico: '', tratamiento: '', observaciones: '' }

/**
 * Antecedentes, atenciones anteriores y registro de atención.
 */
export default function PacienteDetalle() {
  const { id } = useParams()
  const { state } = useLocation()
  const paciente = state?.paciente
  const [antecedentes, setAntecedentes] = useState(null)
  const [atenciones, setAtenciones] = useState(null)
  const [hospitales, setHospitales] = useState(null)
  const [error, setError] = useState('')
  const [errorHospitales, setErrorHospitales] = useState('')
  const [form, setForm] = useState(VACIO)
  const [errores, setErrores] = useState({})
  const [mensaje, setMensaje] = useState('')
  const [guardando, setGuardando] = useState(false)

  const cargarAtenciones = useCallback(
    () => api.get(`/api/pacientes/${id}/atenciones`).then(setAtenciones),
    [id],
  )

  useEffect(() => {
    setError('')
    setErrorHospitales('')
    api.get(`/api/pacientes/${id}/antecedentes`).then(setAntecedentes).catch((e) => setError(e.message))
    cargarAtenciones().catch((e) => setError(e.message))
    api.get(`/api/pacientes/${id}/expediente-hospitales`).then(setHospitales).catch((e) => setErrorHospitales(e.message))
  }, [id, cargarAtenciones])

  const cambiar = (e) => setForm({ ...form, [e.target.name]: e.target.value })

  const registrar = async (e) => {
    e.preventDefault()
    setGuardando(true)
    setErrores({})
    setMensaje('')
    try {
      await api.post('/api/atenciones', { pacienteId: Number(id), ...form })
      setForm(VACIO)
      setMensaje('La atención se registró y quedó asociada al paciente.')
      await cargarAtenciones()
    } catch (err) {
      setErrores(err.campos)
      setError(err.message)
    } finally {
      setGuardando(false)
    }
  }

  const a = antecedentes || {}

  return (
    <>
      <Encabezado
                  titulo={paciente ? `${paciente.nombres} ${paciente.apellidos}` : 'Historial del paciente'}
                  subtitulo={paciente ? `DNI ${paciente.dni}` : null}>
        <Link className="btn btn-sec" to="/medico/pacientes">Nueva búsqueda</Link>
      </Encabezado>

      <Alerta>{error}</Alerta>

      <section className="tarjeta" style={{ marginBottom: 16 }}>
        <h2>Historial de atenciones en hospitales</h2>
        <p>Información clínica centralizada, según el permiso médico vigente y el consentimiento activo del paciente en cada hospital.</p>
        <Alerta>{errorHospitales}</Alerta>
        {!hospitales ? (errorHospitales ? null : <Cargando />) : hospitales.hospitals?.map((hospital) => (
          <section className="item" key={hospital.sourceHospital} style={{ marginBottom: 10 }}>
            <h3>{hospital.name}</h3>
            {hospital.status === 'NOT_LINKED' ? <p>El paciente no tiene una vinculación y consentimiento activos en este hospital.</p> : null}
            {hospital.status === 'UNAVAILABLE' ? <p>No se pudo consultar este hospital ahora.</p> : null}
            {hospital.status === 'AVAILABLE' && !hospital.appointments?.length && !hospital.attentions?.length ? <p>Sin citas ni atenciones registradas.</p> : null}
            {hospital.appointments?.map((appointment) => (
              <article key={`appointment-${appointment.id}`} style={{ marginTop: 10 }}>
                <strong>Cita · {appointment.service}</strong>
                <p>{fechaHora(appointment.start)}{appointment.end ? ` – ${fechaHora(appointment.end)}` : ''} · {appointment.status}</p>
              </article>
            ))}
            {hospital.attentions?.map((attention) => {
              const simulated = `${attention.diagnosis} ${attention.treatment}`.toLocaleLowerCase().includes('simulación')
              return <article key={`attention-${attention.id}`} style={{ marginTop: 10 }}>
                <strong>Atención médica · {attention.doctor}</strong>
                {attention.date && <p>{fechaHora(attention.date)}</p>}
                <p><strong>Diagnóstico:</strong> {attention.diagnosis}</p>
                <p><strong>Tratamiento:</strong> {attention.treatment}</p>
                {simulated && <p><strong>Registro de simulación para presentación</strong></p>}
              </article>
            })}
          </section>
        ))}
      </section>

      <section className="tarjeta">
        <h2>Antecedentes médicos</h2>
        {!antecedentes ? (error ? null : <Cargando />) : (
          <dl className="datos">
            <dt>Grupo sanguíneo</dt><dd>{a.grupoSanguineo || '—'}</dd>
            <dt>Alergias</dt><dd>{a.alergias || 'Ninguna registrada'}</dd>
            <dt>Cirugías</dt><dd>{a.cirugias || 'Ninguna registrada'}</dd>
            <dt>Hospitalizaciones</dt><dd>{a.hospitalizaciones || 'Ninguna registrada'}</dd>
            <dt>Medicamentos</dt><dd>{a.medicamentosActuales || '—'}</dd>
            <dt>Antec. familiares</dt><dd>{a.antecedentesFamiliares || '—'}</dd>
            <dt>Vacunas</dt><dd>{a.vacunas || '—'}</dd>
          </dl>
        )}
      </section>

      <div className="dos-columnas" style={{ marginTop: 16 }}>
        <section className="tarjeta">
          <h2>Atenciones anteriores</h2>
          {!atenciones ? (error ? null : <Cargando />) : atenciones.length === 0 ? <Vacio>Sin atenciones registradas.</Vacio> : (
            <div className="lista">
              {atenciones.map((at) => (
                <article key={at.id} className="item">
                  <h3>{at.motivo}</h3>
                  <p><strong>{fechaHora(at.fecha)}</strong> · Dr(a). {at.medico}{at.especialidad ? ` (${at.especialidad})` : ''}</p>
                  <p><strong>Diagnóstico:</strong> {at.diagnostico}</p>
                  {at.tratamiento && <p><strong>Tratamiento:</strong> {at.tratamiento}</p>}
                  {at.observaciones && <p><strong>Obs.:</strong> {at.observaciones}</p>}
                </article>
              ))}
            </div>
          )}
        </section>

        <form className="tarjeta" onSubmit={registrar} noValidate>
          <h2>Registrar nueva atención</h2>
          <Alerta tipo="ok">{mensaje}</Alerta>
          <Campo etiqueta="Motivo de consulta" error={errores.motivo}>
            <input name="motivo" value={form.motivo} onChange={cambiar} />
          </Campo>
          <Campo etiqueta="Diagnóstico" error={errores.diagnostico}>
            <textarea name="diagnostico" value={form.diagnostico} onChange={cambiar} />
          </Campo>
          <Campo etiqueta="Tratamiento" error={errores.tratamiento}>
            <textarea name="tratamiento" value={form.tratamiento} onChange={cambiar} />
          </Campo>
          <Campo etiqueta="Observaciones" error={errores.observaciones}>
            <textarea name="observaciones" value={form.observaciones} onChange={cambiar} />
          </Campo>
          <button type="submit" disabled={guardando}>{guardando ? 'Guardando...' : 'Registrar atención'}</button>
        </form>
      </div>
    </>
  )
}
