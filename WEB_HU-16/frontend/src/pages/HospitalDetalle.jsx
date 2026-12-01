import { useEffect, useMemo, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth/AuthContext'
import { ROLES } from '../auth/roles'
import { Alerta, Cargando, Encabezado, Estado, Vacio } from '../components/ui'

/** Especialidades y médicos disponibles en el hospital seleccionado. */
export default function HospitalDetalle() {
  const { id } = useParams()
  const { state } = useLocation()
  const { usuario } = useAuth()
  const [hospital, setHospital] = useState(state?.hospital || null)
  const [servicios, setServicios] = useState(null)
  const [error, setError] = useState('')
  const [especialidad, setEspecialidad] = useState('')

  useEffect(() => {
    api.get(`/api/hospitales/${id}/servicios`).then(setServicios).catch((e) => setError(e.message))
    if (!hospital) {
      api.get('/api/hospitales')
        .then((lista) => setHospital(lista.find((h) => String(h.id) === id) || null))
        .catch(() => {})
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id])

  const esPaciente = usuario.rol === ROLES.PACIENTE
  const especialidades = useMemo(() => [...new Set((servicios || []).filter(s => s.disponible).map(s => s.especialidad).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'es')), [servicios])
  const visibles = (servicios || []).filter(s => s.disponible && (!especialidad || s.especialidad === especialidad))

  return (
    <>
      <Encabezado titulo={hospital?.nombre || 'Especialidades del hospital'}
                  subtitulo={hospital ? `${hospital.direccion} · ${hospital.distrito}, ${hospital.ciudad}` : null}>
        <Link className="btn btn-sec" to="/hospitales">Volver</Link>
      </Encabezado>

      <Alerta>{error}</Alerta>
      {servicios && <label>Especialidad <select value={especialidad} onChange={e => setEspecialidad(e.target.value)}>
        <option value="">Todas las especialidades</option>
        {especialidades.map(nombre => <option key={nombre} value={nombre}>{nombre}</option>)}
      </select></label>}
      {!servicios ? <Cargando /> : visibles.length === 0 ? <Vacio>Este hospital no tiene servicios activos para esta especialidad.</Vacio> : (
        <div className="grilla">
          {visibles.map((s) => (
            <article key={s.id} className="item">
              <h3>{s.nombre}</h3>
              <p><strong>Especialidad:</strong> {s.especialidad || 'No indicada'}</p>
              <p>{s.descripcion}</p>
              <p><strong>Médicos:</strong> {s.medicos.length ? s.medicos.join(', ') : 'Sin asignar'}</p>
              <div className="item-pie">
                <Estado valor={s.disponible ? 'DISPONIBLE' : 'NO_DISPONIBLE'} />
                {esPaciente && s.disponible && (
                  <Link className="btn btn-chico" to={`/servicios/${s.id}/horarios`} state={{ servicio: s }}>
                    Ver horarios
                  </Link>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </>
  )
}
