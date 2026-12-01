import { useEffect, useState } from 'react'
import { api } from '../../api'
import { Alerta, Cargando, Encabezado, Estado, Vacio, fechaHora } from '../../components/ui'

/** El personal de salud actualiza la disponibilidad del catálogo hospitalario. */
export default function Disponibilidad() {
  const [hospitales, setHospitales] = useState([])
  const [hospitalId, setHospitalId] = useState('')
  const [servicios, setServicios] = useState(null)
  const [error, setError] = useState('')
  const [mensaje, setMensaje] = useState('')
  const [cambiando, setCambiando] = useState(null)

  useEffect(() => {
    api.get('/api/hospitales')
      .then((lista) => {
        setHospitales(lista)
        if (lista.length) setHospitalId(String(lista[0].id))
      })
      .catch((e) => setError(e.message))
  }, [])

  useEffect(() => {
    if (!hospitalId) return
    setServicios(null)
    api.get(`/api/hospitales/${hospitalId}/servicios`).then(setServicios).catch((e) => setError(e.message))
  }, [hospitalId])

  const alternar = async (s) => {
    setCambiando(s.id)
    setError('')
    setMensaje('')
    try {
      const actualizado = await api.patch(`/api/servicios/${s.id}/disponibilidad`, { disponible: !s.disponible })
      setServicios((lista) => lista.map((x) => (x.id === s.id ? actualizado : x)))
      setMensaje(`"${actualizado.nombre}" ahora está ${actualizado.disponible ? 'DISPONIBLE' : 'NO DISPONIBLE'}. El cambio quedó registrado.`)
    } catch (e) {
      setError(e.message)
    } finally {
      setCambiando(null)
    }
  }

  return (
    <>
      <Encabezado titulo="Disponibilidad de especialidades"
                  subtitulo="Activa o desactiva los servicios para que los pacientes vean información vigente." />

      <div className="tarjeta">
        <label className="campo" style={{ maxWidth: 420 }}>
          <span>Hospital</span>
          <select value={hospitalId} onChange={(e) => setHospitalId(e.target.value)}>
            {hospitales.map((h) => <option key={h.id} value={h.id}>{h.nombre} — {h.distrito}</option>)}
          </select>
        </label>
      </div>

      <div style={{ marginTop: 16 }}>
        <Alerta tipo="ok">{mensaje}</Alerta>
        <Alerta>{error}</Alerta>
        {!servicios ? <Cargando /> : servicios.length === 0 ? <Vacio>Sin servicios.</Vacio> : (
          <div className="tarjeta tabla-scroll">
            <table>
              <thead>
                <tr><th>Servicio</th><th>Médicos</th><th>Estado</th><th>Último cambio</th><th>Disponible</th></tr>
              </thead>
              <tbody>
                {servicios.map((s) => (
                  <tr key={s.id}>
                    <td><strong>{s.nombre}</strong><br /><small>{s.descripcion}</small></td>
                    <td>{s.medicos.join(', ') || '—'}</td>
                    <td><Estado valor={s.disponible ? 'DISPONIBLE' : 'NO_DISPONIBLE'} /></td>
                    <td>{fechaHora(s.disponibilidadActualizada)}</td>
                    <td>
                      <button className={`switch ${s.disponible ? 'on' : ''}`} disabled={cambiando === s.id}
                              onClick={() => alternar(s)} aria-label={`Cambiar disponibilidad de ${s.nombre}`} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </>
  )
}
