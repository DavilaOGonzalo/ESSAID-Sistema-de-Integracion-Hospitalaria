import { useCallback, useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { api } from '../../api'
import { Alerta, Cargando, Encabezado, Estado, Vacio, fecha, fechaHora, hora } from '../../components/ui'

/** Citas programadas y cancelación de citas. */
export default function MisCitas() {
  const { state } = useLocation()
  const [vigentes, setVigentes] = useState(true)
  const [citas, setCitas] = useState(null)
  const [error, setError] = useState('')
  const [mensaje, setMensaje] = useState(typeof state?.nuevaCita === 'string' ? state.nuevaCita : state?.nuevaCita ? 'Tu cita se registró correctamente.' : '')
  const [aviso, setAviso] = useState('')

  const cargar = useCallback(() => {
    setCitas(null)
    setError('')
    setAviso('')
    api.get(`/api/citas?vigentes=${vigentes}`).then((lista) => { setCitas(lista); setAviso(lista.warning || '') }).catch((e) => setError(e.message))
  }, [vigentes])

  useEffect(() => { cargar() }, [cargar])

  const cancelar = async (cita) => {
    const ok = window.confirm(`¿Cancelar tu cita de ${cita.servicio} del ${fecha(cita.fecha)} a las ${hora(cita.horaInicio)}?`)
    if (!ok) return
    setError('')
    try {
      await api.patch(`/api/citas/${cita.id}/cancelar`)
      setMensaje('La cita fue cancelada y el horario quedó libre.')
      cargar()
    } catch (e) {
      setError(e.message)
    }
  }

  return (
    <>
      <Encabezado titulo="Mis citas" subtitulo="Revisa tus próximas atenciones o cancela si no puedes asistir.">
        <Link className="btn" to="/hospitales">Nueva cita</Link>
      </Encabezado>

      <div className="acciones" style={{ marginBottom: 16 }}>
        <button className={vigentes ? '' : 'btn-sec'} onClick={() => setVigentes(true)}>Vigentes</button>
        <button className={!vigentes ? '' : 'btn-sec'} onClick={() => setVigentes(false)}>Historial completo</button>
      </div>

      <Alerta tipo="ok">{mensaje}</Alerta>
      <Alerta>{aviso}</Alerta>
      <Alerta>{error}</Alerta>

      {!citas && !error ? <Cargando /> : error ? null : citas.length === 0 ? (
        <Vacio>{vigentes ? 'No tienes citas programadas.' : 'Aún no tienes citas.'}</Vacio>
      ) : (
        <div className="tarjeta tabla-scroll">
          <table>
            <thead>
              <tr><th>Fecha</th><th>Hora</th><th>Servicio</th><th>Hospital</th><th>Médico</th><th>Estado</th><th /></tr>
            </thead>
            <tbody>
              {citas.map((c) => (
                <tr key={c.id}>
                  <td>{fecha(c.fecha)}</td>
                  <td>{hora(c.horaInicio)} - {hora(c.horaFin)}</td>
                  <td><strong>{c.servicio}</strong>{c.motivo && <><br /><small>{c.motivo}</small></>}</td>
                  <td>{c.hospital}<br /><small>{c.direccionHospital}</small></td>
                  <td>{c.medico}</td>
                  <td>
                    <Estado valor={c.estado} />
                    {c.fechaCancelacion && <><br /><small>{fechaHora(c.fechaCancelacion)}</small></>}
                  </td>
                  <td>
                    {c.estado === 'PROGRAMADA' && (
                      <button className="btn-peligro btn-chico" onClick={() => cancelar(c)}>Cancelar</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
