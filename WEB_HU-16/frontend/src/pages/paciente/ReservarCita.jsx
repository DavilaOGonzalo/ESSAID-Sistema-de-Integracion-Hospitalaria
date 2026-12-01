import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom'
import { api } from '../../api'
import { Alerta, Campo, Cargando, Encabezado, Vacio, fecha, hora } from '../../components/ui'

/** Fechas y horarios disponibles y solicitud de cita. */
export default function ReservarCita() {
  const { id } = useParams()
  const { state } = useLocation()
  const navegar = useNavigate()
  const [servicio, setServicio] = useState(state?.servicio || null)
  const [horarios, setHorarios] = useState(null)
  const [medico, setMedico] = useState('')
  const [elegido, setElegido] = useState(null)
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [aceptaPagoPrueba, setAceptaPagoPrueba] = useState(false)
  const operationRef = useRef(null)

  useEffect(() => {
    if (!state?.servicio) {
      const [hospital] = id.split(':')
      api.get(`/api/hospitales/${hospital}/servicios`)
        .then(lista => setServicio(lista.find(item => item.id === id) || null))
        .catch(e => setError(e.message))
    }
    api.get(`/api/horarios?servicioId=${id}`).then(setHorarios).catch((e) => setError(e.message))
  }, [id, state?.servicio])

  const medicos = useMemo(() => servicio?.doctorOptions?.length ? servicio.doctorOptions
    : [...new Map((horarios || []).map(h => [h.doctorSubject, { subject: h.doctorSubject, name: h.medico }])).values()], [servicio, horarios])
  const horariosMedico = (horarios || []).filter(h => medico && h.doctorSubject === medico)

  // agrupa los horarios por dia
  const porDia = useMemo(() => {
    const grupos = {}
    for (const h of horariosMedico) (grupos[h.fecha] ||= []).push(h)
    return Object.entries(grupos)
  }, [horarios, medico])

  const confirmar = async () => {
    if (servicio?.requiereAutorizacion) { setError('Este servicio requiere una autorización médica válida. Solicita la validación al hospital.'); return }
    if (servicio?.modalidadPago === 'UPFRONT' && !aceptaPagoPrueba) { setError('Confirma el pago simulado de prueba para reservar.'); return }
    setEnviando(true)
    setError('')
    try {
      const resultado = await api.post('/api/citas', { horarioId: elegido.id, serviceCode: elegido.serviceCode, startAt: elegido.startAt, operationRef: operationRef.current })
      const aviso = resultado.paymentError ? `La reserva quedó registrada; el pago simulado está pendiente: ${resultado.paymentError}`
        : resultado.confirmationError ? 'La reserva quedó temporalmente registrada, pero el hospital no confirmó la cita. Consulta su estado antes de intentar otra reserva.'
        : resultado.appointment?.status === 'CONFIRMADA' ? 'Tu cita fue confirmada por el hospital.' : 'La reserva quedó registrada. Consulta su estado antes de pagar o confirmar.'
      navegar('/mis-citas', { state: { nuevaCita: aviso } })
    } catch (e) {
      setError(e.message)
      // si otro paciente lo reservo antes, recargar
      api.get(`/api/horarios?servicioId=${id}`).then(setHorarios).catch(() => {})
      setElegido(null)
    } finally {
      setEnviando(false)
    }
  }

  const titulo = horarios?.[0] ? `${horarios[0].servicio} — ${horarios[0].hospital}` : servicio?.nombre || 'Horarios disponibles'

  return (
    <>
      <Encabezado titulo={titulo} subtitulo="Elige una fecha y hora para programar tu cita.">
        <Link className="btn btn-sec" to={servicio ? `/hospitales/${servicio.hospitalId}` : '/hospitales'}>Volver</Link>
      </Encabezado>

      <Alerta>{error}</Alerta>

      <div className="dos-columnas" style={{ gridTemplateColumns: '1.6fr 1fr', alignItems: 'start' }}>
        <section className="tarjeta">
          <h2>Horarios disponibles</h2>
          <label>Médico <select value={medico} onChange={e => { setMedico(e.target.value); setElegido(null); operationRef.current = null }}>
            <option value="">Selecciona un médico</option>
            {medicos.map(item => <option key={item.subject} value={item.subject}>{item.name}</option>)}
          </select></label>
          {!horarios ? (error ? null : <Cargando />) : !medico ? <Vacio>Selecciona un médico para ver su disponibilidad.</Vacio> : horariosMedico.length === 0 ? (
            <Vacio>Este médico no tiene horarios disponibles para el servicio seleccionado.</Vacio>
          ) : (
            <div className="dias">
              {porDia.map(([dia, lista]) => (
                <div key={dia} className="dia">
                  <h3>{fecha(dia)}</h3>
                  <div className="slots">
                    {lista.map((h) => (
                      <button key={h.id} type="button" onClick={() => { setElegido(h); operationRef.current = crypto.randomUUID() }}
                              className={`slot ${elegido?.id === h.id ? 'elegido' : ''}`}>
                        {hora(h.horaInicio)}
                        <small>{h.medico}</small>
                      </button>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>

        <section className="tarjeta">
          <h2>Tu cita</h2>
          {!elegido ? <Vacio>Selecciona un horario de la lista.</Vacio> : (
            <>
              <dl className="datos" style={{ gridTemplateColumns: '90px 1fr', marginBottom: 14 }}>
                <dt>Servicio</dt><dd>{elegido.servicio}</dd>
                <dt>Hospital</dt><dd>{elegido.hospital}</dd>
                <dt>Médico</dt><dd>{elegido.medico}</dd>
                <dt>Fecha</dt><dd>{fecha(elegido.fecha)}</dd>
                <dt>Hora</dt><dd>{hora(elegido.horaInicio)} - {hora(elegido.horaFin)}</dd>
              </dl>
              <Campo etiqueta="Motivo (opcional)">
                <textarea value={motivo} onChange={(e) => setMotivo(e.target.value)} maxLength={255} />
              </Campo>
              {servicio?.requiereAutorizacion && <Alerta>Este servicio requiere una autorización médica válida antes de reservar.</Alerta>}
              {servicio?.modalidadPago === 'UPFRONT' && <label><input type="checkbox" checked={aceptaPagoPrueba} onChange={e => setAceptaPagoPrueba(e.target.checked)} /> Acepto el pago simulado de prueba, sin cobro real.</label>}
              <button style={{ marginTop: 14, width: '100%' }} onClick={confirmar} disabled={enviando || servicio?.requiereAutorizacion || (servicio?.modalidadPago === 'UPFRONT' && !aceptaPagoPrueba)}>
                {enviando ? 'Reservando...' : 'Confirmar cita'}
              </button>
            </>
          )}
        </section>
      </div>
    </>
  )
}
