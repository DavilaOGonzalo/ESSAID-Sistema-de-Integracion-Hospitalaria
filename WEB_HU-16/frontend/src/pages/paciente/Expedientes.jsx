import { useEffect, useState } from 'react'
import { api, HOSPITAL_NAMES } from '../../api'
import { Alerta, Cargando, Encabezado, Vacio } from '../../components/ui'

const MENSAJES_ESTADO = {
  AVAILABLE: 'Tu expediente está actualizado.',
  STORED: 'Tu expediente está disponible en ESSAID.',
  STORED_AVAILABLE: 'Hay información de tu expediente guardada en ESSAID.',
  STALE_AVAILABLE: 'Mostramos la última información guardada. No se pudo actualizar desde el hospital ahora.',
  NOT_LINKED: 'Tu cuenta aún no está vinculada con este hospital. Para consultar tu expediente, primero debes completar esa vinculación.',
  DENIED: 'No hay una autorización activa para consultar tu expediente en este hospital.',
  UNAVAILABLE: 'No pudimos consultar este hospital en este momento. Inténtalo de nuevo más tarde.',
}
const ESTADOS_SIN_REGISTROS = new Set(['NOT_LINKED', 'DENIED', 'UNAVAILABLE'])
const TIPOS = { Encounter: 'Atención médica', Appointment: 'Cita', Condition: 'Diagnóstico', AllergyIntolerance: 'Alergia', Immunization: 'Vacuna', Procedure: 'Procedimiento', DiagnosticReport: 'Resultado', Observation: 'Observación', MedicationRequest: 'Receta', ServiceRequest: 'Orden médica', DocumentReference: 'Antecedente' }
const ESTADOS_CITA = { pending: 'Pendiente', booked: 'Confirmada', arrived: 'En atención', fulfilled: 'Completada', noshow: 'No asistió', cancelled: 'Cancelada' }
const fechaLegible = value => {
  if (!value) return ''
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : new Intl.DateTimeFormat('es-PE', { dateStyle: 'long', timeStyle: 'short' }).format(date)
}

export default function Expedientes() {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  useEffect(() => { api.get('/api/expedientes').then(setData).catch(e => setError(e.message)) }, [])
  return <>
    <Encabezado titulo="Mis expedientes" subtitulo="Información autorizada, normalizada y almacenada por ESSAID con su hospital de origen." />
    <Alerta>{error}</Alerta>
    {!data ? (error ? null : <Cargando />) : data.hospitals.map(h => {
      const hospitalName = HOSPITAL_NAMES[h.sourceHospital] || h.sourceHospital
      return <section className="tarjeta" key={h.sourceHospital} style={{ marginBottom: 16 }}>
        <h2>{hospitalName}</h2>
        <p>{MENSAJES_ESTADO[h.status] || 'La información de este expediente no está disponible.'}</p>
        {!h.records?.length && !ESTADOS_SIN_REGISTROS.has(h.status)
          ? <Vacio>Aún no hay registros clínicos para mostrar.</Vacio>
          : h.records?.filter(record => !['Patient', 'Consent'].includes(record.resource_type || record.normalized_resource?.resourceType)).map((record, index) => {
          const resource = record.normalized_resource || {}
          const source = record.original_source_data || {}
          const type = resource.resourceType || record.resource_type
          const isVisit = type === 'Encounter'
          const isAppointment = type === 'Appointment'
          const date = source.attendedAt || resource.period?.start || resource.start || resource.effectiveDateTime || resource.occurrenceDateTime || record.source_recorded_at
          const service = source.serviceName || resource.serviceType?.[0]?.text || source.serviceCode
          const diagnosis = source.diagnosis || resource.reasonCode?.map(item => item.text || item.coding?.[0]?.display).filter(Boolean).join(', ')
          const treatment = source.treatment
          const simulation = `${diagnosis || ''} ${treatment || ''} ${source.description || ''}`.toLocaleLowerCase().includes('simulación')
          return <article className="item" key={record.id || index} style={{ marginBottom: 8 }}>
            <strong>{TIPOS[type] || 'Registro clínico'}</strong>
            <p>{hospitalName}{date ? ` · ${fechaLegible(date)}` : ''}</p>
            {isAppointment && <>
              {service && <p><strong>Servicio:</strong> {service}</p>}
              {source.doctorName && <p><strong>Profesional:</strong> {source.doctorName}</p>}
              <p><strong>Estado:</strong> {ESTADOS_CITA[resource.status] || source.status || 'Registrada'}</p>
            </>}
            {isVisit && <>
              {diagnosis && <p><strong>Diagnóstico:</strong> {diagnosis}</p>}
              {treatment && <p><strong>Atención / tratamiento:</strong> {treatment}</p>}
              {source.doctorName && <p><strong>Profesional:</strong> {source.doctorName}</p>}
            </>}
            {!isVisit && !isAppointment && <p>{resource.code?.text || resource.description || resource.conclusion || source.text || source.description || resource.valueString || 'Información clínica registrada.'}</p>}
            {simulation && <p><strong>Registro de simulación para presentación</strong></p>}
          </article>
        })}
      </section>
    })}
  </>
}
